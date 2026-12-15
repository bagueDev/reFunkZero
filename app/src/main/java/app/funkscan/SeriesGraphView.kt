package app.funkscan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.TypedValue
import android.view.View
import kotlin.math.ceil

/** Liniengrafik für mehrere Messreihen mit Legende (null-Werte unterbrechen die Linie). */
class SeriesGraphView(ctx: Context) : View(ctx) {
    class Series(val label: String, val color: Int, val values: List<Float?>)

    var series: List<Series> = emptyList()
        set(v) { field = v; invalidate() }
    var yMin = -100f
    var yMax = -30f
    var autoRange = false
    var emptyText = "Warte auf Messwerte …"

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    private val grid = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = sp(10f) }
    private val legend = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(12f) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dpf(2.2f) }

    override fun onDraw(c: Canvas) {
        val shown = series.take(6)
        val lineH = sp(12f) * 1.35f
        val left = dpf(44f)
        val right = width - dpf(8f)
        val top = dpf(8f) + lineH * shown.size
        val bottom = height - dpf(8f)

        shown.forEachIndexed { i, s ->
            legend.color = s.color
            val y = dpf(8f) + lineH * (i + 1) - sp(3f)
            c.drawRect(dpf(8f), y - sp(9f), dpf(8f) + sp(9f), y, legend)
            legend.color = Color.DKGRAY
            c.drawText(s.label, dpf(8f) + sp(14f), y, legend)
        }

        var lo = yMin
        var hi = yMax
        if (autoRange) {
            val vals = series.flatMap { it.values.filterNotNull() }
            if (vals.isNotEmpty()) {
                var mn = vals.min()
                var mx = vals.max()
                if (mx - mn < 2f) { val mid = (mx + mn) / 2f; mn = mid - 1f; mx = mid + 1f }
                val pad = (mx - mn) * 0.1f
                lo = mn - pad
                hi = mx + pad
            }
        }
        val step = SensorMath.niceStep((hi - lo) / 4f)
        fun y(v: Float) = bottom - ((v - lo) / (hi - lo)).coerceIn(0f, 1f) * (bottom - top)

        var g = ceil((lo / step).toDouble()).toFloat() * step
        while (g <= hi) {
            c.drawLine(left, y(g), right, y(g), grid)
            c.drawText(if (step >= 1f) String.format("%.0f", g) else String.format("%.1f", g), dpf(4f), y(g) + dpf(4f), axis)
            g += step
        }

        val n = series.maxOfOrNull { it.values.size } ?: 0
        if (n < 2 || series.all { s -> s.values.all { it == null } }) {
            c.drawText(emptyText, left + dpf(8f), (top + bottom) / 2, axis)
            return
        }
        for (s in shown) {
            line.color = s.color
            val path = Path()
            var started = false
            val off = n - s.values.size // kürzere Reihen rechtsbündig
            s.values.forEachIndexed { i, v ->
                if (v == null) { started = false; return@forEachIndexed }
                val x = left + (right - left) * (i + off) / (n - 1).toFloat()
                if (!started) { path.moveTo(x, y(v)); started = true } else path.lineTo(x, y(v))
            }
            c.drawPath(path, line)
        }
    }
}
