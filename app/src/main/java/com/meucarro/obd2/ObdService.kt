package com.meucarro.obd2

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Situação da conexão mantida pelo serviço em segundo plano. */
enum class StatusObd {
    DESCONECTADO,
    CONECTANDO,
    CONECTADO,
    CENTRAL_SEM_RESPOSTA,
    RECONECTANDO,
    ERRO
}

/**
 * Fotografia do estado atual (conexão + leitura + viagem), entregue para a
 * tela quando ela está aberta. A tela é só uma janela: quem manda é o
 * [ObdService]. Fechar/minimizar a tela não desconecta nem zera nada.
 */
data class EstadoObd(
    val status: StatusObd = StatusObd.DESCONECTADO,
    val mensagem: String = "Desconectado",
    val nomeAdaptador: String = "",
    val rpm: Int? = null,
    /** Velocidade exibida/contada, já com a correção aplicada (v1.5). */
    val velocidadeKmh: Int? = null,
    /** Velocidade crua que o carro informou, antes da correção. */
    val velocidadeCarroKmh: Int? = null,
    /** Correção configurada somada à velocidade do carro, em km/h. */
    val correcaoVelocidadeKmh: Double = -2.0,
    val temperaturaMotorC: Int? = null,
    val tensaoV: Double? = null,
    val cargaMotorPercent: Int? = null,
    val aceleradorPercent: Int? = null,
    val temperaturaArC: Int? = null,
    val nivelCombustivelPercent: Int? = null,
    val mafGramasPorSegundo: Double? = null,
    /** null = carro ainda não foi consultado; false = respondeu sem MAF. */
    val mafSuportado: Boolean? = null,
    val consumoInstantaneoKmPorLitro: Double? = null,
    val litrosPorHoraEstimados: Double? = null,
    val distanciaSessaoKm: Double = 0.0,
    val litrosSessao: Double = 0.0,
    val inicioSessaoMillis: Long = 0L,
    val tentativaReconexao: Int = 0,
    /** Relatório parcial da viagem em andamento (null sem viagem iniciada). */
    val relatorioParcial: TripReport? = null,
    /** Último relatório final gerado (finalizar, desconectar ou queda). */
    val ultimoRelatorioGerado: TripReport? = null,
    val logTexto: String = "Log iniciado."
) {
    val conectado: Boolean
        get() = status == StatusObd.CONECTADO || status == StatusObd.CENTRAL_SEM_RESPOSTA

    val ocupado: Boolean
        get() = status == StatusObd.CONECTANDO || status == StatusObd.RECONECTANDO

    /** Há viagem para relatar? Mais de 0,1 km ou 1 minuto conectado. */
    fun sessaoValidaParaRelatorio(agoraMillis: Long = System.currentTimeMillis()): Boolean {
        if (inicioSessaoMillis <= 0L) return false
        return distanciaSessaoKm > 0.1 || agoraMillis - inicioSessaoMillis >= 60_000L
    }

    fun consumoMedioSessaoKmPorLitro(): Double? {
        return if (distanciaSessaoKm > 0.1 && litrosSessao > 0.01) {
            distanciaSessaoKm / litrosSessao
        } else {
            null
        }
    }
}

/**
 * Serviço em primeiro plano (foreground service) que mantém a conexão com
 * o ELM327 Bluetooth clássico e a contagem da viagem em segundo plano.
 *
 * - Minimizar o app, trocar de app, apagar a tela ou a tela ser destruída
 *   NÃO desconecta: conexão, loop de leitura e estatísticas vivem aqui.
 * - Notificação permanente enquanto conectado, com km percorridos,
 *   km/l médio e gasto estimado, e ação Desconectar.
 * - WakeLock parcial só enquanto conectado, para a leitura não dormir
 *   com a tela apagada; liberado ao desconectar.
 * - Queda do socket: tenta reconectar no mesmo adaptador até 5 vezes com
 *   espera crescente, sem zerar a viagem. Desconexão manual nunca
 *   reconecta. Se não voltar, gera o relatório final da viagem válida.
 * - A sessão é gravada periodicamente no aparelho: se o Android matar o
 *   processo mesmo assim, ao reabrir o app a conexão é retomada no mesmo
 *   adaptador com a contagem restaurada.
 * - Desconectado, o serviço para e a notificação some. Nada roda à toa.
 */
class ObdService : Service() {

    interface Ouvinte {
        fun aoMudarEstado(estado: EstadoObd)
    }

    private val cliente = Elm327Client { mensagem -> registrarLog(mensagem) }
    private lateinit var configStore: ConfigStore
    private lateinit var tripReportStore: TripReportStore

    @Volatile
    private var status: StatusObd = StatusObd.DESCONECTADO

    @Volatile
    private var mensagemStatus: String = "Desconectado"

    @Volatile
    private var nomeAdaptador: String = ""

    @Volatile
    private var enderecoAdaptador: String = ""

    /** Geração do trabalho atual: invalida loops antigos. */
    @Volatile
    private var geracao: Int = 0

    @Volatile
    private var encerrando: Boolean = false

    @Volatile
    private var jaEncerrou: Boolean = false

    @Volatile
    private var tentativaReconexao: Int = 0

    private var wakeLock: PowerManager.WakeLock? = null
    private var ultimaAtualizacaoNotificacaoMs: Long = 0L
    private var ultimaGravacaoSessaoMs: Long = 0L

    // Leitura atual do painel.
    @Volatile private var rpmAtual: Int? = null
    @Volatile private var velocidadeAtualKmh: Int? = null
    @Volatile private var velocidadeCarroAtualKmh: Int? = null
    @Volatile private var correcaoVelocidadeAtualKmh: Double = -2.0
    @Volatile private var temperaturaMotorAtualC: Int? = null
    @Volatile private var tensaoAtualV: Double? = null
    @Volatile private var cargaAtualPercent: Int? = null
    @Volatile private var aceleradorAtualPercent: Int? = null
    @Volatile private var temperaturaArAtualC: Int? = null
    @Volatile private var nivelCombustivelAtualPercent: Int? = null
    @Volatile private var mafAtualGramasPorSegundo: Double? = null
    @Volatile private var mafSuportado: Boolean? = null
    @Volatile private var consumoInstantaneoAtual: Double? = null

