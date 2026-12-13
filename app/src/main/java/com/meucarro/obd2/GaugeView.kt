package com.meucarro.obd2

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Medidor circular estilo painel de carro digital, desenhado em Canvas.
 *
 * - Arco de 270° com gradiente azul neon -> verde -> amarelo -> vermelho.
 * - Marcações (ticks) com números, ponteiro e arco preenchido.
 * - Número digital grande no centro, com unidade e título.
 * - Transição suave até o novo valor e varredura inicial (como painel
 *   de carro ao ligar a chave), sem bloquear a interface.
 *
 * Valor indisponível é representado por null: o ponteiro volta ao zero
 * e o centro mostra "--", nunca um número inventado.
 */
class GaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** Título exibido abaixo do número central (ex.: "VELOCIDADE"). */
    var titulo: String = ""
        set(valor) {
            field = valor
            invalidate()
        }

    /** Unidade exibida junto ao número central (ex.: "km/h"). */
    var unidade: String = ""
        set(valor) {
            field = valor
            invalidate()
        }

    /** Valor máximo da escala (ex.: 200 km/h ou 8 para RPM x1000). */
    var valorMaximo: Float = 100f
        set(valor) {
            field = if (valor > 0f) valor else 100f
            invalidate()
        }

    /** Distância entre marcações numeradas (ex.: 20 km/h ou 1 x1000 RPM). */
    var passoTick: Float = 10f
        set(valor) {
            field = if (valor > 0f) valor else 10f
            invalidate()
        }

    /** Início da faixa vermelha, ou null se o medidor não tiver. */
    var faixaVermelhaInicio: Float? = null
        set(valor) {
            field = valor
            invalidate()
        }

    /** Casas decimais do número central (0 para km/h, 1 para RPM x1000). */
    var casasDecimais: Int = 0

    /**
     * Quando true, sem valor o centro mostra zero (medidor aguardando
     * conexão, como painel desligado) em vez de "--".
     */
    var mostrarZeroQuandoSemValor: Boolean = false

    /** Valor alvo mais recente (null = indisponível). */
    private var valorAlvo: Float? = null

    /** Valor atualmente desenhado (durante a animação difere do alvo). */
    private var valorExibido: Float = 0f

    private var animador: ValueAnimator? = null
    private var varreduraRodando: Boolean = false

    private val tintaArco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tintaTrilha = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#16283A")
    }
    private val tintaFaixaVermelha = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#5A1414")
    }
    private val tintaTick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tintaNumeroTick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#90A4AE")
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val tintaPonteiro = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val tintaCentro = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#0B2A3F")
    }
    private val tintaValor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val tintaUnidade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#29B6F6")
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val tintaTitulo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#78909C")
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val retanguloArco = RectF()

    /**
     * Define o novo valor com transição suave. Deve ser chamado da
     * thread da interface (o MainActivity já garante isso).
     */
    fun setValor(novoValor: Float?) {
        valorAlvo = novoValor?.coerceIn(0f, valorMaximo)
        if (varreduraRodando) return
        animarAte(valorAlvo ?: 0f, DURACAO_TRANSICAO_MS)
    }

    /** Volta ao estado indisponível ("--") com transição suave. */
    fun limpar() {
        setValor(null)
    }

    /**
     * Varredura inicial: ponteiro vai até o fim da escala e volta ao
     * valor atual, como o painel do carro ao ligar a chave. Curta e
     * sem bloquear o uso; valores que chegarem durante a varredura
     * são assumidos ao final dela.
     */
    fun varreduraInicial() {
        animador?.cancel()
        varreduraRodando = true
        val subida = ValueAnimator.ofFloat(valorExibido, valorMaximo).apply {
            duration = DURACAO_VARREDURA_SUBIDA_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animacao ->
                valorExibido = animacao.animatedValue as Float
                invalidate()
            }
        }
        subida.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                varreduraRodando = false
                animarAte(valorAlvo ?: 0f, DURACAO_VARREDURA_DESCIDA_MS)
            }

            override fun onAnimationCancel(animation: android.animation.Animator) {
                varreduraRodando = false
            }
        })
        animador = subida
        subida.start()
    }

    private fun animarAte(destino: Float, duracaoMs: Long) {
        animador?.cancel()
        if (valorExibido == destino) {
            invalidate()
            return
        }
        val novoAnimador = ValueAnimator.ofFloat(valorExibido, destino).apply {
            duration = duracaoMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { animacao ->
                valorExibido = animacao.animatedValue as Float
                invalidate()
            }
        }
        animador = novoAnimador
        novoAnimador.start()
    }

    override fun onDetachedFromWindow() {
        animador?.cancel()
        animador = null
        varreduraRodando = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val largura = width.toFloat()
        val altura = height.toFloat()
        if (largura <= 0f || altura <= 0f) return

        val centroX = largura / 2f
        val centroY = altura / 2f
        val raio = min(largura, altura) / 2f - largura * 0.04f
        if (raio <= 0f) return

        val espessuraArco = max(6f, raio * 0.11f)
        retanguloArco.set(
            centroX - raio,
            centroY - raio,
            centroX + raio,
            centroY + raio
        )

        // Trilha de fundo do arco.
        tintaTrilha.strokeWidth = espessuraArco
        canvas.drawArc(retanguloArco, ANGULO_INICIO, ANGULO_VARREDURA, false, tintaTrilha)

        // Faixa vermelha (ex.: rotação alta) marcada na trilha.
        val inicioVermelho = faixaVermelhaInicio
        if (inicioVermelho != null && inicioVermelho < valorMaximo) {
            val fracaoInicio = (inicioVermelho / valorMaximo).coerceIn(0f, 1f)
            tintaFaixaVermelha.strokeWidth = espessuraArco
            canvas.drawArc(
                retanguloArco,
                ANGULO_INICIO + ANGULO_VARREDURA * fracaoInicio,
                ANGULO_VARREDURA * (1f - fracaoInicio),
                false,
                tintaFaixaVermelha
            )
        }

        // Arco preenchido com gradiente por segmentos.
        val fracao = (valorExibido / valorMaximo).coerceIn(0f, 1f)
        if (fracao > 0f) {
            tintaArco.strokeWidth = espessuraArco
            val segmentos = max(1, (fracao * SEGMENTOS_GRADIENTE).toInt())
            val passoFracao = fracao / segmentos
            for (i in 0 until segmentos) {
                val fracaoSegmento = (i + 0.5f) * passoFracao
                tintaArco.color = corDoGradiente(fracaoSegmento)
                canvas.drawArc(
                    retanguloArco,
                    ANGULO_INICIO + ANGULO_VARREDURA * i * passoFracao,
                    ANGULO_VARREDURA * passoFracao + 0.6f,
                    false,
                    tintaArco
                )
            }
        }

        desenharTicks(canvas, centroX, centroY, raio, espessuraArco)

        // Ponteiro.
        val anguloPonteiro = Math.toRadians(
            (ANGULO_INICIO + ANGULO_VARREDURA * fracao).toDouble()
        )
        val raioInternoPonteiro = raio * 0.30f
        val raioExternoPonteiro = raio - espessuraArco * 0.9f
        tintaPonteiro.strokeWidth = max(3f, raio * 0.035f)
        tintaPonteiro.color = corDoGradiente(fracao)
        canvas.drawLine(
            centroX + (raioInternoPonteiro * cos(anguloPonteiro)).toFloat(),
            centroY + (raioInternoPonteiro * sin(anguloPonteiro)).toFloat(),
            centroX + (raioExternoPonteiro * cos(anguloPonteiro)).toFloat(),
            centroY + (raioExternoPonteiro * sin(anguloPonteiro)).toFloat(),
            tintaPonteiro
        )

        // Miolo central.
        canvas.drawCircle(centroX, centroY, raio * 0.16f, tintaCentro)
        tintaTick.color = Color.parseColor("#29B6F6")
        tintaTick.strokeWidth = max(2f, raio * 0.02f)
        canvas.drawCircle(centroX, centroY, raio * 0.16f, tintaTick.apply {
            style = Paint.Style.STROKE
        })

        // Número digital grande, unidade e título.
        val alvo = valorAlvo
        val textoValor = if (alvo == null && !varreduraRodando && !mostrarZeroQuandoSemValor) {
            "--"
        } else {
            String.format(Locale("pt", "BR"), "%.${casasDecimais}f", valorExibido)
        }
        tintaValor.textSize = raio * 0.42f
        tintaValor.color = if (alvo == null && !varreduraRodando) {
            Color.parseColor("#546E7A")
        } else {
            Color.WHITE
        }
        canvas.drawText(textoValor, centroX, centroY + raio * 0.52f, tintaValor)

        tintaUnidade.textSize = raio * 0.17f
        canvas.drawText(unidade, centroX, centroY + raio * 0.72f, tintaUnidade)

        if (titulo.isNotEmpty()) {
            tintaTitulo.textSize = raio * 0.15f
            canvas.drawText(titulo, centroX, centroY - raio * 0.34f, tintaTitulo)
        }
    }

    private fun desenharTicks(
        canvas: Canvas,
        centroX: Float,
        centroY: Float,
        raio: Float,
        espessuraArco: Float
    ) {
        val totalPassos = (valorMaximo / passoTick).toInt()
        if (totalPassos <= 0) return
        tintaNumeroTick.textSize = max(10f, raio * 0.16f)
        for (i in 0..totalPassos) {
            val valorTick = i * passoTick
            val fracaoTick = valorTick / valorMaximo
            val angulo = Math.toRadians(
                (ANGULO_INICIO + ANGULO_VARREDURA * fracaoTick).toDouble()
            )
            val raioExterno = raio - espessuraArco * 0.75f
            val raioInterno = raioExterno - raio * 0.09f
            val naFaixaVermelha = faixaVermelhaInicio?.let { valorTick >= it } ?: false
            tintaTick.style = Paint.Style.STROKE
            tintaTick.color = if (naFaixaVermelha) {
                Color.parseColor("#FF5252")
            } else {
                Color.parseColor("#607D8B")
            }
            tintaTick.strokeWidth = max(2f, raio * 0.022f)
            canvas.drawLine(
                centroX + (raioInterno * cos(angulo)).toFloat(),
                centroY + (raioInterno * sin(angulo)).toFloat(),
                centroX + (raioExterno * cos(angulo)).toFloat(),
                centroY + (raioExterno * sin(angulo)).toFloat(),
                tintaTick
            )

            // Número do tick, um pouco para dentro.
            val raioNumero = raioInterno - raio * 0.17f
            val textoTick = if (valorTick % 1f == 0f) {
                valorTick.toInt().toString()
            } else {
                String.format(Locale("pt", "BR"), "%.1f", valorTick)
            }
            tintaNumeroTick.color = if (naFaixaVermelha) {
                Color.parseColor("#FF8A80")
            } else {
                Color.parseColor("#90A4AE")
            }
            canvas.drawText(
                textoTick,
                centroX + (raioNumero * cos(angulo)).toFloat(),
                centroY + (raioNumero * sin(angulo)).toFloat() + tintaNumeroTick.textSize * 0.35f,
                tintaNumeroTick
            )
        }
    }

    /** Gradiente azul neon -> verde -> amarelo -> vermelho por fração 0..1. */
    private fun corDoGradiente(fracao: Float): Int {
        val f = fracao.coerceIn(0f, 1f)
        return when {
            f < 0.45f -> misturarCores(COR_AZUL, COR_VERDE, f / 0.45f)
            f < 0.75f -> misturarCores(COR_VERDE, COR_AMARELO, (f - 0.45f) / 0.30f)
            else -> misturarCores(COR_AMARELO, COR_VERMELHO, (f - 0.75f) / 0.25f)
        }
    }

    private fun misturarCores(corA: Int, corB: Int, fracao: Float): Int {
        val f = fracao.coerceIn(0f, 1f)
        val r = (Color.red(corA) + (Color.red(corB) - Color.red(corA)) * f).toInt()
        val g = (Color.green(corA) + (Color.green(corB) - Color.green(corA)) * f).toInt()
        val b = (Color.blue(corA) + (Color.blue(corB) - Color.blue(corA)) * f).toInt()
        return Color.rgb(r, g, b)
    }

    companion object {
        private const val ANGULO_INICIO = 135f
        private const val ANGULO_VARREDURA = 270f
        private const val SEGMENTOS_GRADIENTE = 60
        private const val DURACAO_TRANSICAO_MS = 350L
        private const val DURACAO_VARREDURA_SUBIDA_MS = 650L
        private const val DURACAO_VARREDURA_DESCIDA_MS = 550L
        private val COR_AZUL = Color.parseColor("#29B6F6")
        private val COR_VERDE = Color.parseColor("#69F0AE")
        private val COR_AMARELO = Color.parseColor("#FFD54F")
        private val COR_VERMELHO = Color.parseColor("#FF5252")
    }
}
