package com.meucarro.obd2

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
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
 * - A conexão com o ELM327 Bluetooth clássico, o loop de leitura e as
 *   estatísticas da viagem vivem no [ObdService] (segundo plano, v1.4):
 *   minimizar/fechar esta tela NÃO desconecta nem zera a contagem.
 * - Esta tela é só uma janela para o estado do serviço, mais falhas,
 *   abastecimento, relatório e configurações.
 */
class MainActivity : AppCompatActivity(), ObdService.Ouvinte {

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
    private lateinit var secRelatorio: View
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
    private lateinit var txtMotivoConsumo: TextView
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

    // Relatório final de desempenho (v1.3)
    private lateinit var txtRelatorioStatus: TextView
    private lateinit var txtRelatorioPeriodo: TextView
    private lateinit var txtRelKm: TextView
    private lateinit var txtRelKmPorLitro: TextView
    private lateinit var txtRelGasto: TextView
    private lateinit var txtRelComparacao: TextView
    private lateinit var txtRelLitros: TextView
    private lateinit var txtRelCustoPorKm: TextView
    private lateinit var txtRelVelMedia: TextView
    private lateinit var txtRelVelMaxima: TextView
    private lateinit var txtRelRotacaoMaxima: TextView
    private lateinit var txtRelTempMaxima: TextView
    private lateinit var txtRelBateria: TextView
    private lateinit var txtRelCombustivel: TextView
    private lateinit var txtRelEstimativa: TextView
    private lateinit var txtHistoricoRelatorios: TextView
    private lateinit var listaRelatorios: LinearLayout
    private lateinit var btnCompartilharRelatorio: Button
    private lateinit var btnCopiarRelatorio: Button
    private lateinit var btnExcluirRelatorio: Button
    private lateinit var tripReportStore: TripReportStore
    private var relatorioExibido: TripReport? = null
    private var exibindoViagemAtual: Boolean = false

    private lateinit var fuelStore: FuelStore
    private lateinit var configStore: ConfigStore
    private var config: AppConfig = AppConfig()

    /** Último estado publicado pelo serviço em segundo plano. */
    @Volatile
    private var estadoAtual: EstadoObd = EstadoObd()

    /** Adaptador aguardando a resposta da permissão de notificação. */
    private var dispositivoAguardandoNotificacao: BluetoothDevice? = null

    /** Último relatório final já mostrado nesta tela (evita repetir). */
    private var ultimoRelatorioMostradoId: Long = 0L

    @Volatile
    private var operacaoFalhasRodando: Boolean = false

    private val formatoData = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        fuelStore = FuelStore(this)
        tripReportStore = TripReportStore(this)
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
        secRelatorio = findViewById(R.id.secRelatorio)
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
        txtMotivoConsumo = findViewById(R.id.txtMotivoConsumo)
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
        txtRelatorioStatus = findViewById(R.id.txtRelatorioStatus)
        txtRelatorioPeriodo = findViewById(R.id.txtRelatorioPeriodo)
        txtRelKm = findViewById(R.id.txtRelKm)
        txtRelKmPorLitro = findViewById(R.id.txtRelKmPorLitro)
        txtRelGasto = findViewById(R.id.txtRelGasto)
        txtRelComparacao = findViewById(R.id.txtRelComparacao)
        txtRelLitros = findViewById(R.id.txtRelLitros)
        txtRelCustoPorKm = findViewById(R.id.txtRelCustoPorKm)
        txtRelVelMedia = findViewById(R.id.txtRelVelMedia)
        txtRelVelMaxima = findViewById(R.id.txtRelVelMaxima)
        txtRelRotacaoMaxima = findViewById(R.id.txtRelRotacaoMaxima)
        txtRelTempMaxima = findViewById(R.id.txtRelTempMaxima)
        txtRelBateria = findViewById(R.id.txtRelBateria)
        txtRelCombustivel = findViewById(R.id.txtRelCombustivel)
        txtRelEstimativa = findViewById(R.id.txtRelEstimativa)
        txtHistoricoRelatorios = findViewById(R.id.txtHistoricoRelatorios)
        listaRelatorios = findViewById(R.id.listaRelatorios)
        btnCompartilharRelatorio = findViewById(R.id.btnCompartilharRelatorio)
        btnCopiarRelatorio = findViewById(R.id.btnCopiarRelatorio)
        btnExcluirRelatorio = findViewById(R.id.btnExcluirRelatorio)
        configurarMedidores()

