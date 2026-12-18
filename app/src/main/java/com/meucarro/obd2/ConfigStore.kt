package com.meucarro.obd2

import android.content.Context

/**
 * Configurações editáveis do app.
 *
 * Padrões informados pelo próprio Franklim em conversas anteriores:
 * gasolina a R$ 6,34/litro e consumo de referência de 14 km/l na estrada.
 * São valores dele para referência de conta, editáveis na tela, e não
 * preço atual garantido. A capacidade do tanque começa sem valor (0 =
 * não informada), porque o modelo do carro ainda não foi informado.
 */
data class AppConfig(
    val precoGasolinaReais: Double = 6.34,
    val consumoReferenciaKmPorLitro: Double = 14.0,
    /** 0 significa "ainda não informado". */
    val capacidadeTanqueLitros: Double = 0.0,
    /** -1 significa "não informado manualmente". */
    val litrosRestantesManual: Double = -1.0,
    /**
     * Correção somada à velocidade que o carro informa, em km/h.
     * Padrão -2: medição do Franklim no carro dele (o app marcava
     * 2 km/h a mais). Editável em Configurações; vale dali em diante.
     */
    val correcaoVelocidadeKmh: Double = -2.0
)

class ConfigStore(context: Context) {

    private val prefs = context.getSharedPreferences("configuracoes", Context.MODE_PRIVATE)

    fun carregar(): AppConfig {
        val padrao = AppConfig()
        return AppConfig(
            precoGasolinaReais = prefs.getFloat(
                CHAVE_PRECO, padrao.precoGasolinaReais.toFloat()
            ).toDouble(),
            consumoReferenciaKmPorLitro = prefs.getFloat(
                CHAVE_REFERENCIA, padrao.consumoReferenciaKmPorLitro.toFloat()
            ).toDouble(),
            capacidadeTanqueLitros = prefs.getFloat(
                CHAVE_TANQUE, padrao.capacidadeTanqueLitros.toFloat()
            ).toDouble(),
            litrosRestantesManual = prefs.getFloat(
                CHAVE_LITROS_MANUAL, padrao.litrosRestantesManual.toFloat()
            ).toDouble(),
            correcaoVelocidadeKmh = prefs.getFloat(
                CHAVE_CORRECAO_VELOCIDADE, padrao.correcaoVelocidadeKmh.toFloat()
            ).toDouble()
        )
    }

    fun salvar(config: AppConfig) {
        prefs.edit()
            .putFloat(CHAVE_PRECO, config.precoGasolinaReais.toFloat())
            .putFloat(CHAVE_REFERENCIA, config.consumoReferenciaKmPorLitro.toFloat())
            .putFloat(CHAVE_TANQUE, config.capacidadeTanqueLitros.toFloat())
            .putFloat(CHAVE_LITROS_MANUAL, config.litrosRestantesManual.toFloat())
            .putFloat(CHAVE_CORRECAO_VELOCIDADE, config.correcaoVelocidadeKmh.toFloat())
            .apply()
    }

    companion object {
        private const val CHAVE_PRECO = "preco_gasolina"
        private const val CHAVE_REFERENCIA = "consumo_referencia"
        private const val CHAVE_TANQUE = "capacidade_tanque"
        private const val CHAVE_LITROS_MANUAL = "litros_restantes_manual"
        private const val CHAVE_CORRECAO_VELOCIDADE = "correcao_velocidade_kmh"
    }
}