    // Estatísticas da sessão/viagem (desde a conexão).
    @Volatile private var distanciaSessaoKm: Double = 0.0
    @Volatile private var litrosSessao: Double = 0.0
    @Volatile private var ultimoInstanteAmostraMs: Long = 0L
    @Volatile private var inicioSessaoMillis: Long = 0L
    @Volatile private var mafVistoNaSessao: Boolean = false
    @Volatile private var velocidadeMaximaSessaoKmh: Int? = null
    @Volatile private var rotacaoMaximaSessaoRpm: Int? = null
    @Volatile private var temperaturaMaximaSessaoC: Int? = null
    @Volatile private var tensaoMinimaSessaoV: Double? = null
    @Volatile private var tensaoMaximaSessaoV: Double? = null
    @Volatile private var combustivelInicialSessaoPercent: Int? = null
    @Volatile private var combustivelFinalSessaoPercent: Int? = null

    @Volatile
    private var ultimoRelatorioGerado: TripReport? = null

    private val travaLog = Any()
    private val logAcumulado = StringBuilder("Log iniciado.")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        configStore = ConfigStore(applicationContext)
        tripReportStore = TripReportStore(applicationContext)
        instancia = this
        criarCanalNotificacao()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACAO_DESCONECTAR -> {
                encerrar(
                    mensagemFinal = "Desconectado",
                    gerarRelatorio = true,
                    avisarNaNotificacao = false
                )
                return START_NOT_STICKY
            }
            ACAO_CONECTAR -> {
                val endereco = intent.getStringExtra(EXTRA_ENDERECO).orEmpty()
                val nome = intent.getStringExtra(EXTRA_NOME).orEmpty()
                    .ifBlank { "adaptador OBD2" }
                val restaurar = intent.getBooleanExtra(EXTRA_RESTAURAR_SESSAO, false)
                if (endereco.isBlank()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (status == StatusObd.CONECTADO ||
                    status == StatusObd.CENTRAL_SEM_RESPOSTA ||
                    status == StatusObd.CONECTANDO ||
                    status == StatusObd.RECONECTANDO
                ) {
                    // Já há conexão/tentativa em andamento: um loop só.
                    publicarEstado()
                    return START_STICKY
                }
                iniciarTrabalho(endereco, nome, restaurar)
                return START_STICKY
            }
            else -> {
                // Reinício pelo Android (START_STICKY) depois de matar o
                // processo: retoma no mesmo adaptador se havia sessão ativa.
                val salva = sessaoPersistida(applicationContext)
                if (salva == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                registrarLog(
                    "Serviço reiniciado pelo Android: retomando a conexão em " +
                        "${salva.nome} sem zerar a viagem."
                )
                iniciarTrabalho(salva.endereco, salva.nome, restaurarSessao = true)
                return START_STICKY
            }
        }
    }

    /**
     * Tirar o app da lista de recentes NÃO encerra a conexão: o serviço em
     * primeiro plano continua lendo e contando a viagem.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        registrarLog("App removido da tela: conexão continua em segundo plano.")
        atualizarNotificacao(forcar = true)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        // Destruição pelo sistema (não é desconexão manual): fecha o socket
        // e libera o WakeLock, mas mantém a sessão gravada para retomar ao
        // reabrir o app. Quem encerra de verdade é encerrar().
        geracao++
        cliente.fechar()
        liberarWakeLock()
        if (instancia === this) instancia = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Conexão, loop de leitura e reconexão
    // ------------------------------------------------------------------

    private fun iniciarTrabalho(endereco: String, nome: String, restaurarSessao: Boolean) {
        encerrando = false
        jaEncerrou = false
        enderecoAdaptador = endereco
        nomeAdaptador = nome
        tentativaReconexao = 0
        if (restaurarSessao) {
            restaurarSessaoPersistida()
        } else {
            zerarEstatisticasSessao(inicioMillis = 0L)
        }
        status = StatusObd.CONECTANDO
        mensagemStatus = "Conectando em $nome..."
        // Primeiro plano já, antes de abrir o socket: é o que segura o
        // processo vivo em segundo plano.
        if (!entrarEmPrimeiroPlano()) {
            status = StatusObd.ERRO
            mensagemStatus = "Não foi possível iniciar o serviço em segundo plano. " +
                "Confira a permissão de notificação do app e tente de novo."
            limparSessaoPersistida()
            publicarEstado()
            stopSelf()
            return
        }
        adquirirWakeLock()
        gravarSessaoPersistida(ativa = true)
        publicarEstado()
        registrarLog("Conectando em $nome ($endereco) pelo serviço em segundo plano.")

        val minhaGeracao = ++geracao
        thread(name = "obd2-servico") {
            val conectou = conectarEInicializar(minhaGeracao, primeiraConexao = true)
            if (!conectou) {
                if (!encerrando && minhaGeracao == geracao) {
                    falharConexaoInicial()
                }
                return@thread
            }
            loopDeLeitura(minhaGeracao)
        }
    }

    /** Abre o socket e inicializa o ELM327. Fora da thread da tela. */
    private fun conectarEInicializar(minhaGeracao: Int, primeiraConexao: Boolean): Boolean {
        val dispositivo = dispositivoPorEndereco(enderecoAdaptador)
        if (dispositivo == null) {
            registrarLog("Adaptador $enderecoAdaptador não encontrado nos pareados.")
            return false
        }
        try {
            adaptadorBluetooth()?.cancelDiscovery()
        } catch (e: SecurityException) {
            registrarLog("Sem permissão para cancelar busca Bluetooth (seguindo assim mesmo).")
        } catch (e: Exception) {
            registrarLog("cancelDiscovery falhou (seguindo assim mesmo): ${e.message}")
        }

        if (!cliente.conectar(dispositivo)) return false
        if (encerrando || minhaGeracao != geracao) {
            cliente.fechar()
            return false
        }

        val inicializacao = cliente.inicializar()
        registrarLog(inicializacao.mensagem)
        if (!inicializacao.adaptadorRespondeu) {
            cliente.fechar()
            if (primeiraConexao) {
                mensagemStatus = inicializacao.mensagem
            }
            return false
        }

        if (inicioSessaoMillis <= 0L) {
            inicioSessaoMillis = System.currentTimeMillis()
        }
        ultimoInstanteAmostraMs = 0L
        tentativaReconexao = 0
        status = if (inicializacao.centralRespondeu) {
            StatusObd.CONECTADO
        } else {
            StatusObd.CENTRAL_SEM_RESPOSTA
        }
        mensagemStatus = if (inicializacao.centralRespondeu) {
            "CONECTADO: $nomeAdaptador (em segundo plano)"
        } else {
            "Adaptador conectado, central sem resposta. Ligue a chave/motor."
        }
        gravarSessaoPersistida(ativa = true)
        atualizarNotificacao(forcar = true)
        publicarEstado()
        return true
    }

