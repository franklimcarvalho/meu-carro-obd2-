package com.meucarro.obd2

/**
 * Dicionário offline dos códigos de falha mais comuns, em português.
 * Código fora da lista devolve null: a tela avisa que o significado não está
 * cadastrado neste app, em vez de inventar uma explicação.
 */
object DtcDictionary {

    private val descricoes: Map<String, String> = mapOf(
        "P0011" to "Comando de válvulas variável adiantado demais (banco 1)",
        "P0016" to "Correlação entre virabrequim e comando de válvulas fora do esperado (banco 1)",
        "P0030" to "Circuito do aquecedor da sonda lambda antes do catalisador (banco 1)",
        "P0036" to "Circuito do aquecedor da sonda lambda depois do catalisador (banco 1)",
        "P0101" to "Sensor de massa de ar (MAF): faixa ou desempenho fora do esperado",
        "P0102" to "Sensor de massa de ar (MAF): sinal baixo demais",
        "P0106" to "Sensor de pressão do coletor (MAP): faixa ou desempenho fora do esperado",
        "P0110" to "Sensor de temperatura do ar de admissão: circuito com problema",
        "P0113" to "Sensor de temperatura do ar de admissão: sinal alto demais",
        "P0115" to "Sensor de temperatura do motor: circuito com problema",
        "P0117" to "Sensor de temperatura do motor: sinal baixo demais",
        "P0118" to "Sensor de temperatura do motor: sinal alto demais",
        "P0120" to "Sensor de posição da borboleta (TPS): circuito com problema",
        "P0121" to "Sensor de posição da borboleta (TPS): faixa ou desempenho fora do esperado",
        "P0128" to "Motor demorando para aquecer (válvula termostática pode estar travada aberta)",
        "P0130" to "Sonda lambda antes do catalisador: circuito com problema (banco 1)",
        "P0131" to "Sonda lambda antes do catalisador: tensão baixa (banco 1)",
        "P0133" to "Sonda lambda antes do catalisador: resposta lenta (banco 1)",
        "P0135" to "Aquecedor da sonda lambda antes do catalisador com problema (banco 1)",
        "P0141" to "Aquecedor da sonda lambda depois do catalisador com problema (banco 1)",
        "P0171" to "Mistura pobre demais (banco 1): entra ar demais ou falta combustível",
        "P0172" to "Mistura rica demais (banco 1): combustível demais ou ar de menos",
        "P0174" to "Mistura pobre demais (banco 2)",
        "P0175" to "Mistura rica demais (banco 2)",
        "P0191" to "Sensor de pressão do trilho de combustível: faixa ou desempenho fora do esperado",
        "P0201" to "Circuito do bico injetor do cilindro 1 com problema",
        "P0202" to "Circuito do bico injetor do cilindro 2 com problema",
        "P0203" to "Circuito do bico injetor do cilindro 3 com problema",
        "P0204" to "Circuito do bico injetor do cilindro 4 com problema",
        "P0230" to "Circuito primário da bomba de combustível com problema",
        "P0300" to "Falhas de ignição aleatórias em vários cilindros",
        "P0301" to "Falha de ignição no cilindro 1",
        "P0302" to "Falha de ignição no cilindro 2",
        "P0303" to "Falha de ignição no cilindro 3",
        "P0304" to "Falha de ignição no cilindro 4",
        "P0325" to "Sensor de detonação: circuito com problema (banco 1)",
        "P0335" to "Sensor de posição do virabrequim: circuito com problema",
        "P0340" to "Sensor de posição do comando de válvulas: circuito com problema",
        "P0401" to "Recirculação de gases (EGR): fluxo insuficiente",
        "P0402" to "Recirculação de gases (EGR): fluxo excessivo",
        "P0420" to "Eficiência do catalisador abaixo do esperado (banco 1)",
        "P0430" to "Eficiência do catalisador abaixo do esperado (banco 2)",
        "P0440" to "Sistema de evaporação do tanque (EVAP) com problema",
        "P0442" to "Vazamento pequeno no sistema de evaporação do tanque (EVAP)",
        "P0455" to "Vazamento grande no sistema de evaporação do tanque (EVAP) — confira a tampa do tanque",
        "P0460" to "Sensor de nível de combustível: circuito com problema",
        "P0500" to "Sensor de velocidade do veículo: circuito com problema",
        "P0505" to "Sistema de controle da marcha lenta com problema",
        "P0507" to "Marcha lenta acima do esperado",
        "P0562" to "Tensão do sistema elétrico baixa demais",
        "P0563" to "Tensão do sistema elétrico alta demais",
        "P0600" to "Falha de comunicação serial interna do módulo",
        "P0700" to "Módulo do câmbio pediu para acender a luz de injeção",
        "P0705" to "Sensor de posição da alavanca do câmbio automático com problema",
        "P0715" to "Sensor de rotação de entrada do câmbio com problema",
        "P0720" to "Sensor de rotação de saída do câmbio com problema",
        "P0730" to "Relação de marcha do câmbio incorreta",
        "P0740" to "Circuito do conversor de torque do câmbio com problema",
        "C0035" to "Sensor de velocidade da roda dianteira esquerda (ABS) com problema",
        "C0040" to "Sensor de velocidade da roda dianteira direita (ABS) com problema",
        "U0100" to "Perda de comunicação com o módulo do motor (ECM/PCM)",
        "U0101" to "Perda de comunicação com o módulo do câmbio (TCM)",
        "U0121" to "Perda de comunicação com o módulo do ABS",
        "U0155" to "Perda de comunicação com o painel de instrumentos"
    )

    /** Descrição em português, ou null se o código não está cadastrado. */
    fun descricao(codigo: String): String? = descricoes[codigo.uppercase()]

    /** Quantidade de códigos cadastrados (usado na conferência do projeto). */
    fun quantidade(): Int = descricoes.size
}