        btnConectar.setOnClickListener { iniciarConexao() }
        findViewById<Button>(R.id.btnDesconectar).setOnClickListener { desconectar() }
        findViewById<Button>(R.id.menuPainel).setOnClickListener { mostrarSecao(secPainel) }
        findViewById<Button>(R.id.menuConsumo).setOnClickListener { mostrarSecao(secConsumo) }
        findViewById<Button>(R.id.menuFalhas).setOnClickListener { mostrarSecao(secFalhas) }
        findViewById<Button>(R.id.menuAbastecimentos).setOnClickListener {
            mostrarSecao(secAbastecimento)
        }
        findViewById<Button>(R.id.menuRelatorio).setOnClickListener { mostrarSecao(secRelatorio) }
        findViewById<Button>(R.id.menuConfig).setOnClickListener { mostrarSecao(secConfig) }
        findViewById<Button>(R.id.btnRelatorioFinalPainel).setOnClickListener {
            finalizarViagemComConfirmacao()
        }
        findViewById<Button>(R.id.btnRelatorioFinalConsumo).setOnClickListener {
            finalizarViagemComConfirmacao()
        }
        findViewById<Button>(R.id.btnFinalizarViagem).setOnClickListener {
            finalizarViagemComConfirmacao()
        }
        btnCompartilharRelatorio.setOnClickListener { compartilharRelatorio() }
        btnCopiarRelatorio.setOnClickListener { copiarRelatorio() }
        btnExcluirRelatorio.setOnClickListener { confirmarExcluirRelatorio() }
        findViewById<Button>(R.id.btnZerarSessao).setOnClickListener {
            ObdService.zerarSessao()
            mostrarToast("Sessão/viagem zerada.")
        }
        findViewById<Button>(R.id.btnAbrirConfiguracoesApp).setOnClickListener {
            abrirConfiguracoesDoApp()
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
        // Liga a tela ao serviço: se já estava conectado em segundo
        // plano, mostra na hora os valores e a viagem em andamento.
        ObdService.registrarOuvinte(this)
        aplicarEstado(ObdService.estadoAtual(), primeiraAplicacao = true)
        prepararSecaoRelatorio()
        // Painel "acorda" ao abrir, como cluster ao ligar a chave.
        gaugeVelocidade.post { varreduraPainel() }
        retomarSessaoSeNecessario()
        if (!ObdService.estaRodando()) {
            registrarLog(
                "App pronto. Pareie o adaptador em Configurações > Bluetooth " +
                    "(PIN 1234 ou 0000) e toque em CONECTAR OBD2. Conectado, " +
                    "pode minimizar ou apagar a tela: a leitura continua em " +
                    "segundo plano sem desconectar."
            )
        }
    }

    /**
     * Se havia viagem ativa e o Android matou o processo, retoma a
     * conexão no mesmo adaptador com a contagem restaurada. Desconexão
     * manual limpa a sessão gravada, então aqui nada é retomado à toa.
     */
    private fun retomarSessaoSeNecessario() {
        if (ObdService.estaRodando()) return
        val salva = ObdService.sessaoPersistida(this) ?: return
        registrarLog(
            "Viagem em andamento encontrada: retomando a conexão em " +
                "${salva.nome} sem zerar a contagem."
        )
        definirStatus("Retomando conexão em ${salva.nome}...", COR_AVISO)
        ObdService.iniciar(this, salva.endereco, salva.nome, restaurarSessao = true)
    }