    private fun falharConexaoInicial() {
        status = StatusObd.ERRO
        if (mensagemStatus.isBlank() || mensagemStatus.startsWith("Conectando")) {
            mensagemStatus = "Não consegui conectar no adaptador. Confira: adaptador " +
                "plugado e com luz acesa, chave do carro ligada, e nenhum outro " +
                "app de OBD2 aberto (só um por vez)."
        }
        limparSessaoPersistida()
        publicarEstado()
        encerrarServicoSemRelatorio()
    }

    /** Loop único de leitura: vive no serviço, não na tela. */
    private fun loopDeLeitura(minhaGeracao: Int) {
        var falhasSeguidas = 0
        while (!encerrando && minhaGeracao == geracao) {
            val houveResposta = atualizarLeituraUmaVez()
            if (encerrando || minhaGeracao != geracao) break
            if (houveResposta) {
                falhasSeguidas = 0
                if (status == StatusObd.CENTRAL_SEM_RESPOSTA) {
                    status = StatusObd.CONECTADO
                    mensagemStatus = "CONECTADO: $nomeAdaptador (em segundo plano)"
                }
            } else {
                falhasSeguidas++
                if (falhasSeguidas >= 3) {
                    registrarLog("Conexão perdida: 3 ciclos sem comunicação. Tentando reconectar...")
                    val voltou = tentarReconectar(minhaGeracao)
                    if (encerrando || minhaGeracao != geracao) break
                    if (!voltou) {
                        encerrar(
                            mensagemFinal = "Conexão perdida com o adaptador e não voltou " +
                                "após $MAX_TENTATIVAS_RECONEXAO tentativas. " +
                                "Confira o adaptador e conecte de novo.",
                            gerarRelatorio = true,
                            avisarNaNotificacao = true
                        )
                        break
                    }
                    falhasSeguidas = 0
                }
            }
            publicarEstado()
            atualizarNotificacao(forcar = false)
            gravarSessaoPersistidaSePreciso()
            if (!dormirInterrompivel(400L, minhaGeracao)) break
        }
    }

    /**
     * Reconexão automática com limite e espera crescente, sem zerar a
     * viagem. Desconexão manual (encerrando) interrompe na hora.
     */
    private fun tentarReconectar(minhaGeracao: Int): Boolean {
        cliente.fechar()
        limparLeituraAtual()
        for (tentativa in 1..MAX_TENTATIVAS_RECONEXAO) {
            if (encerrando || minhaGeracao != geracao) return false
            tentativaReconexao = tentativa
            status = StatusObd.RECONECTANDO
            mensagemStatus = "Reconectando em $nomeAdaptador " +
                "(tentativa $tentativa de $MAX_TENTATIVAS_RECONEXAO)..."
            publicarEstado()
            atualizarNotificacao(forcar = true)
            val esperaMs = ESPERAS_RECONEXAO_MS.getOrElse(tentativa - 1) { 30_000L }
            if (!dormirInterrompivel(esperaMs, minhaGeracao)) return false
            registrarLog("Reconexão: tentativa $tentativa de $MAX_TENTATIVAS_RECONEXAO...")
            if (conectarEInicializar(minhaGeracao, primeiraConexao = false)) {
                registrarLog("Reconectado sem zerar a viagem.")
                return true
            }
            cliente.fechar()
        }
        tentativaReconexao = 0
        return false
    }

    /** Dorme em pedaços curtos para a desconexão manual responder rápido. */
    private fun dormirInterrompivel(totalMs: Long, minhaGeracao: Int): Boolean {
        var restante = totalMs
        while (restante > 0L) {
            if (encerrando || minhaGeracao != geracao) return false
            val pedaco = minOf(restante, 200L)
            try {
                Thread.sleep(pedaco)
            } catch (e: InterruptedException) {
                return false
            }
            restante -= pedaco
        }
        return !encerrando && minhaGeracao == geracao
    }

