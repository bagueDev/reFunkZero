package app.funkscan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.TypedValue
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class RadarDot(val label: String, val rssi: Float, val angle: Float, val tracker: Boolean, val stale: Boolean)

/** Radar: Mitte = du, Ringe = Entfernungsklassen aus dem Signalpegel. Die Richtung ist nicht messbar und nur ein fester Winkel pro Gerät. */
class RadarView(ctx: Context) : View(ctx) {
    var dots: List<RadarDot> = emptyList()
        set(v) { field = v; invalidate() }

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.LTGRAY; strokeWidth = dpf(1f) }
    private val ringText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = sp(10f); textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = sp(11f) }
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(cx, cy) - dpf(14f)
        if (r <= 0) return

        val names = listOf("sehr nah" to -55f, "nah" to -70f, "mittel" to -85f, "fern" to -100f)
        for ((name, rssi) in names) {
            val rr = r * RadarMath.radius(rssi)
            c.drawCircle(cx, cy, rr, ring)
            c.drawText(name, cx, cy - rr + sp(11f), ringText)
        }
        c.drawLine(cx - r, cy, cx + r, cy, ring)
        c.drawLine(cx, cy - r, cx, cy + r, ring)

        // Suchstrahl (nur Optik)
        val a = (System.currentTimeMillis() / 12 % 360).toFloat()
        sweep.color = Color.argb(40, 0x00, 0x69, 0x5C)
        c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), a - 90f - 40f, 40f, true, sweep)

        dot.color = Color.BLACK
        c.drawCircle(cx, cy, dpf(4f), dot)

        for (d in dots) {
            val rr = r * RadarMath.radius(d.rssi)
            val rad = Math.toRadians(d.angle.toDouble())
            val x = cx + (rr * sin(rad)).toFloat()
            val y = cy - (rr * cos(rad)).toFloat()
            dot.color = when {
                d.tracker -> Color.rgb(0xC6, 0x28, 0x28)
                d.stale -> Color.LTGRAY
                else -> Color.rgb(0x1E, 0x88, 0xE5)
            }
            c.drawCircle(x, y, if (d.tracker) dpf(8f) else dpf(6f), dot)
            if (d.label.isNotEmpty()) c.drawText(d.label, x + dpf(9f), y + dpf(4f), label)
        }
        ring.style = Paint.Style.FILL
        // Hinweis passend kürzen; rechts bleibt Platz für den Leisten-Knopf (Querformat)
        val room = width - dpf(8f) - dpf(64f)
        val hint = listOf(
            "Mitte = du. Die Richtung ist nicht messbar, nur die ungefähre Entfernung.",
            "Mitte = du. Nur die Entfernung ist ungefähr messbar.",
            "Mitte = du, Entfernung ungefähr"
        ).firstOrNull { ringText.measureText(it) <= room } ?: "Mitte = du"
        c.drawText(hint, dpf(8f), height - dpf(6f), ringText.apply { textAlign = Paint.Align.LEFT })
        ringText.textAlign = Paint.Align.CENTER
        ring.style = Paint.Style.STROKE
        if (isShown) postInvalidateOnAnimation()
    }
}
