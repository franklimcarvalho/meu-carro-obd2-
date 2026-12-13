package com.meucarro.obd2

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Conversa com o adaptador ELM327 Bluetooth clássico (RFCOMM/SPP).
 *
 * Regras desta implementação:
 * - um comando por vez (trava interna), para o painel e a leitura de
 *   falhas não misturarem respostas;
 * - leitura de bytes até o prompt ">" do ELM327, com prazo por comando,
 *   em vez de dormir um tempo fixo e torcer para a resposta ter chegado;
 * - resposta atrasada de um comando que estourou o prazo é drenada antes
 *   do próximo comando, para não contaminar a leitura seguinte;
 * - erros conhecidos do ELM327 (NO DATA, ?, UNABLE TO CONNECT etc.)
 *   viram mensagem clara em português, e tudo vai para o log da tela.
 */
class Elm327Client(private val registrarLog: (String) -> Unit) {

    /** Resposta de um comando. [erro] null significa resposta aproveitável. */
    data class Resposta(
        val comando: String,
        val textoBruto: String,
        val erro: String?
    ) {
        val ok: Boolean get() = erro == null
    }

    /** Resultado da inicialização: adaptador respondeu? E a central do carro? */
    data class ResultadoInicializacao(
        val adaptadorRespondeu: Boolean,
        val centralRespondeu: Boolean,
        val mensagem: String
    )

    private val trava = Any()

    @Volatile
    private var socket: BluetoothSocket? = null

    @Volatile
    private var entrada: InputStream? = null

    @Volatile
    private var saida: OutputStream? = null

    @Volatile
    var conectado: Boolean = false
        private set

    /** true quando um comando estourou o prazo e pode sobrar resposta no caminho. */
    @Volatile
    private var respostaAtrasadaPendente: Boolean = false

    /**
     * Abre o socket SPP com o dispositivo já pareado.
     * Tenta, nesta ordem: RFCOMM seguro, RFCOMM inseguro e canal 1 direto
     * (alguns clones de ELM327 só aceitam uma dessas formas).
     * Deve ser chamado fora da thread da tela.
     */
    fun conectar(dispositivo: BluetoothDevice): Boolean {
        fecharSilencioso()
        val tentativas: List<Pair<String, () -> BluetoothSocket>> = listOf(
            "RFCOMM seguro" to { dispositivo.createRfcommSocketToServiceRecord(UUID_SPP) },
            "RFCOMM inseguro" to { dispositivo.createInsecureRfcommSocketToServiceRecord(UUID_SPP) },
            "canal 1 direto" to {
                val metodo = dispositivo.javaClass.getMethod(
                    "createRfcommSocket",
                    Int::class.javaPrimitiveType
                )
                metodo.invoke(dispositivo, 1) as BluetoothSocket
            }
        )

        for ((nomeTentativa, criarSocket) in tentativas) {
            var candidato: BluetoothSocket? = null
            try {
                registrarLog("Tentando conectar ($nomeTentativa)...")
                candidato = criarSocket()
                candidato.connect()
                socket = candidato
                entrada = candidato.inputStream
                saida = candidato.outputStream
                conectado = true
                respostaAtrasadaPendente = false
                registrarLog("Socket conectado ($nomeTentativa).")
                return true
            } catch (e: SecurityException) {
                registrarLog("Sem permissão de Bluetooth para conectar: ${e.message}")
                fecharSocket(candidato)
                return false
            } catch (e: Exception) {
                registrarLog("Falhou ($nomeTentativa): ${e.message ?: e.javaClass.simpleName}")
                fecharSocket(candidato)
            }
        }
        conectado = false
        return false
    }