    /** Um ciclo de leitura de PIDs. Devolve false se nada respondeu. */
    private fun atualizarLeituraUmaVez(): Boolean {
        var algumaResposta = false

        val respRpm = cliente.enviar("010C")
        val rpm = if (respRpm.ok) ObdParser.rpm(respRpm.textoBruto) else null
        if (rpm != null) algumaResposta = true
        rpmAtual = rpm

        val respVel = cliente.enviar("010D")
        val velocidadeCarro = if (respVel.ok) {
            ObdParser.velocidadeKmh(respVel.textoBruto)
        } else {
            null
        }
        if (velocidadeCarro != null) algumaResposta = true
        // Velocidade precisa (v1.5): a correção configurada (padrão -2,
        // medição do Franklim) é somada aqui, onde a velocidade é
        // processada, e vale para velocímetro, distância, média/máxima
        // do relatório e km/l instantâneo. Trocar a correção com a
        // viagem em andamento vale dali em diante, sem reescrever o
        // passado. Parado continua 0: nunca negativa nem fantasma.
        val correcao = configStore.carregar().correcaoVelocidadeKmh
        correcaoVelocidadeAtualKmh = correcao
        velocidadeCarroAtualKmh = velocidadeCarro
        val velocidade = velocidadeCarro?.let {
            DiagnosticoMath.corrigirVelocidadeKmh(it, correcao)
        }
        val velocidadePrecisa = velocidadeCarro?.let {
            DiagnosticoMath.corrigirVelocidadePrecisaKmh(it, correcao)
        }
        velocidadeAtualKmh = velocidade

        val respTemp = cliente.enviar("0105")
        val tempMotor = if (respTemp.ok) ObdParser.temperaturaMotorC(respTemp.textoBruto) else null
        if (tempMotor != null) algumaResposta = true
        temperaturaMotorAtualC = tempMotor

        // Tensão: primeiro a leitura do adaptador (ATRV); se falhar, PID 0142.
        val respTensao = cliente.enviar("ATRV")
        var tensao = if (respTensao.ok) ObdParser.tensaoAdaptadorV(respTensao.textoBruto) else null
        if (tensao == null) {
            val respTensaoModulo = cliente.enviar("0142")
            tensao = if (respTensaoModulo.ok) {
                ObdParser.tensaoModuloV(respTensaoModulo.textoBruto)
            } else {
                null
            }
        }
        if (tensao != null) algumaResposta = true
        tensaoAtualV = tensao

        val respCarga = cliente.enviar("0104")
        val carga = if (respCarga.ok) ObdParser.cargaMotorPercent(respCarga.textoBruto) else null
        if (carga != null) algumaResposta = true
        cargaAtualPercent = carga

        val respAcelerador = cliente.enviar("0111")
        val acelerador = if (respAcelerador.ok) {
            ObdParser.aceleradorPercent(respAcelerador.textoBruto)
        } else {
            null
        }
        if (acelerador != null) algumaResposta = true
        aceleradorAtualPercent = acelerador

        val respTempAr = cliente.enviar("010F")
        val tempAr = if (respTempAr.ok) ObdParser.temperaturaArC(respTempAr.textoBruto) else null
        if (tempAr != null) algumaResposta = true
        temperaturaArAtualC = tempAr

        val respComb = cliente.enviar("012F")
        val combustivel = if (respComb.ok) {
            ObdParser.nivelCombustivelPercent(respComb.textoBruto)
        } else {
            null
        }
        if (combustivel != null) algumaResposta = true
        nivelCombustivelAtualPercent = combustivel

        val respMaf = cliente.enviar("0110")
        val maf = if (respMaf.ok) ObdParser.mafGramasPorSegundo(respMaf.textoBruto) else null
        if (maf != null) algumaResposta = true
        mafAtualGramasPorSegundo = maf

        registrarEstatisticasSessao(velocidade, rpm, tempMotor, tensao, combustivel)
        registrarAmostraSessao(velocidade, velocidadePrecisa, maf)
        return algumaResposta
    }

    private fun limparLeituraAtual() {
        rpmAtual = null
        velocidadeAtualKmh = null
        velocidadeCarroAtualKmh = null
        temperaturaMotorAtualC = null
        tensaoAtualV = null
        cargaAtualPercent = null
        aceleradorAtualPercent = null
        temperaturaArAtualC = null
        nivelCombustivelAtualPercent = null
        mafAtualGramasPorSegundo = null
        consumoInstantaneoAtual = null
        ultimoInstanteAmostraMs = 0L
    }

    // ------------------------------------------------------------------
    // Estatísticas da sessão/viagem
    // ------------------------------------------------------------------

    private fun registrarEstatisticasSessao(
        velocidadeKmh: Int?,
        rpm: Int?,
        tempMotorC: Int?,
        tensaoV: Double?,
        combustivelPercent: Int?
    ) {
        if (velocidadeKmh != null) {
            velocidadeMaximaSessaoKmh =
                maxOf(velocidadeMaximaSessaoKmh ?: velocidadeKmh, velocidadeKmh)
        }
        if (rpm != null) {
            rotacaoMaximaSessaoRpm = maxOf(rotacaoMaximaSessaoRpm ?: rpm, rpm)
        }
        if (tempMotorC != null) {
            temperaturaMaximaSessaoC =
                maxOf(temperaturaMaximaSessaoC ?: tempMotorC, tempMotorC)
        }
        if (tensaoV != null) {
            tensaoMinimaSessaoV = minOf(tensaoMinimaSessaoV ?: tensaoV, tensaoV)
            tensaoMaximaSessaoV = maxOf(tensaoMaximaSessaoV ?: tensaoV, tensaoV)
        }
        if (combustivelPercent != null) {
            if (combustivelInicialSessaoPercent == null) {
                combustivelInicialSessaoPercent = combustivelPercent
            }
            combustivelFinalSessaoPercent = combustivelPercent
        }
    }

    /**
     * Integra distância e combustível estimado a partir de velocidade e
     * MAF. Sem MAF a distância continua contando, mas litros/km/l ficam
     * indisponíveis, sem inventar número.
     */
    private fun registrarAmostraSessao(
        velocidadeKmh: Int?,
        velocidadePrecisaKmh: Double?,
        mafGramasPorSegundo: Double?
    ) {
        val agora = System.currentTimeMillis()
        val anterior = ultimoInstanteAmostraMs
        ultimoInstanteAmostraMs = agora
        mafSuportado = mafGramasPorSegundo != null
        if (mafGramasPorSegundo != null) mafVistoNaSessao = true
        consumoInstantaneoAtual =
            if (velocidadeKmh != null && mafGramasPorSegundo != null) {
                ObdParser.consumoEstimadoKmPorLitro(mafGramasPorSegundo, velocidadeKmh)
            } else {
                null
            }
        if (anterior > 0L) {
            val dtSegundos = (agora - anterior) / 1000.0
            // Pausa longa (reconexão etc.) não vira distância falsa.
            if (dtSegundos in 0.0..10.0) {
                if (velocidadePrecisaKmh != null) {
                    // Distância com a velocidade já corrigida (v1.5).
                    distanciaSessaoKm += velocidadePrecisaKmh * dtSegundos / 3600.0
                }
                if (mafGramasPorSegundo != null && mafGramasPorSegundo > 0.0) {
                    val litrosPorHora = ObdParser.litrosPorHoraEstimados(mafGramasPorSegundo)
                    litrosSessao += litrosPorHora * dtSegundos / 3600.0
                }
            }
        }
    }

