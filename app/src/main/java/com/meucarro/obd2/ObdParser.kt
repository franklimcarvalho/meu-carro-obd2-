package com.meucarro.obd2

/**
 * Conversão das respostas do ELM327 em valores do painel e códigos de falha.
 * Funções puras, sem Android, para poder conferir a conta isoladamente.
 */
object ObdParser {

    /** Remove tudo que não é dígito hexadecimal e devolve em maiúsculas. */
    private fun somenteHex(texto: String): String =
        texto.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }

    /** Bytes hexadecimais que aparecem depois do marcador (ex.: "410C"). */
    private fun bytesAposMarcador(resposta: String, marcador: String): List<Int>? {
        val limpo = somenteHex(resposta)
        val indice = limpo.indexOf(marcador)
        if (indice < 0) return null
        val hex = limpo.substring(indice + marcador.length)
        val bytes = mutableListOf<Int>()
        var i = 0
        while (i + 1 < hex.length) {
            val valor = hex.substring(i, i + 2).toIntOrNull(16) ?: break
            bytes.add(valor)
            i += 2
        }
        return bytes
    }

    /** Bytes de dados de um PID do modo 01. Ex.: pid "0C" procura "410C". */
    fun bytesDoPid(resposta: String, pid: String): List<Int>? =
        bytesAposMarcador(resposta, "41" + pid.uppercase())

    /** Rotação do motor em RPM (PID 010C): ((A x 256) + B) / 4. */
    fun rpm(resposta: String): Int? {
        val b = bytesDoPid(resposta, "0C") ?: return null
        if (b.size < 2) return null
        return (b[0] * 256 + b[1]) / 4
    }

    /** Velocidade em km/h (PID 010D). */
    fun velocidadeKmh(resposta: String): Int? {
        val b = bytesDoPid(resposta, "0D") ?: return null
        return b.firstOrNull()
    }

    /** Temperatura do líquido de arrefecimento em °C (PID 0105): A - 40. */
    fun temperaturaMotorC(resposta: String): Int? {
        val b = bytesDoPid(resposta, "05") ?: return null
        return b.firstOrNull()?.minus(40)
    }

    /** Temperatura do ar de admissão em °C (PID 010F): A - 40. */
    fun temperaturaArC(resposta: String): Int? {
        val b = bytesDoPid(resposta, "0F") ?: return null
        return b.firstOrNull()?.minus(40)
    }

    /** Carga calculada do motor em % (PID 0104): A x 100 / 255. */
    fun cargaMotorPercent(resposta: String): Int? {
        val b = bytesDoPid(resposta, "04") ?: return null
        val a = b.firstOrNull() ?: return null
        return a * 100 / 255
    }

    /** Posição do acelerador em % (PID 0111): A x 100 / 255. */
    fun aceleradorPercent(resposta: String): Int? {
        val b = bytesDoPid(resposta, "11") ?: return null
        val a = b.firstOrNull() ?: return null
        return a * 100 / 255
    }

    /** Nível de combustível em % (PID 012F): A x 100 / 255. Nem todo carro informa. */
    fun nivelCombustivelPercent(resposta: String): Int? {
        val b = bytesDoPid(resposta, "2F") ?: return null
        val a = b.firstOrNull() ?: return null
        return a * 100 / 255
    }

    /** Massa de ar admitida em g/s (PID 0110): ((A x 256) + B) / 100. */
    fun mafGramasPorSegundo(resposta: String): Double? {
        val b = bytesDoPid(resposta, "10") ?: return null
        if (b.size < 2) return null
        return (b[0] * 256 + b[1]) / 100.0
    }

    /** Pressão absoluta do coletor em kPa (PID 010B). Nem todo carro informa. */
    fun pressaoColetorKpa(resposta: String): Int? {
        val b = bytesDoPid(resposta, "0B") ?: return null
        return b.firstOrNull()
    }

    /**
     * Ajuste de combustível em % (PID 0106 curto prazo, 0107 longo prazo,
     * banco 1): (A - 128) x 100 / 128. Perto de 0 é o esperado.
     */
    fun ajusteCombustivelPercent(resposta: String, pid: String): Double? {
        val b = bytesDoPid(resposta, pid) ?: return null
        val a = b.firstOrNull() ?: return null
        return (a - 128) * 100.0 / 128.0
    }

    /** Avanço de ignição em graus (PID 010E): A / 2 - 64. */
    fun avancoIgnicaoGraus(resposta: String): Double? {
        val b = bytesDoPid(resposta, "0E") ?: return null
        val a = b.firstOrNull() ?: return null
        return a / 2.0 - 64.0
    }

    /**
     * Luz da injeção (MIL), número de falhas e prontidão dos monitores
     * (PID 0101, 4 bytes A B C D):
     * - A: bit 7 = MIL acesa; bits 0-6 = número de falhas confirmadas;
     * - B: bits 0-2 = monitores contínuos suportados (falha de ignição,
     *   combustível, componentes); bits 4-6 = ainda não prontos;
     *   bit 3 = ignição por compressão (diesel);
     * - C: monitores não contínuos suportados; D: os ainda não prontos.
     * Nomes dos não contínuos são os de ignição por faísca (gasolina/flex).
     * Devolve null se a resposta não trouxer os 4 bytes.
     */
    fun estadoMonitores(resposta: String): EstadoMonitores? {
        val b = bytesDoPid(resposta, "01") ?: return null
        if (b.size < 4) return null
        val byteA = b[0]
        val byteB = b[1]
        val byteC = b[2]
        val byteD = b[3]
        val monitores = mutableListOf<MonitorProntidao>()
        val continuos = listOf(
            "Falha de ignição (monitor contínuo)",
            "Sistema de combustível (monitor contínuo)",
            "Componentes (monitor contínuo)"
        )
        for (bit in 0..2) {
            val suportado = (byteB shr bit) and 1 == 1
            val naoPronto = (byteB shr (bit + 4)) and 1 == 1
            monitores.add(
                MonitorProntidao(
                    nome = continuos[bit],
                    suportado = suportado,
                    pronto = suportado && !naoPronto
                )
            )
        }
        val naoContinuos = listOf(
            "Catalisador",
            "Catalisador aquecido",
            "Evaporação do tanque (EVAP)",
            "Ar secundário",
            "Ar-condicionado",
            "Sensor de oxigênio (sonda lambda)",
            "Aquecedor da sonda lambda",
            "Recirculação de gases (EGR)"
        )
        for (bit in 0..7) {
            val suportado = (byteC shr bit) and 1 == 1
            val naoPronto = (byteD shr bit) and 1 == 1
            monitores.add(
                MonitorProntidao(
                    nome = naoContinuos[bit],
                    suportado = suportado,
                    pronto = suportado && !naoPronto
                )
            )
        }
        return EstadoMonitores(
            luzInjecaoAcesa = (byteA shr 7) and 1 == 1,
            numeroFalhas = byteA and 0x7F,
            monitores = monitores
        )
    }

    /** Tensão do módulo de controle em V (PID 0142): ((A x 256) + B) / 1000. */
    fun tensaoModuloV(resposta: String): Double? {
        val b = bytesDoPid(resposta, "42") ?: return null
        if (b.size < 2) return null
        return (b[0] * 256 + b[1]) / 1000.0
    }

    /** Tensão lida pelo próprio adaptador (comando ATRV, ex.: "12.6V"). */
    fun tensaoAdaptadorV(resposta: String): Double? {
        val regex = Regex("""(\d+(?:[.,]\d+)?)\s*V""", RegexOption.IGNORE_CASE)
        val achado = regex.find(resposta) ?: return null
        return achado.groupValues[1].replace(',', '.').toDoubleOrNull()
    }

    /**
     * Consumo instantâneo ESTIMADO em km/l a partir do MAF.
     * Conta para gasolina: ar/combustível 14,7:1 e gasolina a 745 g/l.
     * Com etanol a conta muda; por isso a tela rotula como estimativa.
     */
    fun consumoEstimadoKmPorLitro(mafGramasPorSegundo: Double, velocidadeKmh: Int): Double? {
        if (mafGramasPorSegundo <= 0.0 || velocidadeKmh <= 5) return null
        val litrosPorHora = litrosPorHoraEstimados(mafGramasPorSegundo)
        if (litrosPorHora <= 0.0) return null
        return velocidadeKmh / litrosPorHora
    }

    /**
     * Vazão de combustível ESTIMADA em litros/hora a partir do MAF
     * (gasolina: ar/combustível 14,7:1, 745 g/l). É o número que faz
     * sentido com o carro parado/marcha lenta, quando km/l não existe.
     */
    fun litrosPorHoraEstimados(mafGramasPorSegundo: Double): Double {
        if (mafGramasPorSegundo <= 0.0) return 0.0
        return mafGramasPorSegundo / 14.7 / 745.0 * 3600.0
    }

    /**
     * Decodifica os códigos de falha de uma resposta do modo 03
     * (confirmadas, marcador "43"), 07 (pendentes, marcador "47") ou
     * 0A (permanentes, marcador "4A"; nem todo carro/ELM responde).
     *
     * Trata os formatos comuns:
     * - KWP/ISO: "43 01 33 04 20 00 00" (pares de bytes, 0000 é enchimento);
     * - CAN: "43 02 01 33 04 20" (primeiro byte é a quantidade de códigos);
     * - CAN com vários quadros: linhas "0: 43 02 ..." e "1: ...".
     */
    fun codigosDeFalha(resposta: String, modo: Int): List<String> {
        val marcador = when (modo) {
            7 -> "47"
            10 -> "4A"
            else -> "43"
        }
        val bytes = mutableListOf<Int>()

        for (linhaBruta in resposta.lines()) {
            var linha = linhaBruta.trim().removeSuffix(">").trim()
            // Remove índice de quadro do ELM327 em respostas longas: "0: ...", "1: ..."
            val indiceQuadro = Regex("""^[0-9A-Fa-f]:\s*""").find(linha)
            if (indiceQuadro != null) {
                linha = linha.substring(indiceQuadro.range.last + 1).trim()
            }
            if (linha.isEmpty()) continue
            // Só aceita linhas formadas por hexadecimal e espaços.
            if (!linha.matches(Regex("""[0-9A-Fa-f ]+"""))) continue

            val hex = somenteHex(linha)
            val conteudo = if (hex.startsWith(marcador)) {
                hex.substring(marcador.length)
            } else if (bytes.isNotEmpty()) {
                // Linha de continuação de uma resposta com vários quadros.
                hex
            } else {
                continue
            }
            var i = 0
            while (i + 1 < conteudo.length) {
                val valor = conteudo.substring(i, i + 2).toIntOrNull(16) ?: break
                bytes.add(valor)
                i += 2
            }
        }

        if (bytes.isEmpty()) return emptyList()

        // Formato CAN: primeiro byte = quantidade de códigos, resto é enchimento zero.
        val primeiro = bytes[0]
        val dados: List<Int> = if (primeiro in 1..40 &&
            bytes.size >= 1 + primeiro * 2 &&
            bytes.drop(1 + primeiro * 2).all { it == 0 }
        ) {
            bytes.subList(1, 1 + primeiro * 2)
        } else {
            bytes
        }

        val codigos = mutableListOf<String>()
        var i = 0
        while (i + 1 < dados.size) {
            val a = dados[i]
            val b = dados[i + 1]
            i += 2
            if (a == 0 && b == 0) continue // enchimento, não é falha
            codigos.add(decodificarDtc(a, b))
        }
        return codigos.distinct()
    }

    /** Um par de bytes vira código no formato P0133, C1234, B0100, U0100... */
    private fun decodificarDtc(a: Int, b: Int): String {
        val letra = when ((a shr 6) and 0x03) {
            0 -> 'P' // motor e câmbio
            1 -> 'C' // chassi
            2 -> 'B' // carroceria
            else -> 'U' // rede/comunicação
        }
        val segundoDigito = (a shr 4) and 0x03
        val terceiroDigito = a and 0x0F
        return buildString {
            append(letra)
            append(segundoDigito)
            append(terceiroDigito.toString(16).uppercase())
            append(((b shr 4) and 0x0F).toString(16).uppercase())
            append((b and 0x0F).toString(16).uppercase())
        }
    }
}
