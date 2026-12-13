package com.meucarro.obd2

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Relatório final de desempenho de uma viagem/sessão.
 *
 * Litros, km/l e gasto são estimativas a partir do MAF (gasolina), com o
 * preço do litro usado na conta guardado no próprio relatório. Campo null
 * significa "o carro não informou / não deu para medir" e é exibido como
 * indisponível, nunca preenchido com número inventado.
 */
data class TripReport(
    val id: Long,
    val inicioMillis: Long,
    val fimMillis: Long,
    val distanciaKm: Double,
    /** Null quando o carro não informou MAF na sessão. */
    val litrosEstimados: Double?,
    val precoLitroReais: Double,
    val referenciaKmPorLitro: Double,
    val velocidadeMaximaKmh: Int?,
    val rotacaoMaximaRpm: Int?,
    val temperaturaMaximaC: Int?,
    val tensaoMinimaV: Double?,
    val tensaoMaximaV: Double?,
    val combustivelInicialPercent: Int?,
    val combustivelFinalPercent: Int?
) {
    val duracaoSegundos: Long
        get() = ((fimMillis - inicioMillis) / 1000L).coerceAtLeast(0L)

    /** km/l médio = km percorridos / litros estimados. */
    val kmPorLitro: Double?
        get() = TripMath.kmPorLitro(distanciaKm, litrosEstimados)

    /** Gasto estimado = litros estimados x preço do litro usado. */
    val gastoReais: Double?
        get() = TripMath.gastoReais(litrosEstimados, precoLitroReais)

    /** Custo por km = gasto / km percorridos. */
    val custoPorKmReais: Double?
        get() = TripMath.custoPorKmReais(gastoReais, distanciaKm)

    /** Velocidade média = km percorridos / duração em horas. */
    val velocidadeMediaKmh: Double?
        get() = TripMath.velocidadeMediaKmh(distanciaKm, duracaoSegundos)

    /** Gasto que a mesma distância teria na referência (comparação). */
    val gastoNaReferenciaReais: Double?
        get() = TripMath.gastoNaReferenciaReais(
            distanciaKm,
            referenciaKmPorLitro,
            precoLitroReais
        )
}

/** Contas puras do relatório, separadas da tela para poder conferir. */
object TripMath {

    fun kmPorLitro(distanciaKm: Double, litrosEstimados: Double?): Double? {
        val litros = litrosEstimados ?: return null
        return if (distanciaKm > 0.1 && litros > 0.01) distanciaKm / litros else null
    }

    fun gastoReais(litrosEstimados: Double?, precoLitroReais: Double): Double? {
        val litros = litrosEstimados ?: return null
        return if (precoLitroReais > 0.0) litros * precoLitroReais else null
    }

    fun custoPorKmReais(gastoReais: Double?, distanciaKm: Double): Double? {
        val gasto = gastoReais ?: return null
        return if (distanciaKm > 0.1) gasto / distanciaKm else null
    }

    fun velocidadeMediaKmh(distanciaKm: Double, duracaoSegundos: Long): Double? {
        return if (duracaoSegundos > 0L) {
            distanciaKm / (duracaoSegundos / 3600.0)
        } else {
            null
        }
    }

    fun gastoNaReferenciaReais(
        distanciaKm: Double,
        referenciaKmPorLitro: Double,
        precoLitroReais: Double
    ): Double? {
        return if (distanciaKm > 0.1 && referenciaKmPorLitro > 0.0 && precoLitroReais > 0.0) {
            distanciaKm / referenciaKmPorLitro * precoLitroReais
        } else {
            null
        }
    }
}

/**
 * Histórico de relatórios finais salvo no aparelho (SharedPreferences com
 * JSON, sem dependência nova). Guarda os últimos [LIMITE_RELATORIOS].
 */
class TripReportStore(context: Context) {

    private val prefs = context.getSharedPreferences("relatorios_viagem", Context.MODE_PRIVATE)

