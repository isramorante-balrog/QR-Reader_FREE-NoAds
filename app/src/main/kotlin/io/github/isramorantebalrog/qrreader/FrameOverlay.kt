package io.github.isramorantebalrog.qrreader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/** Oscurece los bordes y dibuja las esquinas del marco. Es solo una guía: se lee toda la vista. */
class FrameOverlay @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val dim = Paint().apply { color = 0x66000000 }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.accent)
        style = Paint.Style.STROKE
        strokeWidth = 5 * density
        strokeCap = Paint.Cap.ROUND
    }
    private val shade = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val corners = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val side = min(min(w, h) * 0.7f, 420 * density)
        val left = (w - side) / 2
        val top = (h - side) / 2
        val right = left + side
        val bottom = top + side
        val r = 24 * density
        val arm = r + side * 0.1f

        shade.rewind()
        shade.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        shade.addRoundRect(left, top, right, bottom, r, r, Path.Direction.CW)

        corners.rewind()
        for ((x, dx) in listOf(left to 1f, right to -1f)) {
            for ((y, dy) in listOf(top to 1f, bottom to -1f)) {
                corners.moveTo(x, y + dy * arm)
                corners.lineTo(x, y + dy * r)
                corners.quadTo(x, y, x + dx * r, y)
                corners.lineTo(x + dx * arm, y)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(shade, dim)
        canvas.drawPath(corners, line)
    }
}
