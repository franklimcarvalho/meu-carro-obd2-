package com.meucarro.obd2

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Lógica pura da v1.5: verificação de falhas (motor e parte elétrica) e
 * correção da velocidade. Sem Android, para poder conferir as contas e
 * as faixas isoladamente. Nada aqui inventa dado: valor que o carro não
 * informou continua null e a tela mostra indisponível.
 */

/** Sistema ao qual um código de falha pertence, para agrupar na tela. */
enum class SistemaFalha(val rotulo: String) {
    MOTOR("Motor"),
    ELETRICA_SENSORES("Elétrica e sensores"),
    EMISSOES("Emissões"),
    TRANSMISSAO("Transmissão"),
    REDE("Rede/comunicação"),
    OUTROS("Outros")
}

/** Como o código foi lido: confirmado, pendente ou permanente. */
enum class TipoFalha(val rotulo: String) {
    CONFIRMADA("confirmada"),
    PENDENTE("pendente"),
    PERMANENTE("permanente")
}

/** Leitura simples de um item do diagnóstico, sem fechar diagnóstico. */
enum class NivelDiagnostico(val rotulo: String) {
    NORMAL("normal"),
    ATENCAO("atenção"),
    CRITICO("crítico"),
    INDETERMINADO("indeterminado")
}

object DiagnosticoMath {

    // ------------------------------------------------------------------
    // Velocidade precisa (correção configurável, padrão -2 km/h)
    // ------------------------------------------------------------------

    /**
     * Velocidade corrigida em km/h: a do carro mais a correção que o
     * usuário configurou (padrão -2, medição do Franklim: o app marcava
     * 2 km/h a mais). Nunca negativa: parado continua 0 e correção
     * negativa nunca gera distância fantasma.
     */
    fun corrigirVelocidadeKmh(velocidadeCarroKmh: Int, correcaoKmh: Double): Int {
        return max(0.0, velocidadeCarroKmh + correcaoKmh).roundToInt()
    }

    /** Mesma correção sem arredondar, para integrar a distância da viagem. */
    fun corrigirVelocidadePrecisaKmh(velocidadeCarroKmh: Int, correcaoKmh: Double): Double {
        return max(0.0, velocidadeCarroKmh + correcaoKmh)
    }

    /** Faixa sã aceita na configuração da correção, em km/h. */
    fun correcaoValida(correcaoKmh: Double): Boolean {
        return !correcaoKmh.isNaN() && !correcaoKmh.isInfinite() &&
            correcaoKmh in -15.0..15.0
    }

    // ------------------------------------------------------------------
    // Agrupamento de códigos de falha por sistema
    // ------------------------------------------------------------------

    // Sensores e circuitos conhecidos do dicionário: vão para
    // "Elétrica e sensores" mesmo quando a faixa do código é de motor.
    private val codigosEletricaSensores = setOf(
        "P0030", "P0036", "P0101", "P0102", "P0106", "P0110", "P0113",
        "P0115", "P0117", "P0118", "P0120", "P0121", "P0130", "P0131",
        "P0133", "P0135", "P0141", "P0191", "P0201", "P0202", "P0203",
        "P0204", "P0230", "P0325", "P0335", "P0340", "P0460", "P0500",
        "P0562", "P0563"
    )

    /**
     * Classifica um código DTC no sistema dele, pela letra e pela faixa
     * numérica (padrão SAE J2012), com exceções conhecidas do dicionário.
     * Código estranho cai em Outros, sem significado inventado.
     */
    // Mistura, termostática e marcha lenta são do motor, mesmo caindo
    // em faixas que, no geral, são de sensores.
    private val codigosMotor = setOf(
        "P0128", "P0171", "P0172", "P0174", "P0175", "P0505", "P0507"
    )

    fun sistemaDoCodigo(codigoBruto: String): SistemaFalha {
        val codigo = codigoBruto.uppercase().trim()
        if (codigo.length < 5) return SistemaFalha.OUTROS
        if (codigo in codigosEletricaSensores) return SistemaFalha.ELETRICA_SENSORES
        if (codigo in codigosMotor) return SistemaFalha.MOTOR
        val numero = codigo.substring(1).toIntOrNull(16) ?: return SistemaFalha.OUTROS
        return when (codigo[0]) {
            'U' -> SistemaFalha.REDE
            'C', 'B' -> SistemaFalha.OUTROS
            'P' -> when (numero) {
                in 0x0700..0x0799 -> SistemaFalha.TRANSMISSAO
                in 0x0400..0x0499 -> SistemaFalha.EMISSOES
                in 0x0600..0x0699 -> SistemaFalha.REDE
                in 0x0500..0x0599 -> SistemaFalha.ELETRICA_SENSORES
                in 0x0100..0x0299 -> SistemaFalha.ELETRICA_SENSORES
                else -> SistemaFalha.MOTOR
            }
            else -> SistemaFalha.OUTROS
        }
    }

    /**
     * Severidade simples e indicativa: falha de ignição e tensão do
     * sistema são as que mais pedem atenção; pendente é para observar.
     * Não é diagnóstico fechado nem ordem de reparo.
     */
    fun severidadeDoCodigo(codigoBruto: String, tipo: TipoFalha): String {
        val codigo = codigoBruto.uppercase().trim()
        val grave = codigo.startsWith("P030") || codigo == "P0562" ||
            codigo == "P0563" || codigo == "P0335"
        return when {
            grave && tipo != TipoFalha.PENDENTE -> "alta"
            tipo == TipoFalha.PENDENTE -> "baixa (observar)"
            else -> "média"
        }
    }