    /**
     * Sequência de inicialização do ELM327. ATZ tem prazo maior porque o
     * adaptador reinicia. No fim, o PID 0100 testa se a central do carro
     * responde (é aqui que aparece SEARCHING... / UNABLE TO CONNECT).
     */
    fun inicializar(): ResultadoInicializacao {
        val reset = enviar("ATZ", PRAZO_RESET_MS)
        val adaptadorRespondeu = reset.ok &&
            (reset.textoBruto.contains("ELM", ignoreCase = true) ||
                reset.textoBruto.isNotBlank())
        if (!adaptadorRespondeu) {
            return ResultadoInicializacao(
                adaptadorRespondeu = false,
                centralRespondeu = false,
                mensagem = "O adaptador não respondeu ao comando de reinício (ATZ). " +
                    "Confira se ele está bem plugado na porta OBD2 e com a luz acesa."
            )
        }

        // Eco, quebras de linha, espaços e cabeçalhos desligados: resposta limpa.
        enviar("ATE0", PRAZO_PADRAO_MS)
        enviar("ATL0", PRAZO_PADRAO_MS)
        enviar("ATS0", PRAZO_PADRAO_MS)
        enviar("ATH0", PRAZO_PADRAO_MS)
        // Protocolo automático: o adaptador descobre o protocolo do carro.
        enviar("ATSP0", PRAZO_PADRAO_MS)

        val testeCentral = enviar("0100", PRAZO_PROTOCOLO_MS)
        val centralRespondeu = testeCentral.ok &&
            ObdParser.bytesDoPid(testeCentral.textoBruto, "00") != null

        return if (centralRespondeu) {
            ResultadoInicializacao(
                adaptadorRespondeu = true,
                centralRespondeu = true,
                mensagem = "Adaptador e central do carro responderam."
            )
        } else {
            val detalhe = testeCentral.erro ?: "sem resposta da central"
            ResultadoInicializacao(
                adaptadorRespondeu = true,
                centralRespondeu = false,
                mensagem = "Adaptador conectado, mas a central do carro não respondeu ($detalhe). " +
                    "Ligue a chave (ou o motor) e toque em CONECTAR de novo."
            )
        }
    }

    /**
     * Envia um comando e espera a resposta completa até o prompt ">".
     * Deve ser chamado fora da thread da tela.
     */
    fun enviar(comando: String, prazoMs: Long = PRAZO_PADRAO_MS): Resposta {
        synchronized(trava) {
            val fluxoSaida = saida
            val fluxoEntrada = entrada
            if (!conectado || fluxoSaida == null || fluxoEntrada == null) {
                return Resposta(comando, "", "sem conexão com o adaptador")
            }
            return try {
                drenarRespostaAtrasada(fluxoEntrada)
                fluxoSaida.write((comando + "\r").toByteArray(Charsets.US_ASCII))
                fluxoSaida.flush()
                val bruto = lerAtePrompt(fluxoEntrada, prazoMs)
                if (bruto == null) {
                    respostaAtrasadaPendente = true
                    registrarLog("$comando -> (sem resposta em ${prazoMs} ms)")
                    Resposta(comando, "", "o adaptador não respondeu em ${prazoMs} ms")
                } else {
                    val erro = detectarErro(bruto)
                    registrarLog("$comando -> ${resumoParaLog(bruto)}")
                    Resposta(comando, bruto, erro)
                }
            } catch (e: Exception) {
                registrarLog("$comando -> erro de comunicação: ${e.message ?: e.javaClass.simpleName}")
                Resposta(comando, "", "erro de comunicação: ${e.message ?: "desconhecido"}")
            }
        }
    }

    /** Fecha a conexão. Seguro chamar mais de uma vez e de qualquer thread. */
    fun fechar() {
        conectado = false
        fecharSilencioso()
        registrarLog("Conexão encerrada.")
    }

    private fun fecharSilencioso() {
        try { entrada?.close() } catch (e: Exception) { /* já fechado */ }
        try { saida?.close() } catch (e: Exception) { /* já fechado */ }
        fecharSocket(socket)
        entrada = null
        saida = null
        socket = null
        conectado = false
    }

    private fun fecharSocket(alvo: BluetoothSocket?) {
        try { alvo?.close() } catch (e: Exception) { /* já fechado */ }
    }

