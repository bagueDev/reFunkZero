package app.funkscan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.TypedValue
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class SkySat(val prn: Int, val snr: Float, val elev: Float, val azim: Float, val used: Boolean)

/** Himmelsansicht: Satelliten nach Azimut (Richtung) und Elevation (Höhe), gefärbt nach Signalstärke. */
class SkyplotView(ctx: Context) : View(ctx) {
    var sats: List<SkySat> = emptyList()
        set(v) { field = v; invalidate() }

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dpf(v: Float) = v * resources.displayMetrics.density

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Pal.grid; strokeWidth = 2f }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dpf(2f) }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(11f); textAlign = Paint.Align.CENTER; color = Pal.sub }

    private fun snrColor(snr: Float) = when {
        snr <= 0f -> Pal.hint
        snr < 20f -> Color.rgb(0xC6, 0x28, 0x28)
        snr < 30f -> Color.rgb(0xEF, 0x8F, 0x00)
        else -> Color.rgb(0x2E, 0x7D, 0x32)
    }

    override fun onDraw(c: Canvas) {
        val legendH = dpf(20f)
        val cx = width / 2f
        val cy = (height - legendH) / 2f
        val r = min(width.toFloat(), height - legendH) / 2f - dpf(18f)
        if (r <= 0) return

        // Ringe bei 0°, 30°, 60° Elevation, Kreuz und Himmelsrichtungen
        for (k in 1..3) c.drawCircle(cx, cy, r * k / 3f, ring)
        c.drawLine(cx - r, cy, cx + r, cy, ring)
        c.drawLine(cx, cy - r, cx, cy + r, ring)
        c.drawText("N", cx, cy - r - dpf(4f), text)
        c.drawText("S", cx, cy + r + dpf(13f), text)
        c.drawText("W", cx - r - dpf(10f), cy + dpf(4f), text)
        c.drawText("O", cx + r + dpf(10f), cy + dpf(4f), text)

        var unplaced = 0
        for (s in sats) {
            // Ohne Winkeldaten (0°/0° und kein Signal) kann der Satellit nicht eingezeichnet werden
            if (s.elev == 0f && s.azim == 0f && s.snr == 0f) { unplaced++; continue }
            val rr = r * (90f - s.elev.coerceIn(0f, 90f)) / 90f
            val a = Math.toRadians(s.azim.toDouble())
            val px = cx + (rr * sin(a)).toFloat()
            val py = cy - (rr * cos(a)).toFloat()
            dot.color = snrColor(s.snr)
            val rad = if (s.used) dpf(9f) else dpf(6f)
            c.drawCircle(px, py, rad, dot)
            dotRim.color = if (s.used) Pal.text else (if (Pal.dark) Color.rgb(0x12, 0x1A, 0x18) else Color.WHITE)
            c.drawCircle(px, py, rad, dotRim)
            c.drawText(s.prn.toString(), px, py - rad - dpf(2f), text)
        }

        // Legende
        val ly = height - dpf(6f)
        text.textAlign = Paint.Align.LEFT
        var lx = dpf(8f)
        for ((txt, col) in listOf("<20 dB-Hz" to snrColor(10f), "20–30" to snrColor(25f), ">30" to snrColor(35f), "kein" to snrColor(0f))) {
            dot.color = col
            c.drawCircle(lx + dpf(5f), ly - dpf(4f), dpf(5f), dot)
            c.drawText(txt, lx + dpf(14f), ly, text)
            lx += dpf(14f) + text.measureText(txt) + dpf(10f)
        }
        text.textAlign = Paint.Align.CENTER
        if (unplaced > 0) {
            text.textAlign = Paint.Align.RIGHT
            c.drawText("$unplaced ohne Winkeldaten", width - dpf(8f), dpf(14f), text)
            text.textAlign = Paint.Align.CENTER
        }
        // Schwarzer Rand = im Fix (rechts neben der Legende, eine Zeile tiefer)
        text.textAlign = Paint.Align.RIGHT
        c.drawText("Rand = im Fix", width - dpf(8f), ly, text)
        text.textAlign = Paint.Align.CENTER
    }
}
