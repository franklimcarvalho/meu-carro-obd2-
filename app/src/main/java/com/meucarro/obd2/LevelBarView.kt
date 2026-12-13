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
import kotlin.math.max

/**
 * Barra de nível horizontal arredondada, com transição suave.
 *
 * Usada nos indicadores secundários do painel (temperatura, combustível,
 * carga do motor e acelerador). Nível indisponível é null: a barra fica
 * vazia, sem inventar valor.
 */
class LevelBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var fracaoExibida: Float = 0f
    private var corPreenchimento: Int = Color.parseColor("#29B6F6")
    private var animador: ValueAnimator? = null

    private val tintaTrilha = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#16283A")
    }
    private val tintaPreenchimento = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val retangulo = RectF()

    /**
     * Define o nível (fração 0..1, ou null se indisponível) e a cor.
     * Deve ser chamado da thread da interface.
     */
    fun setNivel(fracao: Float?, cor: Int) {
        corPreenchimento = cor
        val destino = (fracao ?: 0f).coerceIn(0f, 1f)
        animador?.cancel()
        if (fracaoExibida == destino) {
            invalidate()
            return
        }
        val novoAnimador = ValueAnimator.ofFloat(fracaoExibida, destino).apply {
            duration = DURACAO_TRANSICAO_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animacao ->
                fracaoExibida = animacao.animatedValue as Float
                invalidate()
            }
        }
        animador = novoAnimador
        novoAnimador.start()
    }

    override fun onDetachedFromWindow() {
        animador?.cancel()
        animador = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val largura = width.toFloat()
        val altura = height.toFloat()
        if (largura <= 0f || altura <= 0f) return
        val raio = altura / 2f

        retangulo.set(0f, 0f, largura, altura)
        canvas.drawRoundRect(retangulo, raio, raio, tintaTrilha)

        val larguraPreenchida = largura * fracaoExibida.coerceIn(0f, 1f)
        if (larguraPreenchida > 0f) {
            tintaPreenchimento.color = corPreenchimento
            // Largura mínima para a ponta arredondada não deformar.
            val larguraDesenho = max(larguraPreenchida, altura)
            retangulo.set(0f, 0f, larguraDesenho, altura)
            canvas.save()
            canvas.clipRect(0f, 0f, larguraPreenchida, altura)
            canvas.drawRoundRect(retangulo, raio, raio, tintaPreenchimento)
            canvas.restore()
        }
    }

    companion object {
        private const val DURACAO_TRANSICAO_MS = 350L
    }
}