    private fun sessaoValidaParaRelatorio(): Boolean {
        if (inicioSessaoMillis <= 0L) return false
        val duracaoMs = System.currentTimeMillis() - inicioSessaoMillis
        return distanciaSessaoKm > 0.1 || duracaoMs >= 60_000L
    }

    /** Monta o relatório com os números atuais da sessão (sem salvar). */
    private fun montarRelatorioAtual(fimMillis: Long): TripReport {
        val config = configStore.carregar()
        return TripReport(
            id = fimMillis,
            inicioMillis = inicioSessaoMillis,
            fimMillis = fimMillis,
            distanciaKm = distanciaSessaoKm,
            litrosEstimados = if (mafVistoNaSessao) litrosSessao else null,
            precoLitroReais = config.precoGasolinaReais,
            referenciaKmPorLitro = config.consumoReferenciaKmPorLitro,
            velocidadeMaximaKmh = velocidadeMaximaSessaoKmh,
            rotacaoMaximaRpm = rotacaoMaximaSessaoRpm,
            temperaturaMaximaC = temperaturaMaximaSessaoC,
            tensaoMinimaV = tensaoMinimaSessaoV,
            tensaoMaximaV = tensaoMaximaSessaoV,
            combustivelInicialPercent = combustivelInicialSessaoPercent,
            combustivelFinalPercent = combustivelFinalSessaoPercent
        )
    }

    private fun zerarEstatisticasSessao(inicioMillis: Long) {
        distanciaSessaoKm = 0.0
        litrosSessao = 0.0
        ultimoInstanteAmostraMs = 0L
        mafVistoNaSessao = false
        velocidadeMaximaSessaoKmh = null
        rotacaoMaximaSessaoRpm = null
        temperaturaMaximaSessaoC = null
        tensaoMinimaSessaoV = null
        tensaoMaximaSessaoV = null
        combustivelInicialSessaoPercent = null
        combustivelFinalSessaoPercent = null
        inicioSessaoMillis = inicioMillis
    }

    /** Zera a contagem da viagem (botão na tela), sem desconectar. */
    fun zerarSessao() {
        val conectadoAgora = cliente.conectado
        zerarEstatisticasSessao(
            inicioMillis = if (conectadoAgora) System.currentTimeMillis() else 0L
        )
        if (conectadoAgora) gravarSessaoPersistida(ativa = true)
        atualizarNotificacao(forcar = true)
        publicarEstado()
    }

    /**
     * Finaliza a viagem conectado: salva o relatório final e começa uma
     * contagem nova do zero, sem desconectar.
     */
    fun finalizarViagem(): TripReport? {
        if (!sessaoValidaParaRelatorio()) return null
        val relatorio = montarRelatorioAtual(System.currentTimeMillis())
        tripReportStore.adicionar(relatorio)
        ultimoRelatorioGerado = relatorio
        registrarLog(
            "Relatório final salvo: ${formatarDecimal(relatorio.distanciaKm, 1)} km percorridos."
        )
        zerarEstatisticasSessao(
            inicioMillis = if (cliente.conectado) System.currentTimeMillis() else 0L
        )
        if (cliente.conectado) gravarSessaoPersistida(ativa = true)
        atualizarNotificacao(forcar = true)
        publicarEstado()
        return relatorio
    }

    /**
     * Encerra de verdade (desconexão manual na tela/notificação ou queda
     * sem volta): gera o relatório final da viagem válida, salva no
     * histórico mesmo com o app fechado, para o serviço e some a
     * notificação permanente.
     */
    fun encerrar(mensagemFinal: String, gerarRelatorio: Boolean, avisarNaNotificacao: Boolean) {
        synchronized(travaEncerramento) {
            if (jaEncerrou) return
            jaEncerrou = true
            encerrando = true
            geracao++
            var relatorio: TripReport? = null
            if (gerarRelatorio && sessaoValidaParaRelatorio()) {
                relatorio = montarRelatorioAtual(System.currentTimeMillis())
                tripReportStore.adicionar(relatorio)
                ultimoRelatorioGerado = relatorio
                registrarLog(
                    "Relatório final salvo ao desconectar: " +
                        "${formatarDecimal(relatorio.distanciaKm, 1)} km percorridos."
                )
            }
            cliente.fechar()
            limparLeituraAtual()
            mafSuportado = null
            tentativaReconexao = 0
            status = StatusObd.DESCONECTADO
            mensagemStatus = mensagemFinal
            zerarEstatisticasSessao(inicioMillis = 0L)
            limparSessaoPersistida()
            publicarEstado()
            if (avisarNaNotificacao) {
                mostrarNotificacaoFinal(mensagemFinal, relatorio)
            }
            encerrarServicoSemRelatorio()
        }
    }

    private val travaEncerramento = Any()