    /** Abre as configurações do app (notificação/bateria) no Android. */
    private fun abrirConfiguracoesDoApp() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (e: Exception) {
            mostrarToast(
                "Abra Configurações > Aplicativos > Meu Carro OBD2 para " +
                    "permitir notificações e liberar a bateria."
            )
            registrarLog("Abrir configurações do app falhou: ${e.message}")
        }
    }

    /** Estado novo vindo do serviço (pode vir de outra thread). */
    override fun aoMudarEstado(estado: EstadoObd) {
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            aplicarEstado(estado, primeiraAplicacao = false)
        }
    }

    override fun onDestroy() {
        // Fechar a tela NÃO desconecta: conexão e viagem continuam no
        // serviço em segundo plano. Aqui só soltamos a tela do serviço.
        animadorPulso?.cancel()
        animadorPulso = null
        ObdService.removerOuvinte(this)
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Menu em grade, configurações e área de consumo/tanque
    // ------------------------------------------------------------------

    private fun mostrarSecao(secao: View) {
        for (atual in listOf(
            secPainel, secConsumo, secFalhas, secAbastecimento, secRelatorio, secConfig
        )) {
            atual.visibility = if (atual === secao) View.VISIBLE else View.GONE
        }
        atualizarMenuAtivo(secao)
        if (secao === secConsumo) atualizarAreaConsumo()
        if (secao === secRelatorio) prepararSecaoRelatorio()
    }

    /** Destaca no menu em grade a seção aberta. */
    private fun atualizarMenuAtivo(secao: View) {
        val botoes = listOf(
            secPainel to R.id.menuPainel,
            secConsumo to R.id.menuConsumo,
            secFalhas to R.id.menuFalhas,
            secAbastecimento to R.id.menuAbastecimentos,
            secRelatorio to R.id.menuRelatorio,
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
        ObdService.atualizarAposConfiguracao()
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

    /** Consumo médio da sessão em km/l, ou null sem dados suficientes. */
    private fun consumoMedioSessao(): Double? {
        return estadoAtual.consumoMedioSessaoKmPorLitro()
    }

    /** Litros restantes estimados e a fonte do número. */
    private fun litrosRestantesEstimados(): Pair<Double, String>? {
        val nivel = estadoAtual.nivelCombustivelPercent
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

    /**
     * Atualiza todos os números da área Consumo/Tanque, dizendo POR QUE
     * algo está "--" em linguagem simples: desconectado, carro sem MAF,
     * carro parado (mostra l/h da marcha lenta), sem nível de
     * combustível ou sem capacidade do tanque configurada.
     */
    private fun atualizarAreaConsumo() {
        if (!::txtConsumoInstantaneo.isInitialized) return
        val estado = estadoAtual
        val conectado = estado.conectado
        val velocidade = estado.velocidadeKmh
        val maf = estado.mafGramasPorSegundo
        val litrosPorHora = estado.litrosPorHoraEstimados
        val instantaneo = estado.consumoInstantaneoKmPorLitro
        val parado = conectado && velocidade != null && velocidade <= 5

        definirTexto(
            txtConsumoInstantaneo,
            when {
                instantaneo != null -> "${formatarDecimal(instantaneo, 1)} km/l"
                parado && litrosPorHora != null ->
                    "-- km/l parado • ${formatarDecimal(litrosPorHora, 2)} l/h"
                estado.mafSuportado == false && conectado -> "indisponível (sem MAF)"
                else -> "-- km/l"
            }
        )

        val mediaSessao = consumoMedioSessao()
        definirTexto(
            txtConsumoSessao,
            when {
                mediaSessao != null ->
                    "Consumo médio da sessão/viagem (estimativa): " +
                        "${formatarDecimal(mediaSessao, 1)} km/l"
                !conectado ->
                    "Consumo médio da sessão/viagem (estimativa): -- km/l " +
                        "(desconectado: conecte no adaptador e rode)"
                estado.mafSuportado == false ->
                    "Consumo médio da sessão/viagem: indisponível " +
                        "(seu carro não informou o fluxo de ar/MAF)"
                else ->
                    "Consumo médio da sessão/viagem (estimativa): -- km/l " +
                        "(precisa rodar um pouco para a conta fechar)"
            }
        )
        definirTexto(
            txtDistanciaSessao,
            "Distância da sessão: ${formatarDecimal(estado.distanciaSessaoKm, 1)} km" +
                if (conectado) " (contando em segundo plano)" else ""
        )
        definirTexto(
            txtLitrosSessao,
            if (estado.mafSuportado == false && conectado) {
                "Gasolina estimada na sessão: indisponível (carro sem MAF)"
            } else {
                "Gasolina estimada na sessão: ${formatarDecimal(estado.litrosSessao, 2)} l"
            }
        )
        val custoSessao = estado.litrosSessao * config.precoGasolinaReais
        definirTexto(
            txtCustoSessao,
            if (estado.mafSuportado == false && conectado) {
                "Custo estimado da sessão: indisponível (carro sem MAF)"
            } else {
                "Custo estimado da sessão: R$ ${formatarDecimal(custoSessao, 2)} " +
                    "(a R$ ${formatarDecimal(config.precoGasolinaReais, 2)}/litro)"
            }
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
        val nivel = estado.nivelCombustivelPercent
        if (restantes == null) {
            definirTexto(
                txtLitrosRestantes,
                when {
                    nivel != null && config.capacidadeTanqueLitros <= 0.0 ->
                        "Litros restantes (estimativa): -- l (o carro informou " +
                            "nível de $nivel %, mas falta a capacidade do tanque: " +
                            "informe em Configurações)"
                    conectado && nivel == null ->
                        "Litros restantes (estimativa): -- l (o carro não " +
                            "informou o nível de combustível; informe os litros " +
                            "restantes manualmente abaixo)"
                    else ->
                        "Litros restantes (estimativa): -- l (conecte no " +
                            "adaptador ou informe os litros restantes " +
                            "manualmente abaixo)"
                }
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

        // Motivo do "--" em linguagem simples, direto no card de destaque.
        val motivoConsumo = when {
            !conectado && estado.status != StatusObd.RECONECTANDO &&
                estado.status != StatusObd.CONECTANDO ->
                "Desconectado: conecte no adaptador para medir consumo e " +
                    "autonomia. Conectado, pode minimizar o app ou apagar a " +
                    "tela que a leitura continua em segundo plano."
            estado.status == StatusObd.RECONECTANDO ->
                "Conexão caiu e o app está reconectando sozinho, sem zerar " +
                    "a viagem. Os números voltam quando reconectar."
            estado.status == StatusObd.CONECTANDO ->
                "Conectando no adaptador..."
            estado.mafSuportado == false ->
                "Seu carro não informou o fluxo de ar (MAF): km/l " +
                    "indisponível neste carro, sem inventar número. Km " +
                    "percorridos continuam contando; a autonomia usa a " +
                    "referência configurada e os litros restantes."
            parado && litrosPorHora != null ->
                "Carro parado: km/l instantâneo não existe parado. Na " +
                    "marcha lenta o consumo estimado é " +
                    "${formatarDecimal(litrosPorHora, 2)} l/h; o km/l " +
                    "aparece ao rodar."
            parado ->
                "Carro parado: km/l instantâneo não existe parado; ele " +
                    "aparece ao rodar."
            instantaneo == null ->
                "Aguardando leitura do carro para calcular o km/l..."
            restantes == null && nivel != null &&
                config.capacidadeTanqueLitros <= 0.0 ->
                "Autonomia indisponível:  informe a capacidade do tanque em " +
                    "Configurações para usar o nível de $nivel % do carro, " +
                    "ou informe os litros restantes manualmente abaixo."
            restantes == null ->
                "Autonomia indisponível:  o carro não informou o nível de " +
                    "combustível; informe os litros restantes manualmente " +
                    "abaixo que a autonomia usa esse valor."
            else ->
                "Lendo em segundo plano: pode minimizar o app ou apagar " +
                    "a tela que km, km/l e gasto continuam contando."
        }
        definirTexto(txtMotivoConsumo, motivoConsumo)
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
        val concedidas = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        when (requestCode) {
            CODIGO_PERMISSAO_BLUETOOTH -> {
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
            CODIGO_PERMISSAO_NOTIFICACAO -> {
                // Negar a notificação NÃO trava a conexão: conecta mesmo
                // assim, só avisa que o Android pode matar o serviço.
                val dispositivo = dispositivoAguardandoNotificacao
                dispositivoAguardandoNotificacao = null
                if (!concedidas) {
                    mostrarToast(
                        "Sem permissão de notificação, o Android pode matar " +
                            "o app em segundo plano e desconectar. Você pode " +
                            "liberar depois em Configurações do app."
                    )
                    registrarLog(
                        "Permissão de notificação negada: conectando mesmo " +
                            "assim; segundo plano pode ser encerrado pelo Android."
                    )
                }
                if (dispositivo != null) conectarEm(dispositivo)
            }
        }
    }

    /**
     * Android 13+ (API 33+) pede POST_NOTIFICATIONS em tempo de uso para a
     * notificação permanente do segundo plano. Devolve true se já pode
     * conectar direto; se pediu a permissão, a conexão continua no
     * resultado, concedida ou não.
     */
    private fun permissaoNotificacaoOkOuPedir(dispositivo: BluetoothDevice): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val concedida = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (concedida) return true
        dispositivoAguardandoNotificacao = dispositivo
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            CODIGO_PERMISSAO_NOTIFICACAO
        )
        return false
    }

    private fun adaptadorBluetooth(): BluetoothAdapter? {
        val gerenciador = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        @Suppress("DEPRECATION")
        return gerenciador?.adapter ?: BluetoothAdapter.getDefaultAdapter()
    }

    private fun iniciarConexao() {
        if (estadoAtual.ocupado) {
            mostrarToast("Já estou tentando conectar. Aguarde um instante.")
            return
        }
        if (estadoAtual.conectado) {
            mostrarToast(
                "Já está conectado em segundo plano. Toque em DESCONECTAR para encerrar."
            )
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

    /**
     * Manda o serviço em segundo plano conectar. A tela não segura a
     * conexão: minimizar/fechar não desconecta nem zera a viagem.
     */
    private fun conectarEm(dispositivo: BluetoothDevice) {
        if (!permissaoNotificacaoOkOuPedir(dispositivo)) return
        val nome = nomeSeguro(dispositivo).ifBlank { "adaptador OBD2" }
        val endereco = enderecoSeguro(dispositivo)
        if (endereco.isBlank()) {
            definirStatus(
                "Não consegui identificar o endereço do adaptador pareado. " +
                    "Pareie de novo em Configurações > Bluetooth e tente outra vez.",
                COR_ERRO
            )
            return
        }
        definirStatus("Conectando em $nome...", COR_AVISO)
        registrarLog("Conectando em $nome ($endereco) pelo serviço em segundo plano.")
        ObdService.iniciar(this, endereco, nome, restaurarSessao = false)
    }

    /**
     * Desconexão manual: encerra no serviço (nunca reconecta), gera o
     * relatório final se houver viagem válida e some a notificação.
     */
    private fun desconectar() {
        if (!ObdService.estaRodando() && !estadoAtual.conectado && !estadoAtual.ocupado) {
            mostrarToast("Já está desconectado.")
            return
        }
        registrarLog("Desconexão manual pedida na tela.")
        ObdService.desconectarManual()
    }

    // ------------------------------------------------------------------
    // Estado vindo do serviço em segundo plano
    // ------------------------------------------------------------------

    /**
     * Desenha o estado atual do serviço na tela. Chamado ao abrir o app
     * (mostra a viagem em andamento) e a cada leitura nova do serviço.
     */
    private fun aplicarEstado(estado: EstadoObd, primeiraAplicacao: Boolean) {
        val statusAnterior = estadoAtual.status
        estadoAtual = estado
        if (!::txtStatus.isInitialized) return

        val corStatus = when (estado.status) {
            StatusObd.CONECTADO -> COR_OK
            StatusObd.CONECTANDO, StatusObd.RECONECTANDO,
            StatusObd.CENTRAL_SEM_RESPOSTA -> COR_AVISO
            StatusObd.DESCONECTADO, StatusObd.ERRO -> COR_ERRO
        }
        definirStatus(estado.mensagem, corStatus)
        btnConectar.isEnabled = !estado.conectado && !estado.ocupado

        // Varredura dos ponteiros ao conectar, como painel ao ligar a chave.
        if (!primeiraAplicacao && estado.conectado &&
            statusAnterior != StatusObd.CONECTADO &&
            statusAnterior != StatusObd.CENTRAL_SEM_RESPOSTA
        ) {
            varreduraPainel()
        }

        val rpm = estado.rpm
        definirTexto(txtRpm, if (rpm != null) "Rotação: $rpm RPM" else "Rotação: -- RPM")
        val velocidade = estado.velocidadeKmh
        definirTexto(
            txtVel,
            if (velocidade != null) "Velocidade: $velocidade km/h" else "Velocidade: -- km/h"
        )
        atualizarMedidores(velocidade, rpm)
        atualizarTemperaturaMotor(estado.temperaturaMotorC)

        val tensao = estado.tensaoV
        definirTexto(
            txtTensao,
            if (tensao != null) "${formatarDecimal(tensao, 1)} V" else "-- V"
        )
        val carga = estado.cargaMotorPercent
        definirTexto(txtCarga, if (carga != null) "$carga %" else "-- %")
        atualizarBarraPercent(barCarga, carga, "#29B6F6")
        val acelerador = estado.aceleradorPercent
        definirTexto(txtAcelerador, if (acelerador != null) "$acelerador %" else "-- %")
        atualizarBarraPercent(barAcelerador, acelerador, "#69F0AE")
        val tempAr = estado.temperaturaArC
        definirTexto(txtTempAr, if (tempAr != null) "$tempAr °C" else "-- °C")

        val combustivel = estado.nivelCombustivelPercent
        definirTexto(
            txtComb,
            when {
                combustivel != null -> "$combustivel %"
                estado.conectado -> "-- % (não informado)"
                else -> "-- %"
            }
        )
        atualizarBarraPercent(
            barComb,
            combustivel,
            if (combustivel != null && combustivel <= 15) "#FF5252" else "#FFD54F"
        )

        val consumo = estado.consumoInstantaneoKmPorLitro
        val litrosPorHora = estado.litrosPorHoraEstimados
        definirTexto(
            txtConsumo,
            when {
                consumo != null -> "${formatarDecimal(consumo, 1)} km/l"
                estado.conectado && velocidade != null && velocidade <= 5 &&
                    litrosPorHora != null ->
                    "-- km/l parado • ${formatarDecimal(litrosPorHora, 2)} l/h"
                else -> "-- km/l"
            }
        )

        if (estado.logTexto.isNotBlank()) {
            definirTexto(txtLog, estado.logTexto)
        }
        atualizarAreaConsumo()

        // Relatório final recém-gerado (finalizar, desconectar na tela ou
        // na notificação, ou queda sem volta): mostra uma vez.
        val relatorioNovo = estado.ultimoRelatorioGerado
        if (relatorioNovo != null && relatorioNovo.id != ultimoRelatorioMostradoId) {
            ultimoRelatorioMostradoId = relatorioNovo.id
            exibirRelatorio(relatorioNovo, viagemAtual = false)
            mostrarSecao(secRelatorio)
            mostrarToast("Relatório final da viagem gerado e salvo.")
        } else if (exibindoViagemAtual && secRelatorio.visibility == View.VISIBLE) {
            // Viagem em andamento aberta na tela: números parciais vivos.
            val parcial = estado.relatorioParcial
            if (parcial != null && estado.sessaoValidaParaRelatorio()) {
                exibirRelatorio(parcial, viagemAtual = true)
            }
        }
    }

    // ------------------------------------------------------------------
    // Relatório final de desempenho da viagem/sessão (v1.3)
    // ------------------------------------------------------------------

    /** Há viagem para relatar? (contagem vive no serviço) */
    private fun sessaoValidaParaRelatorio(): Boolean {
        return estadoAtual.sessaoValidaParaRelatorio()
    }

    /** Botão RELATÓRIO FINAL: confirma, salva e começa uma contagem nova. */
    private fun finalizarViagemComConfirmacao() {
        if (!sessaoValidaParaRelatorio()) {
            mostrarSecao(secRelatorio)
            mostrarToast(
                "Ainda não há viagem registrada. Conecte no carro e rode primeiro; " +
                    "o relatório mostra km percorridos, km/l e gasto da viagem."
            )
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Finalizar viagem?")
            .setMessage(
                "O relatório final desta viagem será gerado e salvo no aparelho, " +
                    "com km percorridos, km/l e gasto estimado.\n\n" +
                    "A contagem atual é encerrada. Se continuar conectado, " +
                    "uma nova contagem de viagem começa do zero."
            )
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("FINALIZAR E SALVAR") { _, _ -> finalizarViagemAgora() }
            .show()
    }

    private fun finalizarViagemAgora() {
        val relatorio = ObdService.finalizarViagem()
        if (relatorio == null) {
            mostrarToast(
                "Ainda não há viagem registrada. Conecte no carro e rode primeiro."
            )
            prepararSecaoRelatorio()
            return
        }
        // O relatório salvo também chega pelo estado do serviço, que
        // abre a seção e avisa; aqui só registramos no log da tela.
        registrarLog(
            "Relatório final salvo: ${formatarDecimal(relatorio.distanciaKm, 1)} km percorridos."
        )
    }

    /**
     * Prepara a seção do relatório: viagem atual em andamento (parcial),
     * senão o último relatório salvo, senão a mensagem honesta de vazio.
     */
    private fun prepararSecaoRelatorio() {
        if (!::txtRelatorioStatus.isInitialized) return
        val parcial = estadoAtual.relatorioParcial
        if (parcial != null && sessaoValidaParaRelatorio()) {
            exibirRelatorio(parcial, viagemAtual = true)
            return
        }
        val ultimoSalvo = tripReportStore.listar().firstOrNull()
        if (ultimoSalvo != null) {
            exibirRelatorio(ultimoSalvo, viagemAtual = false)
        } else {
            exibirSemRelatorio()
        }
    }

    private fun exibirSemRelatorio() {
        relatorioExibido = null
        exibindoViagemAtual = false
        definirTexto(
            txtRelatorioStatus,
            "Ainda não há viagem registrada. Conecte no carro, rode e toque em " +
                "RELATÓRIO FINAL, ou desconecte ao fim da viagem: o relatório é " +
                "gerado e salvo aqui, com km percorridos, km/l e gasto."
        )
        definirTexto(txtRelatorioPeriodo, "Início: -- • Fim: -- • Duração: --")
        definirTexto(txtRelKm, "-- km")
        definirTexto(txtRelKmPorLitro, "-- km/l")
        definirTexto(txtRelGasto, "R$ --")
        definirTexto(txtRelComparacao, "Comparação com a sua referência: --")
        definirTexto(txtRelLitros, "-- l")
        definirTexto(txtRelCustoPorKm, "R$ --/km")
        definirTexto(txtRelVelMedia, "-- km/h")
        definirTexto(txtRelVelMaxima, "-- km/h")
        definirTexto(txtRelRotacaoMaxima, "-- RPM")
        definirTexto(txtRelTempMaxima, "-- °C")
        definirTexto(txtRelBateria, "-- V")
        definirTexto(txtRelCombustivel, "-- % → -- %")
        definirTexto(
            txtRelEstimativa,
            "Litros, km/l e gasto são estimativas a partir da massa de ar (MAF), " +
                "calculadas para gasolina. Valor que o carro não informou aparece " +
                "como indisponível, sem inventar."
        )
        btnCompartilharRelatorio.isEnabled = false
        btnCopiarRelatorio.isEnabled = false
        btnExcluirRelatorio.visibility = View.GONE
        atualizarHistoricoRelatorios()
    }

    private fun exibirRelatorio(relatorio: TripReport, viagemAtual: Boolean) {
        relatorioExibido = relatorio
        exibindoViagemAtual = viagemAtual
        definirTexto(
            txtRelatorioStatus,
            if (viagemAtual) {
                "VIAGEM ATUAL (ainda não finalizada): números parciais desde a " +
                    "conexão. Toque em FINALIZAR VIAGEM para salvar o relatório " +
                    "final, ou desconecte ao fim da viagem."
            } else {
                "RELATÓRIO FINAL salvo no aparelho em " +
                    formatoData.format(Date(relatorio.fimMillis)) + "."
            }
        )
        definirTexto(
            txtRelatorioPeriodo,
            "Início: ${formatoData.format(Date(relatorio.inicioMillis))} • " +
                "Fim: ${formatoData.format(Date(relatorio.fimMillis))} • " +
                "Duração: ${formatarDuracao(relatorio.duracaoSegundos)}"
        )
        definirTexto(txtRelKm, "${formatarDecimal(relatorio.distanciaKm, 1)} km")
        definirTexto(txtRelKmPorLitro, textoDecimalOuIndisponivel(relatorio.kmPorLitro, 1, "km/l"))
        val gasto = relatorio.gastoReais
        definirTexto(
            txtRelGasto,
            if (gasto != null) "R$ ${formatarDecimal(gasto, 2)}" else "R$ --"
        )
        definirTexto(txtRelComparacao, textoComparacaoReferencia(relatorio))
        definirTexto(txtRelLitros, textoDecimalOuIndisponivel(relatorio.litrosEstimados, 2, "l"))
        val custoPorKm = relatorio.custoPorKmReais
        definirTexto(
            txtRelCustoPorKm,
            if (custoPorKm != null) "R$ ${formatarDecimal(custoPorKm, 2)}/km" else "R$ --/km"
        )
        definirTexto(
            txtRelVelMedia,
            textoDecimalOuIndisponivel(relatorio.velocidadeMediaKmh, 1, "km/h")
        )
        definirTexto(
            txtRelVelMaxima,
            textoInteiroOuIndisponivel(relatorio.velocidadeMaximaKmh, "km/h")
        )
        definirTexto(
            txtRelRotacaoMaxima,
            textoInteiroOuIndisponivel(relatorio.rotacaoMaximaRpm, "RPM")
        )
        definirTexto(
            txtRelTempMaxima,
            textoInteiroOuIndisponivel(relatorio.temperaturaMaximaC, "°C")
        )
        val tensaoMinima = relatorio.tensaoMinimaV
        val tensaoMaxima = relatorio.tensaoMaximaV
        definirTexto(
            txtRelBateria,
            if (tensaoMinima != null && tensaoMaxima != null) {
                "${formatarDecimal(tensaoMinima, 1)} – ${formatarDecimal(tensaoMaxima, 1)} V"
            } else {
                "-- V"
            }
        )
        definirTexto(
            txtRelCombustivel,
            "${textoPercentOuIndisponivel(relatorio.combustivelInicialPercent)} → " +
                textoPercentOuIndisponivel(relatorio.combustivelFinalPercent)
        )
        definirTexto(
            txtRelEstimativa,
            if (relatorio.litrosEstimados == null) {
                "O carro não informou a massa de ar (MAF) nesta viagem: litros, " +
                    "km/l e gasto ficam indisponíveis, sem inventar número. " +
                    "Preço do litro configurado: R$ " +
                    "${formatarDecimal(relatorio.precoLitroReais, 2)}. " +
                    "A velocidade média conta todo o tempo desde a conexão, " +
                    "incluindo paradas."
            } else {
                "Litros, km/l e gasto são estimativas a partir da massa de ar " +
                    "(MAF), calculadas para gasolina, com o litro a R$ " +
                    "${formatarDecimal(relatorio.precoLitroReais, 2)} " +
                    "(preço usado na conta, editável em Configurações). " +
                    "A velocidade média conta todo o tempo desde a conexão, " +
                    "incluindo paradas."
            }
        )
        btnCompartilharRelatorio.isEnabled = true
        btnCopiarRelatorio.isEnabled = true
        btnExcluirRelatorio.visibility = if (viagemAtual) View.GONE else View.VISIBLE
        atualizarHistoricoRelatorios()
    }

    /** Comparação simples com a referência configurada (ex.: 14 km/l). */
    private fun textoComparacaoReferencia(relatorio: TripReport): String {
        val referencia = relatorio.referenciaKmPorLitro
        val kmPorLitro = relatorio.kmPorLitro
        if (kmPorLitro == null || referencia <= 0.0) {
            return "Comparação com a sua referência de " +
                "${formatarDecimal(referencia, 1)} km/l: indisponível sem km/l " +
                "medido nesta viagem."
        }
        val posicao = when {
            kmPorLitro > referencia + 0.05 -> "acima da sua referência"
            kmPorLitro < referencia - 0.05 -> "abaixo da sua referência"
            else -> "igual à sua referência"
        }
        val base = "Desempenho $posicao de ${formatarDecimal(referencia, 1)} km/l " +
            "(esta viagem: ${formatarDecimal(kmPorLitro, 1)} km/l)."
        val gasto = relatorio.gastoReais
        val gastoReferencia = relatorio.gastoNaReferenciaReais
        if (gasto == null || gastoReferencia == null) return base
        val diferenca = gasto - gastoReferencia
        val detalhe = when {
            diferenca > 0.005 ->
                "Na referência, o gasto seria R$ ${formatarDecimal(gastoReferencia, 2)} " +
                    "(R$ ${formatarDecimal(diferenca, 2)} a menos que o estimado)."
            diferenca < -0.005 ->
                "Na referência, o gasto seria R$ ${formatarDecimal(gastoReferencia, 2)} " +
                    "(você economizou cerca de R$ ${formatarDecimal(-diferenca, 2)})."
            else ->
                "Na referência, o gasto seria o mesmo: R$ " +
                    "${formatarDecimal(gastoReferencia, 2)}."
        }
        return "$base $detalhe Comparação apenas, com o mesmo preço de litro."
    }

    /** Lista os relatórios salvos; tocar num deles abre o relatório. */
    private fun atualizarHistoricoRelatorios() {
        if (!::listaRelatorios.isInitialized) return
        runOnUiThread {
            val relatorios = tripReportStore.listar()
            definirTexto(
                txtHistoricoRelatorios,
                if (relatorios.isEmpty()) {
                    "Nenhum relatório salvo ainda. Ao finalizar uma viagem ou " +
                        "desconectar depois de rodar, o relatório aparece aqui."
                } else {
                    "Toque num relatório para abrir. São guardados os últimos " +
                        "${TripReportStore.LIMITE_RELATORIOS} neste aparelho. " +
                        "Total salvo: ${relatorios.size}."
                }
            )
            listaRelatorios.removeAllViews()
            val densidade = resources.displayMetrics.density
            for (relatorio in relatorios) {
                val selecionado = !exibindoViagemAtual &&
                    relatorioExibido?.id == relatorio.id
                val botao = Button(this)
                val parametros = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                parametros.topMargin = (8 * densidade).toInt()
                botao.layoutParams = parametros
                botao.minHeight = (64 * densidade).toInt()
                botao.setBackgroundResource(
                    if (selecionado) R.drawable.bg_menu_ativo else R.drawable.bg_card
                )
                botao.setTextColor(Color.WHITE)
                botao.textSize = 15f
                botao.isAllCaps = false
                botao.gravity = Gravity.CENTER_VERTICAL
                botao.setPadding(
                    (14 * densidade).toInt(), (10 * densidade).toInt(),
                    (14 * densidade).toInt(), (10 * densidade).toInt()
                )
                val kmPorLitro = relatorio.kmPorLitro
                val gasto = relatorio.gastoReais
                botao.text = buildString {
                    if (selecionado) append("▶ ")
                    append(formatoData.format(Date(relatorio.fimMillis)))
                    append(" • ${formatarDecimal(relatorio.distanciaKm, 1)} km")
                    append(
                        if (kmPorLitro != null) {
                            " • ${formatarDecimal(kmPorLitro, 1)} km/l"
                        } else {
                            " • -- km/l"
                        }
                    )
                    append(
                        if (gasto != null) {
                            " • R$ ${formatarDecimal(gasto, 2)}"
                        } else {
                            " • R$ --"
                        }
                    )
                }
                botao.setOnClickListener { exibirRelatorio(relatorio, viagemAtual = false) }
                listaRelatorios.addView(botao)
            }
        }
    }

    private fun confirmarExcluirRelatorio() {
        val relatorio = relatorioExibido
        if (relatorio == null || exibindoViagemAtual) {
            mostrarToast("Abra um relatório salvo do histórico para excluir.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Excluir este relatório?")
            .setMessage(
                "Relatório de ${formatoData.format(Date(relatorio.fimMillis))}, " +
                    "${formatarDecimal(relatorio.distanciaKm, 1)} km percorridos. " +
                    "Ele será apagado do aparelho e não tem como desfazer."
            )
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Excluir") { _, _ ->
                if (tripReportStore.excluir(relatorio.id)) {
                    mostrarToast("Relatório excluído.")
                    prepararSecaoRelatorio()
                } else {
                    mostrarToast("Esse relatório já não estava salvo.")
                    atualizarHistoricoRelatorios()
                }
            }
            .show()
    }

    private fun compartilharRelatorio() {
        val relatorio = relatorioExibido
        if (relatorio == null) {
            mostrarToast("Ainda não há relatório para compartilhar.")
            return
        }
        val intencao = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Relatório final — Meu Carro OBD2")
            putExtra(Intent.EXTRA_TEXT, textoRelatorioParaCompartilhar(relatorio))
        }
        try {
            startActivity(Intent.createChooser(intencao, "Compartilhar relatório"))
        } catch (e: Exception) {
            mostrarToast("Não foi possível abrir o compartilhamento neste aparelho.")
            registrarLog("Falha ao compartilhar relatório: ${e.message}")
        }
    }

    private fun copiarRelatorio() {
        val relatorio = relatorioExibido
        if (relatorio == null) {
            mostrarToast("Ainda não há relatório para copiar.")
            return
        }
        val areaTransferencia =
            getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (areaTransferencia == null) {
            mostrarToast("Área de transferência indisponível neste aparelho.")
            return
        }
        areaTransferencia.setPrimaryClip(
            ClipData.newPlainText(
                "Relatório Meu Carro OBD2",
                textoRelatorioParaCompartilhar(relatorio)
            )
        )
        mostrarToast("Relatório copiado. É só colar onde quiser.")
    }

    /** Resumo em português, bem formatado, para WhatsApp/copiar. */
    private fun textoRelatorioParaCompartilhar(relatorio: TripReport): String {
        val gasto = relatorio.gastoReais
        val custoPorKm = relatorio.custoPorKmReais
        return buildString {
            appendLine("🚗 RELATÓRIO FINAL — Meu Carro OBD2")
            if (exibindoViagemAtual) {
                appendLine("(viagem ainda em andamento — números parciais)")
            }
            appendLine("Início: ${formatoData.format(Date(relatorio.inicioMillis))}")
            appendLine("Fim: ${formatoData.format(Date(relatorio.fimMillis))}")
            appendLine("Duração: ${formatarDuracao(relatorio.duracaoSegundos)}")
            appendLine("Km percorridos: ${formatarDecimal(relatorio.distanciaKm, 1)} km")
            appendLine(
                "Desempenho: " +
                    textoDecimalOuIndisponivel(relatorio.kmPorLitro, 1, "km/l")
            )
            appendLine(
                "Litros estimados: " +
                    textoDecimalOuIndisponivel(relatorio.litrosEstimados, 2, "l")
            )
            appendLine(
                "Gasto estimado: " +
                    if (gasto != null) "R$ ${formatarDecimal(gasto, 2)}" else "indisponível"
            )
            appendLine(
                "Custo por km: " +
                    if (custoPorKm != null) {
                        "R$ ${formatarDecimal(custoPorKm, 2)}/km"
                    } else {
                        "indisponível"
                    }
            )
            appendLine(
                "Velocidade média: " +
                    textoDecimalOuIndisponivel(relatorio.velocidadeMediaKmh, 1, "km/h")
            )
            appendLine(
                "Velocidade máxima: " +
                    textoInteiroOuIndisponivel(relatorio.velocidadeMaximaKmh, "km/h")
            )
            appendLine(
                "Rotação máxima: " +
                    textoInteiroOuIndisponivel(relatorio.rotacaoMaximaRpm, "RPM")
            )
            appendLine(
                "Temperatura máxima do motor: " +
                    textoInteiroOuIndisponivel(relatorio.temperaturaMaximaC, "°C")
            )
            appendLine(textoComparacaoReferencia(relatorio))
            append(
                "Estimativa a partir da massa de ar (MAF), calculada para gasolina, " +
                    "com o litro a R$ ${formatarDecimal(relatorio.precoLitroReais, 2)}. " +
                    "Valor que o carro não informou aparece como indisponível."
            )
        }
    }

    private fun formatarDuracao(duracaoSegundos: Long): String {
        val horas = duracaoSegundos / 3600L
        val minutos = (duracaoSegundos % 3600L) / 60L
        val segundos = duracaoSegundos % 60L
        return when {
            horas > 0L -> "${horas}h ${minutos}min"
            minutos > 0L -> "${minutos}min ${segundos}s"
            else -> "${segundos}s"
        }
    }

    private fun textoDecimalOuIndisponivel(
        valor: Double?,
        casas: Int,
        unidade: String
    ): String {
        return if (valor != null) {
            "${formatarDecimal(valor, casas)} $unidade"
        } else {
            "-- $unidade (indisponível)"
        }
    }

    private fun textoInteiroOuIndisponivel(valor: Int?, unidade: String): String {
        return if (valor != null) "$valor $unidade" else "-- $unidade (indisponível)"
    }

    private fun textoPercentOuIndisponivel(valor: Int?): String {
        return if (valor != null) "$valor %" else "-- %"
    }

    // ------------------------------------------------------------------
    // Falhas (DTC)
    // ------------------------------------------------------------------

    private fun lerFalhas(modo: Int) {
        val rotulo = if (modo == 7) "pendentes" else "confirmadas"

        if (!ObdService.conectado()) {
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
            val resposta = ObdService.enviarComando(comando, PRAZO_FALHAS_MS)
                ?: Elm327Client.Resposta(comando, "", "sem conexão com o adaptador")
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
        if (!ObdService.conectado()) {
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
            val resposta = ObdService.enviarComando("04", PRAZO_FALHAS_MS)
                ?: Elm327Client.Resposta("04", "", "sem conexão com o adaptador")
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

    /**
     * Log visível com limite de tamanho. Com o serviço rodando, o log
     * mora nele (sobrevive a fechar a tela) e volta pelo estado; sem
     * serviço, fica só nesta tela.
     */
    private fun registrarLog(mensagem: String) {
        if (ObdService.estaRodando()) {
            ObdService.adicionarLog(mensagem)
            return
        }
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
        private const val CODIGO_PERMISSAO_NOTIFICACAO = 1002
        private const val PRAZO_FALHAS_MS = 8_000L
        private const val LIMITE_LOG_CARACTERES = 14_000
        private const val COR_OK = "#69F0AE"
        private const val COR_AVISO = "#FFD54F"
        private const val COR_ERRO = "#FF8A80"
    }
}