    // ------------------------------------------------------------------
    // Parte elétrica: tensão da bateria/alternador
    // ------------------------------------------------------------------

    /**
     * Interpretação indicativa da tensão, separando motor desligado de
     * motor ligado (carregando). É leitura de referência, não teste
     * completo de bateria nem de alternador.
     */
    fun avaliarTensao(tensaoV: Double?, motorLigado: Boolean): NivelDiagnostico {
        if (tensaoV == null || tensaoV <= 0.0) return NivelDiagnostico.INDETERMINADO
        return if (motorLigado) {
            when {
                tensaoV > 15.0 -> NivelDiagnostico.CRITICO
                tensaoV >= 13.5 -> NivelDiagnostico.NORMAL
                tensaoV >= 13.2 -> NivelDiagnostico.ATENCAO
                else -> NivelDiagnostico.CRITICO
            }
        } else {
            when {
                tensaoV >= 12.4 -> NivelDiagnostico.NORMAL
                tensaoV >= 12.2 -> NivelDiagnostico.ATENCAO
                tensaoV >= 11.8 -> NivelDiagnostico.ATENCAO
                else -> NivelDiagnostico.CRITICO
            }
        }
    }

    /** Explicação curta da tensão, com a faixa declarada. */
    fun explicarTensao(tensaoV: Double?, motorLigado: Boolean): String {
        if (tensaoV == null || tensaoV <= 0.0) {
            return "tensão não informada pelo carro/adaptador"
        }
        val nivel = avaliarTensao(tensaoV, motorLigado)
        return if (motorLigado) {
            when (nivel) {
                NivelDiagnostico.NORMAL ->
                    "carregando dentro do esperado (referência: 13,5 a 14,8 V com motor ligado)"
                NivelDiagnostico.ATENCAO ->
                    "carregamento baixo no limite (referência: 13,5 a 14,8 V; " +
                        "abaixo de 13,2 V pode não estar carregando)"
                NivelDiagnostico.CRITICO -> if (tensaoV > 15.0) {
                    "tensão alta demais: possível sobrecarga do alternador " +
                        "(acima de 15 V pede verificação)"
                } else {
                    "abaixo de 13,2 V com motor ligado: pode não estar " +
                        "carregando (alternador, correia ou cabos pedem verificação)"
                }
                NivelDiagnostico.INDETERMINADO -> "sem leitura para interpretar"
            }
        } else {
            when (nivel) {
                NivelDiagnostico.NORMAL ->
                    "bateria em repouso dentro do esperado (referência: 12,4 a 12,8 V)"
                NivelDiagnostico.ATENCAO ->
                    "bateria em repouso abaixo do ideal (referência: 12,4 a 12,8 V; " +
                        "abaixo de 12,2 V é atenção)"
                NivelDiagnostico.CRITICO ->
                    "bateria em repouso muito baixa (abaixo de 11,8 V): " +
                        "pode falhar na partida e pede teste/carga"
                NivelDiagnostico.INDETERMINADO -> "sem leitura para interpretar"
            }
        }
    }

    // ------------------------------------------------------------------
    // Motor: leituras simples com faixa declarada
    // ------------------------------------------------------------------

    /** Temperatura do motor: atenção a partir de 105 °C, crítico a 115 °C. */
    fun avaliarTemperaturaMotor(temperaturaC: Int?): NivelDiagnostico {
        if (temperaturaC == null) return NivelDiagnostico.INDETERMINADO
        return when {
            temperaturaC >= 115 -> NivelDiagnostico.CRITICO
            temperaturaC >= 105 -> NivelDiagnostico.ATENCAO
            else -> NivelDiagnostico.NORMAL
        }
    }

    /**
     * Ajuste de combustível (fuel trim) em %: perto de 0 é o esperado;
     * afastamento grande indica mistura fora do ideal, sem dizer a causa.
     */
    fun avaliarAjusteCombustivel(percent: Double?): NivelDiagnostico {
        if (percent == null) return NivelDiagnostico.INDETERMINADO
        val afastamento = if (percent < 0.0) -percent else percent
        return when {
            afastamento <= 10.0 -> NivelDiagnostico.NORMAL
            afastamento <= 20.0 -> NivelDiagnostico.ATENCAO
            else -> NivelDiagnostico.CRITICO
        }
    }
}

/** Um monitor de prontidão (PID 0101) com suporte e estado. */
data class MonitorProntidao(
    val nome: String,
    val suportado: Boolean,
    val pronto: Boolean
)

/** Luz da injeção (MIL), nº de falhas e monitores do PID 0101. */
data class EstadoMonitores(
    val luzInjecaoAcesa: Boolean,
    val numeroFalhas: Int,
    val monitores: List<MonitorProntidao>
) {
    val suportados: List<MonitorProntidao> get() = monitores.filter { it.suportado }
    val prontos: List<MonitorProntidao> get() = suportados.filter { it.pronto }
    val naoProntos: List<MonitorProntidao> get() = suportados.filter { !it.pronto }
}