    /** Para o serviço e tira a notificação permanente. */
    private fun encerrarServicoSemRelatorio() {
        liberarWakeLock()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            registrarLog("stopForeground falhou: ${e.message}")
        }
        stopSelf()
    }

    // ------------------------------------------------------------------
    // Notificação permanente, WakeLock e estado publicado
    // ------------------------------------------------------------------

    private fun criarCanalNotificacao() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val gerenciador = getSystemService(NotificationManager::class.java) ?: return
        if (gerenciador.getNotificationChannel(CANAL_ID) != null) return
        val canal = NotificationChannel(
            CANAL_ID,
            "Conexão OBD2 em segundo plano",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Mostra km, km/l e gasto enquanto o app lê o carro " +
                "em segundo plano. Desconectou, a notificação some."
            setShowBadge(false)
        }
        gerenciador.createNotificationChannel(canal)
    }

    private fun entrarEmPrimeiroPlano(): Boolean {
        return try {
            val notificacao = montarNotificacao()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Android 14+: tipo connectedDevice declarado no manifesto
                // com a permissão FOREGROUND_SERVICE_CONNECTED_DEVICE.
                startForeground(
                    ID_NOTIFICACAO,
                    notificacao,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
            } else {
                startForeground(ID_NOTIFICACAO, notificacao)
            }
            true
        } catch (e: Exception) {
            registrarLog("startForeground falhou: ${e.message ?: e.javaClass.simpleName}")
            false
        }
    }

    private fun atualizarNotificacao(forcar: Boolean) {
        val agora = System.currentTimeMillis()
        if (!forcar && agora - ultimaAtualizacaoNotificacaoMs < 3_000L) return
        ultimaAtualizacaoNotificacaoMs = agora
        if (status == StatusObd.DESCONECTADO || status == StatusObd.ERRO) return
        try {
            val gerenciador = getSystemService(NotificationManager::class.java) ?: return
            gerenciador.notify(ID_NOTIFICACAO, montarNotificacao())
        } catch (e: Exception) {
            registrarLog("Atualizar notificação falhou: ${e.message}")
        }
    }

    private fun montarNotificacao(): Notification {
        val abrirApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val desconectar = PendingIntent.getService(
            this,
            1,
            Intent(this, ObdService::class.java).setAction(ACAO_DESCONECTAR),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CANAL_ID)
            .setSmallIcon(R.drawable.ic_painel)
            .setContentTitle(
                when (status) {
                    StatusObd.CONECTADO, StatusObd.CENTRAL_SEM_RESPOSTA ->
                        "Meu Carro OBD2 conectado"
                    StatusObd.RECONECTANDO -> "Meu Carro OBD2 reconectando"
                    else -> "Meu Carro OBD2 conectando"
                }
            )
            .setContentText(textoNotificacao())
            .setContentIntent(abrirApp)
            .addAction(R.drawable.ic_painel, "Desconectar", desconectar)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    /** Texto vivo da notificação: km, km/l médio e gasto estimado. */
    private fun textoNotificacao(): String {
        val km = "${formatarDecimal(distanciaSessaoKm, 1)} km"
        return when (status) {
            StatusObd.CONECTANDO -> "Conectando em $nomeAdaptador..."
            StatusObd.RECONECTANDO ->
                "Tentativa $tentativaReconexao de $MAX_TENTATIVAS_RECONEXAO • $km até agora"
            StatusObd.CENTRAL_SEM_RESPOSTA ->
                "Adaptador conectado, central sem resposta • $km"
            else -> {
                val media = if (distanciaSessaoKm > 0.1 && litrosSessao > 0.01) {
                    distanciaSessaoKm / litrosSessao
                } else {
                    null
                }
                val velocidadeTexto = velocidadeAtualKmh?.let { " • $it km/h" } ?: ""
                if (media != null) {
                    val gasto = litrosSessao * configStore.carregar().precoGasolinaReais
                    "$km • ${formatarDecimal(media, 1)} km/l • " +
                        "R$ ${formatarDecimal(gasto, 2)} gastos (estimativa)" +
                        velocidadeTexto
                } else if (mafSuportado == false) {
                    "$km • km/l indisponível (carro sem MAF)" + velocidadeTexto
                } else {
                    "$km percorridos nesta viagem" + velocidadeTexto
                }
            }
        }
    }

    /** Aviso final quando a conexão cai e não volta (some ao tocar). */
    private fun mostrarNotificacaoFinal(mensagem: String, relatorio: TripReport?) {
        try {
            val abrirApp = PendingIntent.getActivity(
                this,
                2,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val detalhe = if (relatorio != null) {
                "Relatório final salvo: ${formatarDecimal(relatorio.distanciaKm, 1)} km " +
                    "percorridos. Toque para abrir."
            } else {
                mensagem
            }
            val notificacao = NotificationCompat.Builder(this, CANAL_ID)
                .setSmallIcon(R.drawable.ic_painel)
                .setContentTitle("Meu Carro OBD2 desconectado")
                .setContentText(detalhe)
                .setStyle(NotificationCompat.BigTextStyle().bigText("$mensagem\n$detalhe"))
                .setContentIntent(abrirApp)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            getSystemService(NotificationManager::class.java)
                ?.notify(ID_NOTIFICACAO_FINAL, notificacao)
        } catch (e: Exception) {
            registrarLog("Notificação final falhou: ${e.message}")
        }
    }

    private fun adquirirWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val energia = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = energia.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MeuCarroOBD2:leitura-segundo-plano"
            ).apply {
                setReferenceCounted(false)
                // Só enquanto conectado; liberado ao desconectar. O prazo
                // longo é só trava de segurança para não drenar a bateria
                // se algo muito errado acontecer.
                acquire(12L * 60L * 60L * 1000L)
            }
        } catch (e: Exception) {
            registrarLog("WakeLock falhou (leitura pode dormir com a tela apagada): ${e.message}")
        }
    }

    private fun liberarWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (e: Exception) {
            // Já liberado; nada a fazer.
        }
        wakeLock = null
    }

    fun snapshot(): EstadoObd {
        val maf = mafAtualGramasPorSegundo
        return EstadoObd(
            status = status,
            mensagem = mensagemStatus,
            nomeAdaptador = nomeAdaptador,
            rpm = rpmAtual,
            velocidadeKmh = velocidadeAtualKmh,
            velocidadeCarroKmh = velocidadeCarroAtualKmh,
            correcaoVelocidadeKmh = correcaoVelocidadeAtualKmh,
            temperaturaMotorC = temperaturaMotorAtualC,
            tensaoV = tensaoAtualV,
            cargaMotorPercent = cargaAtualPercent,
            aceleradorPercent = aceleradorAtualPercent,
            temperaturaArC = temperaturaArAtualC,
            nivelCombustivelPercent = nivelCombustivelAtualPercent,
            mafGramasPorSegundo = maf,
            mafSuportado = mafSuportado,
            consumoInstantaneoKmPorLitro = consumoInstantaneoAtual,
            litrosPorHoraEstimados = maf?.let { ObdParser.litrosPorHoraEstimados(it) },
            distanciaSessaoKm = distanciaSessaoKm,
            litrosSessao = litrosSessao,
            inicioSessaoMillis = inicioSessaoMillis,
            tentativaReconexao = tentativaReconexao,
            relatorioParcial = if (inicioSessaoMillis > 0L) {
                montarRelatorioAtual(System.currentTimeMillis())
            } else {
                null
            },
            ultimoRelatorioGerado = ultimoRelatorioGerado,
            logTexto = synchronized(travaLog) { logAcumulado.toString() }
        )
    }

    private fun publicarEstado() {
        val estado = snapshot()
        ultimoEstado = estado
        avisarOuvintes(estado)
    }

    fun registrarLog(mensagem: String) {
        synchronized(travaLog) {
            logAcumulado.append("\n").append(mensagem)
            if (logAcumulado.length > LIMITE_LOG_CARACTERES) {
                val cortado = logAcumulado.takeLast(LIMITE_LOG_CARACTERES * 2 / 3).toString()
                val limpo = cortado.substringAfter('\n', cortado)
                logAcumulado.setLength(0)
                logAcumulado.append(limpo)
            }
        }
    }

    private fun formatarDecimal(valor: Double, casas: Int): String {
        return String.format(Locale("pt", "BR"), "%.${casas}f", valor)
    }

    // ------------------------------------------------------------------
    // Sessão gravada no aparelho (retomar se o Android matar o processo)
    // ------------------------------------------------------------------

    private fun prefsSessao() =
        applicationContext.getSharedPreferences(PREFS_SESSAO, Context.MODE_PRIVATE)

    private fun gravarSessaoPersistidaSePreciso() {
        val agora = System.currentTimeMillis()
        if (agora - ultimaGravacaoSessaoMs < 5_000L) return
        ultimaGravacaoSessaoMs = agora
        gravarSessaoPersistida(ativa = true)
    }

    private fun gravarSessaoPersistida(ativa: Boolean) {
        try {
            prefsSessao().edit()
                .putBoolean(CHAVE_ATIVA, ativa)
                .putString(CHAVE_ENDERECO, enderecoAdaptador)
                .putString(CHAVE_NOME, nomeAdaptador)
                .putLong(CHAVE_INICIO, inicioSessaoMillis)
                .putLong(CHAVE_DISTANCIA_BITS, distanciaSessaoKm.toRawBits())
                .putLong(CHAVE_LITROS_BITS, litrosSessao.toRawBits())
                .putBoolean(CHAVE_MAF_VISTO, mafVistoNaSessao)
                .putInt(CHAVE_VEL_MAX, velocidadeMaximaSessaoKmh ?: -1)
                .putInt(CHAVE_RPM_MAX, rotacaoMaximaSessaoRpm ?: -1)
                .putInt(CHAVE_TEMP_MAX, temperaturaMaximaSessaoC ?: -999)
                .putFloat(CHAVE_TENSAO_MIN, tensaoMinimaSessaoV?.toFloat() ?: Float.NaN)
                .putFloat(CHAVE_TENSAO_MAX, tensaoMaximaSessaoV?.toFloat() ?: Float.NaN)
                .putInt(CHAVE_COMB_INICIAL, combustivelInicialSessaoPercent ?: -1)
                .putInt(CHAVE_COMB_FINAL, combustivelFinalSessaoPercent ?: -1)
                .apply()
        } catch (e: Exception) {
            registrarLog("Gravar sessão falhou: ${e.message}")
        }
    }

    private fun restaurarSessaoPersistida() {
        try {
            val prefs = prefsSessao()
            inicioSessaoMillis = prefs.getLong(CHAVE_INICIO, 0L)
            distanciaSessaoKm =
                Double.fromBits(prefs.getLong(CHAVE_DISTANCIA_BITS, 0.0.toRawBits()))
            litrosSessao =
                Double.fromBits(prefs.getLong(CHAVE_LITROS_BITS, 0.0.toRawBits()))
            mafVistoNaSessao = prefs.getBoolean(CHAVE_MAF_VISTO, false)
            velocidadeMaximaSessaoKmh = prefs.getInt(CHAVE_VEL_MAX, -1).takeIf { it >= 0 }
            rotacaoMaximaSessaoRpm = prefs.getInt(CHAVE_RPM_MAX, -1).takeIf { it >= 0 }
            temperaturaMaximaSessaoC = prefs.getInt(CHAVE_TEMP_MAX, -999).takeIf { it != -999 }
            tensaoMinimaSessaoV =
                prefs.getFloat(CHAVE_TENSAO_MIN, Float.NaN).takeUnless { it.isNaN() }?.toDouble()
            tensaoMaximaSessaoV =
                prefs.getFloat(CHAVE_TENSAO_MAX, Float.NaN).takeUnless { it.isNaN() }?.toDouble()
            combustivelInicialSessaoPercent =
                prefs.getInt(CHAVE_COMB_INICIAL, -1).takeIf { it >= 0 }
            combustivelFinalSessaoPercent =
                prefs.getInt(CHAVE_COMB_FINAL, -1).takeIf { it >= 0 }
            ultimoInstanteAmostraMs = 0L
            if (inicioSessaoMillis > 0L) {
                registrarLog(
                    "Viagem restaurada: ${formatarDecimal(distanciaSessaoKm, 1)} km " +
                        "já contados antes da interrupção."
                )
            }
        } catch (e: Exception) {
            registrarLog("Restaurar sessão falhou: ${e.message}")
            zerarEstatisticasSessao(inicioMillis = 0L)
        }
    }

    private fun limparSessaoPersistida() {
        try {
            prefsSessao().edit().clear().apply()
        } catch (e: Exception) {
            // Limpeza é só higiene; a próxima conexão sobrescreve.
        }
    }

    // ------------------------------------------------------------------
    // Bluetooth
    // ------------------------------------------------------------------

    private fun adaptadorBluetooth(): BluetoothAdapter? {
        val gerenciador = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        @Suppress("DEPRECATION")
        return gerenciador?.adapter ?: BluetoothAdapter.getDefaultAdapter()
    }

    private fun dispositivoPorEndereco(endereco: String): BluetoothDevice? {
        return try {
            adaptadorBluetooth()?.getRemoteDevice(endereco)
        } catch (e: Exception) {
            registrarLog("Endereço do adaptador inválido ($endereco): ${e.message}")
            null
        }
    }

    data class SessaoPersistida(val endereco: String, val nome: String)

    companion object {
        const val ACAO_CONECTAR = "com.meucarro.obd2.CONECTAR"
        const val ACAO_DESCONECTAR = "com.meucarro.obd2.DESCONECTAR"
        private const val EXTRA_ENDERECO = "endereco"
        private const val EXTRA_NOME = "nome"
        private const val EXTRA_RESTAURAR_SESSAO = "restaurar_sessao"

        private const val CANAL_ID = "conexao_obd2_segundo_plano"
        private const val ID_NOTIFICACAO = 2001
        private const val ID_NOTIFICACAO_FINAL = 2002
        private const val MAX_TENTATIVAS_RECONEXAO = 5
        private val ESPERAS_RECONEXAO_MS = listOf(2_000L, 4_000L, 8_000L, 15_000L, 30_000L)
        private const val LIMITE_LOG_CARACTERES = 14_000

        private const val PREFS_SESSAO = "sessao_obd_segundo_plano"
        private const val CHAVE_ATIVA = "ativa"
        private const val CHAVE_ENDERECO = "endereco"
        private const val CHAVE_NOME = "nome"
        private const val CHAVE_INICIO = "inicio"
        private const val CHAVE_DISTANCIA_BITS = "distancia_bits"
        private const val CHAVE_LITROS_BITS = "litros_bits"
        private const val CHAVE_MAF_VISTO = "maf_visto"
        private const val CHAVE_VEL_MAX = "vel_max"
        private const val CHAVE_RPM_MAX = "rpm_max"
        private const val CHAVE_TEMP_MAX = "temp_max"
        private const val CHAVE_TENSAO_MIN = "tensao_min"
        private const val CHAVE_TENSAO_MAX = "tensao_max"
        private const val CHAVE_COMB_INICIAL = "comb_inicial"
        private const val CHAVE_COMB_FINAL = "comb_final"

        @Volatile
        private var instancia: ObdService? = null

        @Volatile
        private var ultimoEstado: EstadoObd = EstadoObd()

        // Ouvintes fracos: a tela nunca vaza dentro do serviço e some
        // sozinha da lista quando é destruída.
        private val ouvintes = CopyOnWriteArrayList<WeakReference<Ouvinte>>()

        fun estaRodando(): Boolean = instancia != null

        fun estadoAtual(): EstadoObd = instancia?.snapshot() ?: ultimoEstado

        fun registrarOuvinte(ouvinte: Ouvinte) {
            ouvintes.removeAll { it.get() == null || it.get() === ouvinte }
            ouvintes.add(WeakReference(ouvinte))
        }

        fun removerOuvinte(ouvinte: Ouvinte) {
            ouvintes.removeAll { it.get() == null || it.get() === ouvinte }
        }

        private fun avisarOuvintes(estado: EstadoObd) {
            for (referencia in ouvintes) {
                val ouvinte = referencia.get()
                if (ouvinte == null) {
                    ouvintes.remove(referencia)
                } else {
                    try {
                        ouvinte.aoMudarEstado(estado)
                    } catch (e: Exception) {
                        // Tela morrendo não pode derrubar o serviço.
                    }
                }
            }
        }

        /** Inicia o serviço em primeiro plano e manda conectar. */
        fun iniciar(
            contexto: Context,
            endereco: String,
            nome: String,
            restaurarSessao: Boolean
        ) {
            val intencao = Intent(contexto, ObdService::class.java).apply {
                action = ACAO_CONECTAR
                putExtra(EXTRA_ENDERECO, endereco)
                putExtra(EXTRA_NOME, nome)
                putExtra(EXTRA_RESTAURAR_SESSAO, restaurarSessao)
            }
            ContextCompat.startForegroundService(contexto, intencao)
        }

        /** Desconexão manual: nunca reconecta, gera relatório se houver viagem. */
        fun desconectarManual() {
            instancia?.encerrar(
                mensagemFinal = "Desconectado",
                gerarRelatorio = true,
                avisarNaNotificacao = false
            )
        }

        fun finalizarViagem(): TripReport? = instancia?.finalizarViagem()

        fun zerarSessao() {
            instancia?.zerarSessao()
        }

        /** Comando direto (falhas DTC) pela mesma conexão do serviço. */
        fun enviarComando(comando: String, prazoMs: Long): Elm327Client.Resposta? {
            val servico = instancia ?: return null
            if (!servico.cliente.conectado) return null
            return servico.cliente.enviar(comando, prazoMs)
        }

        fun conectado(): Boolean = instancia?.cliente?.conectado == true

        fun adicionarLog(mensagem: String) {
            instancia?.registrarLog(mensagem)
        }

        /**
         * Atualiza notificação/estado após mudar configurações na tela.
         * A correção de velocidade nova vale do próximo ciclo em diante,
         * sem reescrever a distância já contada.
         */
        fun atualizarAposConfiguracao() {
            instancia?.let { servico ->
                servico.correcaoVelocidadeAtualKmh =
                    servico.configStore.carregar().correcaoVelocidadeKmh
                servico.atualizarNotificacao(forcar = true)
                servico.publicarEstado()
            }
        }

        /** Sessão ativa gravada (para retomar ao reabrir o app). */
        fun sessaoPersistida(contexto: Context): SessaoPersistida? {
            return try {
                val prefs = contexto.applicationContext
                    .getSharedPreferences(PREFS_SESSAO, Context.MODE_PRIVATE)
                if (!prefs.getBoolean(CHAVE_ATIVA, false)) return null
                val endereco = prefs.getString(CHAVE_ENDERECO, "").orEmpty()
                if (endereco.isBlank()) return null
                val nome = prefs.getString(CHAVE_NOME, "").orEmpty()
                    .ifBlank { "adaptador OBD2" }
                SessaoPersistida(endereco, nome)
            } catch (e: Exception) {
                null
            }
        }
    }
}
