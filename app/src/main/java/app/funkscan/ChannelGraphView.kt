package app.funkscan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import kotlin.math.PI
import kotlin.math.cos

/** Kanalgrafik wie bei WLAN-Analyzern: jedes Netz als Bogen (20 MHz breit) über seiner Mittenfrequenz. */
class ChannelGraphView(ctx: Context) : View(ctx) {
    data class Net(val ssid: String, val freq: Int, val level: Int)

    var nets: List<Net> = emptyList()
        set(v) { field = v; invalidate() }
    var band5 = false
        set(v) { field = v; invalidate() }

    private val palette = intArrayOf(
        Color.rgb(0xE5, 0x39, 0x35), Color.rgb(0x1E, 0x88, 0xE5), Color.rgb(0x43, 0xA0, 0x47),
        Color.rgb(0xFB, 0x8C, 0x00), Color.rgb(0x8E, 0x24, 0xAA), Color.rgb(0x00, 0x97, 0xA7),
        Color.rgb(0x6D, 0x4C, 0x41), Color.rgb(0xC0, 0xCA, 0x33)
    )
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dpf(2f) }
    private val grid = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }
    private val axisText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = sp(10f) }
    private val labelChannels5 = setOf(36, 52, 100, 116, 132, 149, 165)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(10f); textAlign = Paint.Align.CENTER }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val left = dpf(38f)
        val right = w - dpf(8f)
        val top = dpf(14f)
        val bottom = h - dpf(24f)

        val f0: Float
        val f1: Float
        val ticks: List<Pair<Int, Int>> // Kanal -> Frequenz
        if (band5) {
            f0 = 5160f; f1 = 5840f
            ticks = (listOf(36, 40, 44, 48, 52, 56, 60, 64) + (100..144 step 4) + listOf(149, 153, 157, 161, 165))
                .map { it to 5000 + it * 5 }
        } else {
            f0 = 2399f; f1 = 2486f
            ticks = (1..13).map { it to 2412 + (it - 1) * 5 }
        }
        val visible = nets.filter { if (band5) it.freq >= 4900 else it.freq < 3000 }.sortedBy { it.level }
        // Skala oben an das stärkste Netz anpassen (auf 10 dBm aufgerundet, zwischen -50 und -20)
        val strongestLevel = visible.lastOrNull()?.level ?: -50
        val topDbm = (Math.ceil((strongestLevel + 10) / 10.0) * 10).toFloat().coerceIn(-50f, -20f)
        fun x(f: Float) = left + (f - f0) / (f1 - f0) * (right - left)
        fun y(dbm: Float) = bottom - ((dbm + 100f) / (topDbm + 100f)).coerceIn(0f, 1f) * (bottom - top)

        // Raster und dBm-Beschriftung
        for (d in intArrayOf(-40, -60, -80)) {
            if (d > topDbm) continue
            c.drawLine(left, y(d.toFloat()), right, y(d.toFloat()), grid)
            c.drawText("$d", dpf(4f), y(d.toFloat()) + dpf(4f), axisText)
        }
        c.drawText("dBm", dpf(4f), bottom + dpf(16f), axisText)
        c.drawLine(left, bottom, right, bottom, Paint().apply { color = Color.GRAY; strokeWidth = 2f })

        // Kanalbeschriftung
        axisText.textAlign = Paint.Align.CENTER
        for ((ch, f) in ticks) {
            c.drawLine(x(f.toFloat()), bottom, x(f.toFloat()), bottom + dpf(4f), grid)
            if (!band5 || ch in labelChannels5) c.drawText("$ch", x(f.toFloat()), bottom + dpf(16f), axisText)
        }
        axisText.textAlign = Paint.Align.LEFT

        if (visible.isEmpty()) {
            label.color = Color.GRAY
            c.drawText("Keine Netze in diesem Band", (left + right) / 2, (top + bottom) / 2, label)
            return
        }
        for (n in visible) {
            val col = palette[(n.ssid.hashCode() and 0x7FFFFFFF) % palette.size]
            fill.color = (col and 0x00FFFFFF) or 0x44000000
            stroke.color = col
            val path = Path()
            val steps = 24
            val half = 10f
            val top0 = y(n.level.toFloat())
            for (i in 0..steps) {
                val t = -1f + 2f * i / steps
                val px = x(n.freq + t * half)
                val py = bottom - (bottom - top0) * (0.5f + 0.5f * cos(PI.toFloat() * t))
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            val outline = Path(path)
            path.lineTo(x(n.freq + half), bottom)
            path.lineTo(x(n.freq - half), bottom)
            path.close()
            c.drawPath(path, fill)
            c.drawPath(outline, stroke)
        }

        // Beschriftungen von stark nach schwach, ohne Überlappung
        val placed = ArrayList<RectF>()
        for (n in visible.asReversed()) {
            val col = palette[(n.ssid.hashCode() and 0x7FFFFFFF) % palette.size]
            val name = if (n.ssid.isEmpty()) "?" else if (n.ssid.length > 14) n.ssid.take(13) + "…" else n.ssid
            val lx = x(n.freq.toFloat())
            val ly = y(n.level.toFloat()) - dpf(4f)
            val tw = label.measureText(name)
            val r = RectF(lx - tw / 2 - 2f, ly - label.textSize, lx + tw / 2 + 2f, ly + 4f)
            if (placed.any { RectF.intersects(it, r) }) continue
            placed += r
            label.color = col
            c.drawText(name, lx, ly, label)
        }
    }
}
