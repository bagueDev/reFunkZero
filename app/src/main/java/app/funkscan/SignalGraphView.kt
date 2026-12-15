package app.funkscan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.TypedValue
import android.view.View

/** Linienverlauf der Signalstärke (dBm) über die letzten Messungen. */
class SignalGraphView(ctx: Context) : View(ctx) {
    var values: List<Int?> = emptyList()
        set(v) { field = v; invalidate() }

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    private val grid = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = dpf(2.5f); color = Color.rgb(0x1E, 0x88, 0xE5)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = sp(10f) }

    override fun onDraw(c: Canvas) {
        val left = dpf(38f)
        val right = width - dpf(8f)
        val top = dpf(8f)
        val bottom = height - dpf(8f)
        val lo = -120f
        val hi = -50f
        fun y(d: Float) = bottom - ((d - lo) / (hi - lo)).coerceIn(0f, 1f) * (bottom - top)

        for (d in intArrayOf(-60, -80, -100, -120)) {
            c.drawLine(left, y(d.toFloat()), right, y(d.toFloat()), grid)
            c.drawText("$d", dpf(4f), y(d.toFloat()) + dpf(4f), text)
        }
        val n = values.size
        if (n < 2) {
            c.drawText("Warte auf Messwerte …", left + dpf(8f), (top + bottom) / 2, text)
            return
        }
        val path = Path()
        var started = false
        values.forEachIndexed { i, v ->
            if (v == null) { started = false; return@forEachIndexed }
            val x = left + (right - left) * i / (n - 1).toFloat()
            if (!started) { path.moveTo(x, y(v.toFloat())); started = true } else path.lineTo(x, y(v.toFloat()))
        }
        c.drawPath(path, line)
    }
}