    /** Relatórios salvos, do mais recente para o mais antigo. */
    fun listar(): List<TripReport> {
        val json = prefs.getString(CHAVE_RELATORIOS, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            val lista = mutableListOf<TripReport>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                lista.add(
                    TripReport(
                        id = item.optLong("id", item.optLong("fim", 0L)),
                        inicioMillis = item.optLong("inicio", 0L),
                        fimMillis = item.optLong("fim", 0L),
                        distanciaKm = item.optDouble("distanciaKm", 0.0),
                        litrosEstimados = lerDoubleOuNull(item, "litrosEstimados"),
                        precoLitroReais = item.optDouble("precoLitro", 0.0),
                        referenciaKmPorLitro = item.optDouble("referenciaKmPorLitro", 0.0),
                        velocidadeMaximaKmh = lerIntOuNull(item, "velocidadeMaximaKmh"),
                        rotacaoMaximaRpm = lerIntOuNull(item, "rotacaoMaximaRpm"),
                        temperaturaMaximaC = lerIntOuNull(item, "temperaturaMaximaC"),
                        tensaoMinimaV = lerDoubleOuNull(item, "tensaoMinimaV"),
                        tensaoMaximaV = lerDoubleOuNull(item, "tensaoMaximaV"),
                        combustivelInicialPercent = lerIntOuNull(
                            item,
                            "combustivelInicialPercent"
                        ),
                        combustivelFinalPercent = lerIntOuNull(
                            item,
                            "combustivelFinalPercent"
                        )
                    )
                )
            }
            lista.sortedByDescending { it.fimMillis }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun adicionar(relatorio: TripReport) {
        salvar((listOf(relatorio) + listar()).take(LIMITE_RELATORIOS))
    }

    /** Exclui um relatório pelo id. Devolve false se não existia. */
    fun excluir(id: Long): Boolean {
        val lista = listar()
        val restante = lista.filter { it.id != id }
        if (restante.size == lista.size) return false
        salvar(restante)
        return true
    }

    private fun salvar(lista: List<TripReport>) {
        val array = JSONArray()
        for (relatorio in lista) {
            val item = JSONObject()
            item.put("id", relatorio.id)
            item.put("inicio", relatorio.inicioMillis)
            item.put("fim", relatorio.fimMillis)
            item.put("distanciaKm", relatorio.distanciaKm)
            gravarDoubleOuNull(item, "litrosEstimados", relatorio.litrosEstimados)
            item.put("precoLitro", relatorio.precoLitroReais)
            item.put("referenciaKmPorLitro", relatorio.referenciaKmPorLitro)
            gravarIntOuNull(item, "velocidadeMaximaKmh", relatorio.velocidadeMaximaKmh)
            gravarIntOuNull(item, "rotacaoMaximaRpm", relatorio.rotacaoMaximaRpm)
            gravarIntOuNull(item, "temperaturaMaximaC", relatorio.temperaturaMaximaC)
            gravarDoubleOuNull(item, "tensaoMinimaV", relatorio.tensaoMinimaV)
            gravarDoubleOuNull(item, "tensaoMaximaV", relatorio.tensaoMaximaV)
            gravarIntOuNull(
                item,
                "combustivelInicialPercent",
                relatorio.combustivelInicialPercent
            )
            gravarIntOuNull(
                item,
                "combustivelFinalPercent",
                relatorio.combustivelFinalPercent
            )
            array.put(item)
        }
        prefs.edit().putString(CHAVE_RELATORIOS, array.toString()).apply()
    }

    private fun lerDoubleOuNull(item: JSONObject, chave: String): Double? {
        return if (item.isNull(chave)) null else item.optDouble(chave, 0.0)
    }

    private fun lerIntOuNull(item: JSONObject, chave: String): Int? {
        return if (item.isNull(chave)) null else item.optInt(chave, 0)
    }

    private fun gravarDoubleOuNull(item: JSONObject, chave: String, valor: Double?) {
        if (valor == null) item.put(chave, JSONObject.NULL) else item.put(chave, valor)
    }

    private fun gravarIntOuNull(item: JSONObject, chave: String, valor: Int?) {
        if (valor == null) item.put(chave, JSONObject.NULL) else item.put(chave, valor)
    }

    companion object {
        private const val CHAVE_RELATORIOS = "relatorios_json"
        const val LIMITE_RELATORIOS = 50
    }
}