    /**
     * Descarta bytes que sobraram de um comando anterior que estourou o
     * prazo. Sem isso, a resposta velha seria lida como se fosse a nova.
     */
    private fun drenarRespostaAtrasada(fluxoEntrada: InputStream) {
        try {
            if (respostaAtrasadaPendente) {
                // Espera um pouco pela resposta atrasada e joga fora até o prompt.
                lerAtePrompt(fluxoEntrada, PRAZO_DRENAGEM_MS)
                respostaAtrasadaPendente = false
            }
            val buffer = ByteArray(256)
            while (fluxoEntrada.available() > 0) {
                val lidos = fluxoEntrada.read(buffer, 0, minOf(buffer.size, fluxoEntrada.available()))
                if (lidos <= 0) break
            }
        } catch (e: Exception) {
            // Drenagem é só limpeza; se falhar, o comando seguinte mostra o erro real.
        }
    }

    /**
     * Lê bytes até aparecer o prompt ">" do ELM327 ou estourar o prazo.
     * Devolve o texto sem o prompt, ou null se o prazo estourou.
     */
    private fun lerAtePrompt(fluxoEntrada: InputStream, prazoMs: Long): String? {
        val limite = System.currentTimeMillis() + prazoMs
        val acumulado = StringBuilder()
        val buffer = ByteArray(256)
        while (System.currentTimeMillis() < limite) {
            val disponivel = try {
                fluxoEntrada.available()
            } catch (e: Exception) {
                return null
            }
            if (disponivel > 0) {
                val lidos = fluxoEntrada.read(buffer, 0, minOf(buffer.size, disponivel))
                if (lidos > 0) {
                    acumulado.append(String(buffer, 0, lidos, Charsets.US_ASCII))
                    val posicaoPrompt = acumulado.indexOf('>')
                    if (posicaoPrompt >= 0) {
                        return acumulado.substring(0, posicaoPrompt).trim()
                    }
                }
            } else {
                Thread.sleep(20)
            }
        }
        return null
    }

    /** Traduz as respostas de erro conhecidas do ELM327. */
    private fun detectarErro(textoBruto: String): String? {
        val texto = textoBruto.uppercase()
        return when {
            texto.contains("UNABLE TO CONNECT") ->
                "não foi possível falar com a central do carro (UNABLE TO CONNECT). " +
                    "Ligue a chave/motor e confira o adaptador na porta OBD2"
            texto.contains("BUS INIT") && texto.contains("ERROR") ->
                "erro ao iniciar a comunicação com o carro (BUS INIT ERROR). " +
                    "Confira a chave ligada e tente de novo"
            texto.contains("CAN ERROR") ->
                "erro na rede CAN do carro (CAN ERROR)"
            texto.contains("BUFFER FULL") ->
                "adaptador sobrecarregado (BUFFER FULL). Tente de novo"
            texto.contains("STOPPED") ->
                "comando interrompido pelo adaptador (STOPPED)"
            texto.contains("NO DATA") ->
                "sem dados para este pedido (NO DATA): o carro pode não informar esse item"
            texto.trim() == "?" || texto.contains("\n?") ->
                "o adaptador não reconheceu o comando (?)"
            texto.contains("ERROR") ->
                "o adaptador devolveu erro: ${resumoParaLog(textoBruto)}"
            else -> null
        }
    }

    private fun resumoParaLog(textoBruto: String): String {
        val umaLinha = textoBruto.replace('\r', ' ').replace('\n', ' ').trim()
        return if (umaLinha.length > 160) umaLinha.substring(0, 160) + "..." else umaLinha
    }

    companion object {
        /** UUID padrão do perfil serial (SPP) do Bluetooth clássico. */
        val UUID_SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        private const val PRAZO_PADRAO_MS = 3_000L
        private const val PRAZO_RESET_MS = 6_000L
        private const val PRAZO_PROTOCOLO_MS = 10_000L
        private const val PRAZO_DRENAGEM_MS = 800L
    }
}
