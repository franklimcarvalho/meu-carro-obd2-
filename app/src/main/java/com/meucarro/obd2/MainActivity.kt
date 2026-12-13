package com.meucarro.obd2

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Tela única do Meu Carro OBD2.
 *
 * - Conecta em adaptador ELM327 Bluetooth clássico já pareado (SPP/RFCOMM).
 * - Painel ao vivo, leitura/apagamento de falhas e abastecimento com histórico.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var txtStatus: TextView
    private lateinit var txtRpm: TextView
    private lateinit var txtVel: TextView
    private lateinit var txtTemp: TextView
    private lateinit var txtTensao: TextView
    private lateinit var txtCarga: TextView
    private lateinit var txtAcelerador: TextView
    private lateinit var txtTempAr: TextView
    private lateinit var txtComb: TextView
    private lateinit var txtConsumo: TextView
    private lateinit var txtFalhas: TextView
    private lateinit var txtConsumoMedio: TextView
    private lateinit var txtHistorico: TextView
    private lateinit var txtLog: TextView
    private lateinit var btnConectar: Button
    private lateinit var edtLitros: EditText
    private lateinit var edtPreco: EditText
    private lateinit var edtKm: EditText
    private lateinit var chkTanqueCheio: CheckBox

    // Seções do menu em grade e área de consumo/tanque
    private lateinit var secPainel: View
    private lateinit var secConsumo: View
    private lateinit var secFalhas: View
    private lateinit var secAbastecimento: View
    private lateinit var secConfig: View
    private lateinit var txtConsumoInstantaneo: TextView
    private lateinit var txtConsumoSessao: TextView
    private lateinit var txtDistanciaSessao: TextView
    private lateinit var txtLitrosSessao: TextView
    private lateinit var txtCustoSessao: TextView
    private lateinit var txtCustoPorKm: TextView
    private lateinit var txtConsumoTanque: TextView
    private lateinit var txtLitrosRestantes: TextView
    private lateinit var txtAutonomia: TextView
    private lateinit var txtConfigAtual: TextView

    // Painel estilo cluster (v1.2): medidores, barras e status pulsante
    private lateinit var gaugeVelocidade: GaugeView
    private lateinit var gaugeRotacao: GaugeView
    private lateinit var barTemp: LevelBarView
    private lateinit var barComb: LevelBarView
    private lateinit var barCarga: LevelBarView
    private lateinit var barAcelerador: LevelBarView
    private lateinit var dotStatus: View
    private lateinit var txtAutonomiaPainel: TextView
    private var animadorPulso: ObjectAnimator? = null
    private lateinit var edtLitrosRestantesManual: EditText
    private lateinit var edtCfgPreco: EditText
    private lateinit var edtCfgReferencia: EditText
    private lateinit var edtCfgTanque: EditText

    private val cliente = Elm327Client { mensagem -> registrarLog(mensagem) }
    private lateinit var fuelStore: FuelStore
    private lateinit var configStore: ConfigStore
    private var config: AppConfig = AppConfig()

    // Sessão/viagem: distância e combustível estimado integrados no tempo.
    @Volatile
    private var distanciaSessaoKm: Double = 0.0

    @Volatile
    private var litrosSessao: Double = 0.0

    @Volatile
    private var ultimoInstanteAmostraMs: Long = 0L

    @Volatile
    private var ultimoConsumoInstantaneo: Double? = null

    @Volatile
    private var mafSuportado: Boolean? = null

    @Volatile
    private var ultimoNivelCombustivelPercent: Int? = null

    /** Contador de geração: invalida loops antigos ao desconectar/reconectar. */
    @Volatile
    private var geracao: Int = 0

    @Volatile
    private var conectando: Boolean = false

    @Volatile
    private var painelRodando: Boolean = false

    @Volatile
    private var operacaoFalhasRodando: Boolean = false

    private val formatoData = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        fuelStore = FuelStore(this)
        configStore = ConfigStore(this)
        config = configStore.carregar()

        txtStatus = findViewById(R.id.txtStatus)
        txtRpm = findViewById(R.id.txtRpm)
        txtVel = findViewById(R.id.txtVel)
        txtTemp = findViewById(R.id.txtTemp)
        txtTensao = findViewById(R.id.txtTensao)
        txtCarga = findViewById(R.id.txtCarga)
        txtAcelerador = findViewById(R.id.txtAcelerador)
        txtTempAr = findViewById(R.id.txtTempAr)
        txtComb = findViewById(R.id.txtComb)
        txtConsumo = findViewById(R.id.txtConsumo)
        txtFalhas = findViewById(R.id.txtFalhas)
        txtConsumoMedio = findViewById(R.id.txtConsumoMedio)
        txtHistorico = findViewById(R.id.txtHistorico)
        txtLog = findViewById(R.id.txtLog)
        btnConectar = findViewById(R.id.btnConectar)
        edtLitros = findViewById(R.id.edtLitros)
        edtPreco = findViewById(R.id.edtPreco)
        edtKm = findViewById(R.id.edtKm)
        chkTanqueCheio = findViewById(R.id.chkTanqueCheio)
        secPainel = findViewById(R.id.secPainel)
        secConsumo = findViewById(R.id.secConsumo)
        secFalhas = findViewById(R.id.secFalhas)
        secAbastecimento = findViewById(R.id.secAbastecimento)
        secConfig = findViewById(R.id.secConfig)
        txtConsumoInstantaneo = findViewById(R.id.txtConsumoInstantaneo)
        txtConsumoSessao = findViewById(R.id.txtConsumoSessao)
        txtDistanciaSessao = findViewById(R.id.txtDistanciaSessao)
        txtLitrosSessao = findViewById(R.id.txtLitrosSessao)
        txtCustoSessao = findViewById(R.id.txtCustoSessao)
        txtCustoPorKm = findViewById(R.id.txtCustoPorKm)
        txtConsumoTanque = findViewById(R.id.txtConsumoTanque)
        txtLitrosRestantes = findViewById(R.id.txtLitrosRestantes)
        txtAutonomia = findViewById(R.id.txtAutonomia)
        txtConfigAtual = findViewById(R.id.txtConfigAtual)
        edtLitrosRestantesManual = findViewById(R.id.edtLitrosRestantesManual)
        edtCfgPreco = findViewById(R.id.edtCfgPreco)
        edtCfgReferencia = findViewById(R.id.edtCfgReferencia)
        edtCfgTanque = findViewById(R.id.edtCfgTanque)
        gaugeVelocidade = findViewById(R.id.gaugeVelocidade)
        gaugeRotacao = findViewById(R.id.gaugeRotacao)
        barTemp = findViewById(R.id.barTemp)
        barComb = findViewById(R.id.barComb)
        barCarga = findViewById(R.id.barCarga)
        barAcelerador = findViewById(R.id.barAcelerador)
        dotStatus = findViewById(R.id.dotStatus)
        txtAutonomiaPainel = findViewById(R.id.txtAutonomiaPainel)
        configurarMedidores()

        btnConectar.setOnClickListener { iniciarConexao() }
        findViewById<Button>(R.id.btnDesconectar).setOnClickListener { desconectar() }
        findViewById<Button>(R.id.menuPainel).setOnClickListener { mostrarSecao(secPainel) }
        findViewById<Button>(R.id.menuConsumo).setOnClickListener { mostrarSecao(secConsumo) }
        findViewById<Button>(R.id.menuFalhas).setOnClickListener { mostrarSecao(secFalhas) }
        findViewById<Button>(R.id.menuAbastecimentos).setOnClickListener {
            mostrarSecao(secAbastecimento)
        }
        findViewById<Button>(R.id.menuConfig).setOnClickListener { mostrarSecao(secConfig) }
        findViewById<Button>(R.id.btnZerarSessao).setOnClickListener {
            zerarSessao()
            mostrarToast("Sessão/viagem zerada.")
        }
        findViewById<Button>(R.id.btnSalvarLitrosManual).setOnClickListener {
            salvarLitrosRestantesManual()
        }
        findViewById<Button>(R.id.btnSalvarConfig).setOnClickListener { salvarConfiguracoes() }
        findViewById<Button>(R.id.btnLerFalhas).setOnClickListener { lerFalhas(modo = 3) }
        findViewById<Button>(R.id.btnLerPendentes).setOnClickListener { lerFalhas(modo = 7) }
        findViewById<Button>(R.id.btnApagarFalhas).setOnClickListener { confirmarApagarFalhas() }
        findViewById<Button>(R.id.btnAbastecer).setOnClickListener { salvarAbastecimento() }
        findViewById<Button>(R.id.btnExcluirUltimo).setOnClickListener { confirmarExcluirUltimo() }
        findViewById<Button>(R.id.btnLimparHistorico).setOnClickListener { confirmarLimparHistorico() }

        preencherCamposConfiguracao()
        atualizarHistoricoAbastecimento()
        atualizarAreaConsumo()
        // Painel "acorda" ao abrir, como cluster ao ligar a chave.
        gaugeVelocidade.post { varreduraPainel() }
        registrarLog("App pronto. Pareie o adaptador em Configurações > Bluetooth (PIN 1234 ou 0000) e toque em CONECTAR OBD2.")
    }

    override fun onDestroy() {
        animadorPulso?.cancel()
        animadorPulso = null
        geracao++
        painelRodando = false
        conectando = false
        cliente.fechar()
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Menu em grade, configurações e área de consumo/tanque
    // ------------------------------------------------------------------

    private fun mostrarSecao(secao: View) {
        for (atual in listOf(secPainel, secConsumo, secFalhas, secAbastecimento, secConfig)) {
            atual.visibility = if (atual === secao) View.VISIBLE else View.GONE
        }
        atualizarMenuAtivo(secao)
        if (secao === secConsumo) atualizarAreaConsumo()
    }

    /** Destaca no menu em grade a seção aberta. */
    private fun atualizarMenuAtivo(secao: View) {
        val botoes = listOf(
            secPainel to R.id.menuPainel,
            secConsumo to R.id.menuConsumo,
            secFalhas to R.id.menuFalhas,
            secAbastecimento to R.id.menuAbastecimentos,
            secConfig to R.id.menuConfig
        )
        for ((secaoDoBotao, idBotao) in botoes) {
            findViewById<Button>(idBotao).setBackgroundResource(
                if (secaoDoBotao === secao) R.drawable.bg_menu_ativo else R.drawable.bg_menu
            )
        }
    }

    /** Configura escalas dos medidores do cluster. */
    private fun configurarMedidores() {
        gaugeVelocidade.titulo = "VELOCIDADE"
        gaugeVelocidade.unidade = "km/h"
        gaugeVelocidade.valorMaximo = 200f
        gaugeVelocidade.passoTick = 20f
        gaugeVelocidade.casasDecimais = 0
        gaugeVelocidade.mostrarZeroQuandoSemValor = true

        gaugeRotacao.titulo = "ROTAÇÃO"
        gaugeRotacao.unidade = "RPM x1000"
        gaugeRotacao.valorMaximo = 8f
        gaugeRotacao.passoTick = 1f
        gaugeRotacao.faixaVermelhaInicio = 6f
        gaugeRotacao.casasDecimais = 1
        gaugeRotacao.mostrarZeroQuandoSemValor = true
    }

    /** Varredura inicial dos ponteiros, como painel ao ligar a chave. */
    private fun varreduraPainel() {
        if (!::gaugeVelocidade.isInitialized) return
        gaugeVelocidade.varreduraInicial()
        gaugeRotacao.varreduraInicial()
    }

    /** Alimenta os medidores com os mesmos dados dos textos do painel. */
    private fun atualizarMedidores(velocidadeKmh: Int?, rpm: Int?) {
        runOnUiThread {
            if (!::gaugeVelocidade.isInitialized) return@runOnUiThread
            gaugeVelocidade.setValor(velocidadeKmh?.toFloat())
            gaugeRotacao.setValor(rpm?.let { it / 1000f })
        }
    }

    /** Barra de nível percentual (null = indisponível, barra vazia). */
    private fun atualizarBarraPercent(barra: LevelBarView, percent: Int?, corHex: String) {
        runOnUiThread {
            barra.setNivel(percent?.let { it / 100f }, Color.parseColor(corHex))
        }
    }

    private fun preencherCamposConfiguracao() {
        edtCfgPreco.setText(formatarDecimal(config.precoGasolinaReais, 2))
        edtCfgReferencia.setText(formatarDecimal(config.consumoReferenciaKmPorLitro, 1))
        edtCfgTanque.setText(
            if (config.capacidadeTanqueLitros > 0.0) {
                formatarDecimal(config.capacidadeTanqueLitros, 1)
            } else {
                ""
            }
        )
        edtLitrosRestantesManual.setText(
            if (config.litrosRestantesManual >= 0.0) {
                formatarDecimal(config.litrosRestantesManual, 1)
            } else {
                ""
            }
        )
        atualizarTextoConfigAtual()
    }

    private fun atualizarTextoConfigAtual() {
        val tanque = if (config.capacidadeTanqueLitros > 0.0) {
            "${formatarDecimal(config.capacidadeTanqueLitros, 1)} l"
        } else {
            "não informada (preencha abaixo)"
        }
        definirTexto(
            txtConfigAtual,
            "Valores atuais: gasolina R$ ${formatarDecimal(config.precoGasolinaReais, 2)}/litro • " +
                "consumo de referência ${formatarDecimal(config.consumoReferenciaKmPorLitro, 1)} km/l • " +
                "capacidade do tanque: $tanque"
        )
    }

    private fun salvarConfiguracoes() {
        val preco = FuelMath.parseDecimal(edtCfgPreco.text.toString())
        val referencia = FuelMath.parseDecimal(edtCfgReferencia.text.toString())
        val tanqueTexto = edtCfgTanque.text.toString().trim()
        val tanque = if (tanqueTexto.isEmpty()) 0.0 else FuelMath.parseDecimal(tanqueTexto)
        when {
            preco == null || preco <= 0.0 -> {
                mostrarToast("Informe o preço da gasolina por litro (ex.: 6,34).")
                return
            }
            referencia == null || referencia <= 0.0 -> {
                mostrarToast("Informe o consumo de referência em km/l (ex.: 14).")
                return
            }
            tanque == null || tanque < 0.0 -> {
                mostrarToast("Capacidade do tanque inválida. Deixe vazio se ainda não souber.")
                return
            }
        }
        val precoOk = preco ?: return
        val referenciaOk = referencia ?: return
        val tanqueOk = tanque ?: return
        config = config.copy(
            precoGasolinaReais = precoOk,
            consumoReferenciaKmPorLitro = referenciaOk,
            capacidadeTanqueLitros = tanqueOk
        )
        configStore.salvar(config)
        atualizarTextoConfigAtual()
        atualizarAreaConsumo()
        mostrarToast("Configurações salvas.")
        registrarLog(
            "Configurações salvas: gasolina R$ ${formatarDecimal(precoOk, 2)}/l, " +
                "referência ${formatarDecimal(referenciaOk, 1)} km/l, " +
                "tanque ${if (tanqueOk > 0.0) formatarDecimal(tanqueOk, 1) + " l" else "não informado"}."
        )
    }

    private fun salvarLitrosRestantesManual() {
        val texto = edtLitrosRestantesManual.text.toString().trim()
        val litros = if (texto.isEmpty()) -1.0 else FuelMath.parseDecimal(texto)
        if (litros == null || litros < -1.0) {
            mostrarToast("Informe os litros restantes (ex.: 18,5) ou deixe vazio para limpar.")
            return
        }
        config = config.copy(litrosRestantesManual = litros)
        configStore.salvar(config)
        atualizarAreaConsumo()
        mostrarToast(
            if (litros >= 0.0) {
                "Litros restantes salvos: ${formatarDecimal(litros, 1)} l (valor manual)."
            } else {
                "Valor manual de litros restantes limpo."
            }
        )
    }

    private fun zerarSessao() {
        distanciaSessaoKm = 0.0
        litrosSessao = 0.0
        ultimoInstanteAmostraMs = 0L
        atualizarAreaConsumo()
    }

    /**
     * Integra distância e combustível estimado da sessão/viagem a partir de
     * velocidade e MAF. Sem MAF não há fluxo para integrar: a distância
     * continua contando, mas litros/consumo da sessão ficam indisponíveis,
     * sem inventar número.
     */
    private fun registrarAmostraSessao(velocidadeKmh: Int?, mafGramasPorSegundo: Double?) {
        val agora = System.currentTimeMillis()
        val anterior = ultimoInstanteAmostraMs
        ultimoInstanteAmostraMs = agora
        mafSuportado = mafGramasPorSegundo != null
        ultimoConsumoInstantaneo = if (velocidadeKmh != null && mafGramasPorSegundo != null) {
            ObdParser.consumoEstimadoKmPorLitro(mafGramasPorSegundo, velocidadeKmh)
        } else {
            null
        }
        if (anterior > 0L) {
            val dtSegundos = (agora - anterior) / 1000.0
            // Pausa longa (app em segundo plano etc.) não vira distância falsa.
            if (dtSegundos in 0.0..10.0) {
                if (velocidadeKmh != null) {
                    distanciaSessaoKm += velocidadeKmh * dtSegundos / 3600.0
                }
                if (mafGramasPorSegundo != null && mafGramasPorSegundo > 0.0) {
                    val litrosPorHora = mafGramasPorSegundo / 14.7 / 745.0 * 3600.0
                    litrosSessao += litrosPorHora * dtSegundos / 3600.0
                }
            }
        }
        atualizarAreaConsumo()
    }

    /** Consumo médio da sessão em km/l, ou null sem dados suficientes. */
    private fun consumoMedioSessao(): Double? {
        return if (distanciaSessaoKm > 0.1 && litrosSessao > 0.01) {
            distanciaSessaoKm / litrosSessao
        } else {
            null
        }
    }

    /** Litros restantes estimados e a fonte do número. */
    private fun litrosRestantesEstimados(): Pair<Double, String>? {
        val nivel = ultimoNivelCombustivelPercent
        if (nivel != null && config.capacidadeTanqueLitros > 0.0) {
            return Pair(
                nivel * config.capacidadeTanqueLitros / 100.0,
                "nível do carro ($nivel %) x capacidade do tanque " +
                    "(${formatarDecimal(config.capacidadeTanqueLitros, 1)} l)"
            )
        }
        if (config.litrosRestantesManual >= 0.0) {
            return Pair(config.litrosRestantesManual, "valor informado manualmente por você")
        }
        return null
    }

    /** Consumo médio usado na autonomia/custo por km, com a fonte declarada. */
    private fun consumoMedioParaAutonomia(): Pair<Double, String> {
        val doTanque = FuelMath.consumoMedio(fuelStore.listar())
        if (doTanque != null && !doTanque.estimado) {
            return Pair(doTanque.kmPorLitro, "média do tanque (abastecimentos)")
        }
        val daSessao = consumoMedioSessao()
        if (daSessao != null) {
            return Pair(daSessao, "média desta sessão/viagem")
        }
        if (doTanque != null) {
            return Pair(doTanque.kmPorLitro, "média estimada dos abastecimentos")
        }
        return Pair(
            config.consumoReferenciaKmPorLitro,
            "consumo de referência que você configurou"
        )
    }

    /** Atualiza todos os números da área Consumo/Tanque. */
    private fun atualizarAreaConsumo() {
        if (!::txtConsumoInstantaneo.isInitialized) return

        val instantaneo = ultimoConsumoInstantaneo
        definirTexto(
            txtConsumoInstantaneo,
            when {
                instantaneo != null -> "${formatarDecimal(instantaneo, 1)} km/l"
                mafSuportado == false -> "indisponível (sem MAF)"
                else -> "-- km/l"
            }
        )

        val mediaSessao = consumoMedioSessao()
        definirTexto(
            txtConsumoSessao,
            if (mediaSessao != null) {
                "Consumo médio da sessão/viagem (estimativa): " +
                    "${formatarDecimal(mediaSessao, 1)} km/l"
            } else {
                "Consumo médio da sessão/viagem (estimativa): -- km/l " +
                    "(precisa rodar com MAF disponível)"
            }
        )
        definirTexto(
            txtDistanciaSessao,
            "Distância da sessão: ${formatarDecimal(distanciaSessaoKm, 1)} km"
        )
        definirTexto(
            txtLitrosSessao,
            "Gasolina estimada na sessão: ${formatarDecimal(litrosSessao, 2)} l"
        )
        val custoSessao = litrosSessao * config.precoGasolinaReais
        definirTexto(
            txtCustoSessao,
            "Custo estimado da sessão: R$ ${formatarDecimal(custoSessao, 2)} " +
                "(a R$ ${formatarDecimal(config.precoGasolinaReais, 2)}/litro)"
        )

        val (consumoMedio, fonteConsumo) = consumoMedioParaAutonomia()
        val custoPorKm = if (consumoMedio > 0.0) {
            config.precoGasolinaReais / consumoMedio
        } else {
            null
        }
        definirTexto(
            txtCustoPorKm,
            if (custoPorKm != null) {
                "Custo por km (estimativa): R$ ${formatarDecimal(custoPorKm, 2)}/km " +
                    "($fonteConsumo: ${formatarDecimal(consumoMedio, 1)} km/l)"
            } else {
                "Custo por km (estimativa): -- R$/km"
            }
        )

        val doTanque = FuelMath.consumoMedio(fuelStore.listar())
        definirTexto(
            txtConsumoTanque,
            when {
                doTanque == null ->
                    "Consumo médio do tanque (abastecimentos): ainda sem dados suficientes — " +
                        "precisa de dois abastecimentos enchendo o tanque até o fim"
                doTanque.estimado ->
                    "Consumo médio do tanque (estimativa dos abastecimentos): " +
                        "${formatarDecimal(doTanque.kmPorLitro, 2)} km/l"
                else ->
                    "Consumo médio do tanque (tanque cheio a tanque cheio): " +
                        "${formatarDecimal(doTanque.kmPorLitro, 2)} km/l " +
                        "(${formatarDecimal(doTanque.distanciaKm, 0)} km com " +
                        "${formatarDecimal(doTanque.litrosUsados, 2)} l)"
            }
        )

        val restantes = litrosRestantesEstimados()
        if (restantes == null) {
            definirTexto(
                txtLitrosRestantes,
                "Litros restantes (estimativa): -- l (informe a capacidade do tanque " +
                    "em Configurações, ou os litros restantes manualmente abaixo)"
            )
            definirTexto(txtAutonomia, "-- km")
            definirTexto(txtAutonomiaPainel, "-- km")
        } else {
            val (litros, fonteLitros) = restantes
            definirTexto(
                txtLitrosRestantes,
                "Litros restantes (estimativa): ${formatarDecimal(litros, 1)} l ($fonteLitros)"
            )
            val autonomiaKm = litros * consumoMedio
            definirTexto(
                txtAutonomia,
                "${formatarDecimal(autonomiaKm, 0)} km " +
                    "(${formatarDecimal(litros, 1)} l x ${formatarDecimal(consumoMedio, 1)} km/l, " +
                    "$fonteConsumo). Não confie até a última gota."
            )
            definirTexto(txtAutonomiaPainel, "${formatarDecimal(autonomiaKm, 0)} km")
        }
    }

    /**
     * Temperatura do motor em destaque, com alerta visual simples.
     * Atenção a partir de 105 °C; crítico a partir de 115 °C.
     * O app não diagnostica a causa.
     */
    private fun atualizarTemperaturaMotor(tempMotorC: Int?) {
        runOnUiThread {
            // Barra: escala de -40 °C (vazia) a 120 °C (cheia).
            val fracaoTemp = tempMotorC?.let { (it + 40) / 160f }
            when {
                tempMotorC == null -> {
                    txtTemp.text = "-- °C"
                    txtTemp.setTextColor(Color.parseColor("#FFB300"))
                    txtTemp.setBackgroundColor(Color.TRANSPARENT)
                    if (::barTemp.isInitialized) {
                        barTemp.setNivel(null, Color.parseColor("#29B6F6"))
                    }
                }
                tempMotorC >= 115 -> {
                    txtTemp.text = "$tempMotorC °C — CRÍTICO! Pare com segurança."
                    txtTemp.setTextColor(Color.WHITE)
                    txtTemp.setBackgroundColor(Color.parseColor("#B3261E"))
                    if (::barTemp.isInitialized) {
                        barTemp.setNivel(fracaoTemp, Color.parseColor("#FF5252"))
                    }
                }
                tempMotorC >= 105 -> {
                    txtTemp.text = "$tempMotorC °C — ATENÇÃO"
                    txtTemp.setTextColor(Color.parseColor("#FFB300"))
                    txtTemp.setBackgroundColor(Color.TRANSPARENT)
                    if (::barTemp.isInitialized) {
                        barTemp.setNivel(fracaoTemp, Color.parseColor("#FFB300"))
                    }
                }
                tempMotorC < 70 -> {
                    txtTemp.text = "$tempMotorC °C"
                    txtTemp.setTextColor(Color.parseColor("#29B6F6"))
                    txtTemp.setBackgroundColor(Color.TRANSPARENT)
                    if (::barTemp.isInitialized) {
                        barTemp.setNivel(fracaoTemp, Color.parseColor("#29B6F6"))
                    }
                }
                else -> {
                    txtTemp.text = "$tempMotorC °C"
                    txtTemp.setTextColor(Color.parseColor("#69F0AE"))
                    txtTemp.setBackgroundColor(Color.TRANSPARENT)
                    if (::barTemp.isInitialized) {
                        barTemp.setNivel(fracaoTemp, Color.parseColor("#69F0AE"))
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Permissões e conexão
    // ------------------------------------------------------------------

    /**
     * Android 12+ (API 31+) exige BLUETOOTH_CONNECT/SCAN pedidos em tempo de uso.
     * Android 11 ou anterior usa as permissões clássicas do manifesto e não
     * conhece essas constantes; por isso a checagem é só a partir da API 31.
     */
    private fun permissoesBluetoothFaltando(): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
        val necessarias = listOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
        )
        return necessarias.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != CODIGO_PERMISSAO_BLUETOOTH) return
        val concedidas = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        if (concedidas) {
            iniciarConexao()
        } else {
            definirStatus(
                "Permissão de Bluetooth negada. Sem ela o app não consegue falar com o adaptador. " +
                    "Você pode liberar em Configurações > Aplicativos > Meu Carro OBD2 > Permissões.",
                COR_ERRO
            )
        }
    }

    private fun adaptadorBluetooth(): BluetoothAdapter? {
        val gerenciador = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        @Suppress("DEPRECATION")
        return gerenciador?.adapter ?: BluetoothAdapter.getDefaultAdapter()
    }

    private fun iniciarConexao() {
        if (conectando) {
            mostrarToast("Já estou tentando conectar. Aguarde um instante.")
            return
        }
        if (cliente.conectado) {
            mostrarToast("Já está conectado. Toque em DESCONECTAR para encerrar.")
            return
        }

        val faltando = permissoesBluetoothFaltando()
        if (faltando.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                this,
                faltando.toTypedArray(),
                CODIGO_PERMISSAO_BLUETOOTH
            )
            return
        }

        val adaptador = adaptadorBluetooth()
        if (adaptador == null) {
            definirStatus("Este aparelho não tem Bluetooth.", COR_ERRO)
            return
        }
        if (!adaptador.isEnabled) {
            definirStatus("Bluetooth desligado. Ligue o Bluetooth e toque em CONECTAR de novo.", COR_ERRO)
            try {
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } catch (e: Exception) {
                registrarLog("Não foi possível abrir a tela de ligar o Bluetooth: ${e.message}")
            }
            return
        }

        val pareados: List<BluetoothDevice> = try {
            adaptador.bondedDevices?.toList() ?: emptyList()
        } catch (e: SecurityException) {
            definirStatus(
                "Sem permissão para ver os aparelhos pareados. Libere a permissão de Bluetooth do app e tente de novo.",
                COR_ERRO
            )
            registrarLog("SecurityException ao listar pareados: ${e.message}")
            return
        }

        if (pareados.isEmpty()) {
            mostrarInstrucoesPareamento()
            return
        }

        val candidatos = pareados.filter { dispositivo ->
            val nome = nomeSeguro(dispositivo).uppercase()
            nome.contains("OBD") || nome.contains("ELM") ||
                nome.contains("V-LINK") || nome.contains("VLINK")
        }

        when {
            candidatos.size == 1 -> conectarEm(candidatos[0])
            candidatos.size > 1 -> mostrarSeletorDispositivo(
                titulo = "Escolha o adaptador OBD2",
                dispositivos = candidatos
            )
            else -> mostrarSeletorDispositivo(
                titulo = "Nenhum nome OBD/ELM reconhecido. Escolha o adaptador na lista de pareados:",
                dispositivos = pareados
            )
        }
    }

    private fun mostrarInstrucoesPareamento() {
        definirStatus("Nenhum aparelho pareado. Pareie o adaptador primeiro (PIN 1234 ou 0000).", COR_ERRO)
        AlertDialog.Builder(this)
            .setTitle("Pareie o adaptador primeiro")
            .setMessage(
                "1. Plugue o ELM327 na porta OBD2 do carro e ligue a chave.\n" +
                    "2. Abra Configurações > Bluetooth no celular.\n" +
                    "3. Toque no adaptador (geralmente OBDII ou ELM327) e informe o PIN 1234 ou 0000.\n" +
                    "4. Volte aqui e toque em CONECTAR OBD2."
            )
            .setPositiveButton("Entendi", null)
            .show()
    }

    private fun mostrarSeletorDispositivo(titulo: String, dispositivos: List<BluetoothDevice>) {
        val rotulos = dispositivos.map { dispositivo ->
            val nome = nomeSeguro(dispositivo).ifBlank { "(sem nome)" }
            "$nome\n${enderecoSeguro(dispositivo)}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(titulo)
            .setItems(rotulos) { _, indice -> conectarEm(dispositivos[indice]) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Nome do aparelho sem quebrar quando falta permissão (Android 12+). */
    private fun nomeSeguro(dispositivo: BluetoothDevice): String {
        return try {
            dispositivo.name ?: ""
        } catch (e: SecurityException) {
            ""
        }
    }

    private fun enderecoSeguro(dispositivo: BluetoothDevice): String {
        return try {
            dispositivo.address ?: ""
        } catch (e: SecurityException) {
            ""
        }
    }

    private fun conectarEm(dispositivo: BluetoothDevice) {
        val nome = nomeSeguro(dispositivo).ifBlank { "adaptador OBD2" }
        zerarSessao()
        conectando = true
        btnConectar.isEnabled = false
        definirStatus("Conectando em $nome...", COR_AVISO)
        registrarLog("Conectando em $nome (${enderecoSeguro(dispositivo)}).")

        val minhaGeracao = ++geracao
        thread(name = "obd2-conexao") {
            // Cancela buscas em andamento: elas atrapalham a conexão SPP.
            try {
                adaptadorBluetooth()?.cancelDiscovery()
            } catch (e: SecurityException) {
                registrarLog("Sem permissão para cancelar busca Bluetooth (seguindo assim mesmo).")
            } catch (e: Exception) {
                registrarLog("cancelDiscovery falhou (seguindo assim mesmo): ${e.message}")
            }

            val abriuSocket = cliente.conectar(dispositivo)
            if (!abriuSocket) {
                runOnUiThread {
                    if (minhaGeracao != geracao) return@runOnUiThread
                    conectando = false
                    btnConectar.isEnabled = true
                    definirStatus(
                        "Não consegui conectar no adaptador. Confira: adaptador plugado e com luz acesa, " +
                            "chave do carro ligada, e nenhum outro app de OBD2 aberto (só um por vez).",
                        COR_ERRO
                    )
                }
                return@thread
            }

            val inicializacao = cliente.inicializar()
            runOnUiThread {
                if (minhaGeracao != geracao) return@runOnUiThread
                conectando = false
                btnConectar.isEnabled = true
                if (inicializacao.adaptadorRespondeu) {
                    definirStatus(
                        if (inicializacao.centralRespondeu) {
                            "CONECTADO: $nome"
                        } else {
                            "Adaptador conectado, central sem resposta. Ligue a chave/motor."
                        },
                        if (inicializacao.centralRespondeu) COR_OK else COR_AVISO
                    )
                    varreduraPainel()
                    registrarLog(inicializacao.mensagem)
                } else {
                    definirStatus(inicializacao.mensagem, COR_ERRO)
                }
            }

            if (inicializacao.adaptadorRespondeu && minhaGeracao == geracao) {
                iniciarPainel(minhaGeracao)
            } else if (!inicializacao.adaptadorRespondeu) {
                cliente.fechar()
            }
        }
    }

    private fun desconectar() {
        geracao++
        painelRodando = false
        conectando = false
        cliente.fechar()
        btnConectar.isEnabled = true
        definirStatus("Desconectado", COR_ERRO)
        limparPainel()
    }

    // ------------------------------------------------------------------
    // Painel ao vivo
    // ------------------------------------------------------------------

    private fun iniciarPainel(minhaGeracao: Int) {
        // Sem trava de "já rodando": quem encerra loop antigo é a geração.
        // Assim, reconectar rápido não fica sem painel por causa de um
        // loop anterior ainda encerrando.
        painelRodando = true
        thread(name = "obd2-painel") {
            var falhasDeComunicacaoSeguidas = 0
            while (minhaGeracao == geracao && cliente.conectado) {
                val houveResposta = atualizarPainelUmaVez()
                if (houveResposta) {
                    falhasDeComunicacaoSeguidas = 0
                } else {
                    falhasDeComunicacaoSeguidas++
                    if (falhasDeComunicacaoSeguidas >= 3) {
                        registrarLog("Painel parado: 3 ciclos sem comunicação com o adaptador.")
                        runOnUiThread {
                            if (minhaGeracao == geracao) {
                                definirStatus(
                                    "Conexão perdida com o adaptador. Toque em DESCONECTAR e conecte de novo.",
                                    COR_ERRO
                                )
                            }
                        }
                        break
                    }
                }
                try {
                    Thread.sleep(400)
                } catch (e: InterruptedException) {
                    break
                }
            }
            painelRodando = false
        }
    }

    /** Um ciclo de leitura do painel. Devolve false se nada respondeu. */
    private fun atualizarPainelUmaVez(): Boolean {
        var algumaResposta = false

        val respRpm = cliente.enviar("010C")
        val rpm = if (respRpm.ok) ObdParser.rpm(respRpm.textoBruto) else null
        if (rpm != null) algumaResposta = true
        definirTexto(txtRpm, if (rpm != null) "Rotação: $rpm RPM" else "Rotação: -- RPM")

        val respVel = cliente.enviar("010D")
        val velocidade = if (respVel.ok) ObdParser.velocidadeKmh(respVel.textoBruto) else null
        if (velocidade != null) algumaResposta = true
        definirTexto(
            txtVel,
            if (velocidade != null) "Velocidade: $velocidade km/h" else "Velocidade: -- km/h"
        )
        atualizarMedidores(velocidade, rpm)

        val respTemp = cliente.enviar("0105")
        val tempMotor = if (respTemp.ok) ObdParser.temperaturaMotorC(respTemp.textoBruto) else null
        if (tempMotor != null) algumaResposta = true
        atualizarTemperaturaMotor(tempMotor)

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
        definirTexto(
            txtTensao,
            if (tensao != null) "${formatarDecimal(tensao, 1)} V" else "-- V"
        )

        val respCarga = cliente.enviar("0104")
        val carga = if (respCarga.ok) ObdParser.cargaMotorPercent(respCarga.textoBruto) else null
        if (carga != null) algumaResposta = true
        definirTexto(txtCarga, if (carga != null) "$carga %" else "-- %")
        atualizarBarraPercent(barCarga, carga, "#29B6F6")

        val respAcelerador = cliente.enviar("0111")
        val acelerador = if (respAcelerador.ok) {
            ObdParser.aceleradorPercent(respAcelerador.textoBruto)
        } else {
            null
        }
        if (acelerador != null) algumaResposta = true
        definirTexto(txtAcelerador, if (acelerador != null) "$acelerador %" else "-- %")
        atualizarBarraPercent(barAcelerador, acelerador, "#69F0AE")

        val respTempAr = cliente.enviar("010F")
        val tempAr = if (respTempAr.ok) ObdParser.temperaturaArC(respTempAr.textoBruto) else null
        if (tempAr != null) algumaResposta = true
        definirTexto(txtTempAr, if (tempAr != null) "$tempAr °C" else "-- °C")

        val respComb = cliente.enviar("012F")
        val combustivel = if (respComb.ok) {
            ObdParser.nivelCombustivelPercent(respComb.textoBruto)
        } else {
            null
        }
        if (combustivel != null) algumaResposta = true
        ultimoNivelCombustivelPercent = combustivel
        definirTexto(
            txtComb,
            if (combustivel != null) "$combustivel %" else "-- % (não informado)"
        )
        atualizarBarraPercent(
            barComb,
            combustivel,
            if (combustivel != null && combustivel <= 15) "#FF5252" else "#FFD54F"
        )

        val respMaf = cliente.enviar("0110")
        val maf = if (respMaf.ok) ObdParser.mafGramasPorSegundo(respMaf.textoBruto) else null
        val consumo = if (maf != null && velocidade != null) {
            ObdParser.consumoEstimadoKmPorLitro(maf, velocidade)
        } else {
            null
        }
        definirTexto(
            txtConsumo,
            when {
                consumo != null -> "${formatarDecimal(consumo, 1)} km/l"
                maf == null -> "-- km/l"
                else -> "-- km/l"
            }
        )

        registrarAmostraSessao(velocidade, maf)
        return algumaResposta
    }

    private fun limparPainel() {
        ultimoNivelCombustivelPercent = null
        ultimoConsumoInstantaneo = null
        mafSuportado = null
        ultimoInstanteAmostraMs = 0L
        definirTexto(txtRpm, "Rotação: -- RPM")
        definirTexto(txtVel, "Velocidade: -- km/h")
        atualizarMedidores(null, null)
        atualizarTemperaturaMotor(null)
        definirTexto(txtTensao, "-- V")
        definirTexto(txtCarga, "-- %")
        atualizarBarraPercent(barCarga, null, "#29B6F6")
        definirTexto(txtAcelerador, "-- %")
        atualizarBarraPercent(barAcelerador, null, "#69F0AE")
        definirTexto(txtTempAr, "-- °C")
        definirTexto(txtComb, "-- %")
        atualizarBarraPercent(barComb, null, "#FFD54F")
        definirTexto(txtConsumo, "-- km/l")
        atualizarAreaConsumo()
    }

    // ------------------------------------------------------------------
    // Falhas (DTC)
    // ------------------------------------------------------------------

    private fun lerFalhas(modo: Int) {
        val rotulo = if (modo == 7) "pendentes" else "confirmadas"

        if (!cliente.conectado) {
            mostrarToast("Conecte no adaptador primeiro.")
            return
        }
        if (operacaoFalhasRodando) {
            mostrarToast("Já há uma operação de falhas em andamento. Aguarde.")
            return
        }

        operacaoFalhasRodando = true
        definirTexto(txtFalhas, "Lendo falhas $rotulo... aguarde.")
        thread(name = "obd2-falhas") {
            val comando = if (modo == 7) "07" else "03"
            val resposta = cliente.enviar(comando, PRAZO_FALHAS_MS)
            val texto = when {
                resposta.ok -> {
                    val codigos = ObdParser.codigosDeFalha(resposta.textoBruto, modo)
                    if (codigos.isEmpty()) {
                        "Nenhum código de falha $rotulo encontrado."
                    } else {
                        buildString {
                            append("Falhas $rotulo encontradas (${codigos.size}):\n")
                            for (codigo in codigos) {
                                val descricao = DtcDictionary.descricao(codigo)
                                append("• $codigo — ")
                                append(
                                    descricao
                                        ?: "significado não cadastrado neste app; " +
                                        "consulte o manual do carro ou um mecânico"
                                )
                                append("\n")
                            }
                            append("Código de falha indica onde investigar; não é diagnóstico fechado.")
                        }
                    }
                }
                resposta.erro?.contains("NO DATA") == true ->
                    "Nenhum código de falha $rotulo encontrado (a central respondeu NO DATA)."
                else ->
                    "Não foi possível ler as falhas $rotulo: ${resposta.erro ?: "erro desconhecido"}"
            }
            operacaoFalhasRodando = false
            definirTexto(txtFalhas, texto)
        }
    }

    /** Apagar falhas pede confirmação duas vezes, com o aviso completo. */
    private fun confirmarApagarFalhas() {
        if (!cliente.conectado) {
            mostrarToast("Conecte no adaptador primeiro.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Apagar códigos de falha?")
            .setMessage(
                "Apagar NÃO conserta o defeito: a luz pode voltar se o problema continuar.\n\n" +
                    "Apagar também zera os dados de prontidão (monitores) da central, " +
                    "que só voltam depois de rodar com o carro em condições variadas. " +
                    "Isso pode reprovar inspeções que leem esses dados.\n\n" +
                    "Se puder, anote ou fotografe os códigos antes de apagar."
            )
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Continuar") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Tem certeza mesmo?")
                    .setMessage("Última confirmação: enviar o comando de apagar falhas para a central do carro agora?")
                    .setNegativeButton("Não apagar", null)
                    .setPositiveButton("SIM, APAGAR") { _, _ -> apagarFalhas() }
                    .show()
            }
            .show()
    }

    private fun apagarFalhas() {
        if (operacaoFalhasRodando) {
            mostrarToast("Já há uma operação de falhas em andamento. Aguarde.")
            return
        }
        operacaoFalhasRodando = true
        definirTexto(txtFalhas, "Apagando falhas... aguarde.")
        thread(name = "obd2-apagar-falhas") {
            val resposta = cliente.enviar("04", PRAZO_FALHAS_MS)
            val textoBrutoMaiusculo = resposta.textoBruto.uppercase()
            val sucesso = resposta.ok &&
                (textoBrutoMaiusculo.contains("44") || textoBrutoMaiusculo.contains("OK"))
            operacaoFalhasRodando = false
            definirTexto(
                txtFalhas,
                if (sucesso) {
                    "Comando de apagar enviado e confirmado pela central. " +
                        "Toque em LER FALHAS CONFIRMADAS para conferir. " +
                        "Se o defeito continuar, o código volta."
                } else {
                    "Não foi possível confirmar o apagamento: " +
                        (resposta.erro ?: "resposta inesperada da central") +
                        ". Leia as falhas para conferir o estado atual."
                }
            )
        }
    }

    // ------------------------------------------------------------------
    // Abastecimento
    // ------------------------------------------------------------------

    private fun salvarAbastecimento() {
        val litros = FuelMath.parseDecimal(edtLitros.text.toString())
        val preco = FuelMath.parseDecimal(edtPreco.text.toString()) ?: 0.0
        val km = FuelMath.parseDecimal(edtKm.text.toString())

        when {
            litros == null || litros <= 0.0 -> {
                mostrarToast("Informe os litros abastecidos (ex.: 40,5).")
                return
            }
            preco < 0.0 -> {
                mostrarToast("O preço por litro não pode ser negativo.")
                return
            }
            km == null || km <= 0.0 -> {
                mostrarToast("Informe o KM do hodômetro (ex.: 152340).")
                return
            }
        }

        val litrosOk = litros ?: return
        val kmOk = km ?: return
        val registro = FuelEntry(
            dataHoraMillis = System.currentTimeMillis(),
            litros = litrosOk,
            precoPorLitro = preco,
            kmHodometro = kmOk,
            tanqueCheio = chkTanqueCheio.isChecked
        )
        fuelStore.adicionar(registro)
        edtLitros.text.clear()
        edtPreco.text.clear()
        chkTanqueCheio.isChecked = false
        atualizarHistoricoAbastecimento()
        mostrarToast(
            "Abastecimento salvo. Total: R$ ${formatarDecimal(registro.totalReais, 2)}"
        )
        registrarLog(
            "Abastecimento salvo: ${formatarDecimal(litrosOk, 2)} l, " +
                "R$ ${formatarDecimal(preco, 2)}/l, km ${formatarDecimal(kmOk, 0)}" +
                if (registro.tanqueCheio) ", tanque cheio." else "."
        )
    }

    private fun atualizarHistoricoAbastecimento() {
        atualizarAreaConsumo()
        val registros = fuelStore.listar()
        if (registros.isEmpty()) {
            txtHistorico.text = "Nenhum abastecimento salvo ainda."
            txtConsumoMedio.text =
                "Consumo médio: ainda sem dados. Salve abastecimentos com o KM do hodômetro; " +
                    "a conta certa precisa de dois abastecimentos enchendo o tanque até o fim."
            return
        }

        txtHistorico.text = registros.asReversed().take(30).joinToString("\n") { registro ->
            val data = formatoData.format(Date(registro.dataHoraMillis))
            val cheio = if (registro.tanqueCheio) " • tanque cheio" else ""
            "$data — ${formatarDecimal(registro.litros, 2)} l • " +
                "R$ ${formatarDecimal(registro.precoPorLitro, 2)}/l • " +
                "total R$ ${formatarDecimal(registro.totalReais, 2)} • " +
                "km ${formatarDecimal(registro.kmHodometro, 0)}$cheio"
        }

        val consumo = FuelMath.consumoMedio(registros)
        txtConsumoMedio.text = if (consumo != null) {
            val rotulo = if (consumo.estimado) {
                "Consumo médio (estimativa, sem dois tanques cheios)"
            } else {
                "Consumo médio entre tanques cheios"
            }
            "$rotulo: ${formatarDecimal(consumo.kmPorLitro, 2)} km/l " +
                "(${formatarDecimal(consumo.distanciaKm, 0)} km com " +
                "${formatarDecimal(consumo.litrosUsados, 2)} l)"
        } else {
            val tanquesCheios = registros.count { it.tanqueCheio }
            "Consumo médio: ainda não dá para calcular. " +
                "Registros salvos: ${registros.size}; com tanque cheio: $tanquesCheios. " +
                "A conta certa precisa de dois abastecimentos enchendo o tanque até o fim, " +
                "com o KM aumentando entre eles."
        }
    }

    private fun confirmarExcluirUltimo() {
        if (fuelStore.listar().isEmpty()) {
            mostrarToast("Não há registro para excluir.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Excluir último registro?")
            .setMessage("O abastecimento mais recente será apagado do histórico.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Excluir") { _, _ ->
                if (fuelStore.excluirUltimo()) {
                    atualizarHistoricoAbastecimento()
                    mostrarToast("Último registro excluído.")
                }
            }
            .show()
    }

    private fun confirmarLimparHistorico() {
        if (fuelStore.listar().isEmpty()) {
            mostrarToast("O histórico já está vazio.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Apagar todo o histórico?")
            .setMessage("Todos os abastecimentos salvos serão apagados. Não tem como desfazer.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("APAGAR TUDO") { _, _ ->
                fuelStore.limpar()
                atualizarHistoricoAbastecimento()
                mostrarToast("Histórico apagado.")
            }
            .show()
    }

    // ------------------------------------------------------------------
    // Utilidades de tela
    // ------------------------------------------------------------------

    private fun definirStatus(texto: String, corHex: String) {
        runOnUiThread {
            txtStatus.text = texto
            txtStatus.setTextColor(Color.parseColor(corHex))
            if (::dotStatus.isInitialized) {
                dotStatus.setBackgroundResource(
                    when (corHex) {
                        COR_OK -> R.drawable.bg_dot_ok
                        COR_AVISO -> R.drawable.bg_dot_aviso
                        else -> R.drawable.bg_dot_erro
                    }
                )
                atualizarPulsoStatus(corHex == COR_OK || corHex == COR_AVISO)
            }
        }
    }

    /** Ponto de status pulsante quando conectado ou conectando. */
    private fun atualizarPulsoStatus(pulsar: Boolean) {
        if (!pulsar) {
            animadorPulso?.cancel()
            animadorPulso = null
            dotStatus.alpha = 1f
            dotStatus.scaleX = 1f
            dotStatus.scaleY = 1f
            return
        }
        if (animadorPulso?.isRunning == true) return
        animadorPulso = ObjectAnimator.ofFloat(dotStatus, View.ALPHA, 1f, 0.35f).apply {
            duration = 700L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun definirTexto(view: TextView, texto: String) {
        runOnUiThread { view.text = texto }
    }

    private fun mostrarToast(texto: String) {
        Toast.makeText(this, texto, Toast.LENGTH_LONG).show()
    }

    /** Log visível com limite de tamanho, para não crescer sem fim. */
    private fun registrarLog(mensagem: String) {
        runOnUiThread {
            if (!::txtLog.isInitialized) return@runOnUiThread
            val novo = txtLog.text.toString() + "\n" + mensagem
            txtLog.text = if (novo.length > LIMITE_LOG_CARACTERES) {
                val cortado = novo.takeLast(LIMITE_LOG_CARACTERES * 2 / 3)
                cortado.substringAfter('\n', cortado)
            } else {
                novo
            }
        }
    }

    private fun formatarDecimal(valor: Double, casas: Int): String {
        return String.format(Locale("pt", "BR"), "%.${casas}f", valor)
    }

    companion object {
        private const val CODIGO_PERMISSAO_BLUETOOTH = 1001
        private const val PRAZO_FALHAS_MS = 8_000L
        private const val LIMITE_LOG_CARACTERES = 14_000
        private const val COR_OK = "#69F0AE"
        private const val COR_AVISO = "#FFD54F"
        private const val COR_ERRO = "#FF8A80"
    }
}
