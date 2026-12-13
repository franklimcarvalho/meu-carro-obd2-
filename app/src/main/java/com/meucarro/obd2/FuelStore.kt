package com.meucarro.obd2

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Um abastecimento salvo. */
data class FuelEntry(
    val dataHoraMillis: Long,
    val litros: Double,
    val precoPorLitro: Double,
    val kmHodometro: Double,
    val tanqueCheio: Boolean
) {
    val totalReais: Double get() = litros * precoPorLitro
}

/** Resultado do cálculo de consumo médio entre abastecimentos. */
data class ConsumptionResult(
    val kmPorLitro: Double,
    val distanciaKm: Double,
    val litrosUsados: Double,
    /** true quando não havia dois tanques cheios e a conta é aproximada. */
    val estimado: Boolean
)

/** Contas puras de abastecimento, separadas da tela para poder conferir. */
object FuelMath {

    /**
     * Aceita número digitado com vírgula ou ponto: "40,5", "40.5",
     * "1.234,56", "R$ 6,34". Devolve null se não for número válido.
     */
    fun parseDecimal(texto: String): Double? {
        var limpo = texto.trim()
            .replace("R$", "", ignoreCase = true)
            .replace(" ", "")
        if (limpo.isEmpty()) return null
        limpo = if (limpo.contains(',') && limpo.contains('.')) {
            // Formato brasileiro com milhar: 1.234,56
            limpo.replace(".", "").replace(',', '.')
        } else {
            limpo.replace(',', '.')
        }
        val valor = limpo.toDoubleOrNull() ?: return null
        if (valor.isNaN() || valor.isInfinite()) return null
        return valor
    }

    /**
     * Consumo médio entre abastecimentos.
     *
     * Conta certa: entre dois abastecimentos com tanque cheio, somando os
     * litros colocados depois do primeiro tanque cheio até o segundo
     * (inclusive). Sem dois tanques cheios, usa os dois últimos registros
     * e marca o resultado como estimado. Sem dados suficientes, devolve null.
     */
    fun consumoMedio(registros: List<FuelEntry>): ConsumptionResult? {
        if (registros.size < 2) return null
        val ordenados = registros.sortedWith(
            compareBy<FuelEntry> { it.kmHodometro }.thenBy { it.dataHoraMillis }
        )

        val indicesTanqueCheio = ordenados.indices.filter { ordenados[it].tanqueCheio }
        if (indicesTanqueCheio.size >= 2) {
            val inicio = indicesTanqueCheio[indicesTanqueCheio.size - 2]
            val fim = indicesTanqueCheio[indicesTanqueCheio.size - 1]
            val distancia = ordenados[fim].kmHodometro - ordenados[inicio].kmHodometro
            val litros = ordenados.subList(inicio + 1, fim + 1).sumOf { it.litros }
            if (distancia > 0.0 && litros > 0.0) {
                return ConsumptionResult(
                    kmPorLitro = distancia / litros,
                    distanciaKm = distancia,
                    litrosUsados = litros,
                    estimado = false
                )
            }
            return null
        }

        // Sem dois tanques cheios: aproximação com os dois últimos registros.
        val anterior = ordenados[ordenados.size - 2]
        val ultimo = ordenados[ordenados.size - 1]
        val distancia = ultimo.kmHodometro - anterior.kmHodometro
        if (distancia > 0.0 && ultimo.litros > 0.0) {
            return ConsumptionResult(
                kmPorLitro = distancia / ultimo.litros,
                distanciaKm = distancia,
                litrosUsados = ultimo.litros,
                estimado = true
            )
        }
        return null
    }
}

/**
 * Histórico de abastecimentos salvo no aparelho (SharedPreferences com JSON).
 * O registro antigo da versão anterior ("ultimo") não é migrado porque era
 * texto livre sem estrutura; o histórico novo começa do zero.
 */
class FuelStore(context: Context) {

    private val prefs = context.getSharedPreferences("abastecimentos", Context.MODE_PRIVATE)

    fun listar(): List<FuelEntry> {
        val json = prefs.getString(CHAVE_HISTORICO, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            val lista = mutableListOf<FuelEntry>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                lista.add(
                    FuelEntry(
                        dataHoraMillis = item.optLong("dataHora", 0L),
                        litros = item.optDouble("litros", 0.0),
                        precoPorLitro = item.optDouble("preco", 0.0),
                        kmHodometro = item.optDouble("km", 0.0),
                        tanqueCheio = item.optBoolean("tanqueCheio", false)
                    )
                )
            }
            lista.sortedBy { it.dataHoraMillis }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun adicionar(registro: FuelEntry) {
        salvar(listar() + registro)
    }

    /** Exclui o registro mais recente. Devolve false se não havia nenhum. */
    fun excluirUltimo(): Boolean {
        val lista = listar()
        if (lista.isEmpty()) return false
        salvar(lista.dropLast(1))
        return true
    }

    fun limpar() {
        prefs.edit().remove(CHAVE_HISTORICO).apply()
    }

    private fun salvar(lista: List<FuelEntry>) {
        val array = JSONArray()
        for (registro in lista) {
            val item = JSONObject()
            item.put("dataHora", registro.dataHoraMillis)
            item.put("litros", registro.litros)
            item.put("preco", registro.precoPorLitro)
            item.put("km", registro.kmHodometro)
            item.put("tanqueCheio", registro.tanqueCheio)
            array.put(item)
        }
        prefs.edit().putString(CHAVE_HISTORICO, array.toString()).apply()
    }

    companion object {
        private const val CHAVE_HISTORICO = "historico_json"
    }
}
