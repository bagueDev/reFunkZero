package app.funkscan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View

/** Anzeige des Stimmgeräts: große Note, Frequenz und eine Skala von -50 bis +50 Cent mit Nadel. */
class TunerView(ctx: Context) : View(ctx) {
    private var note: String? = null
    private var hz = 0f
    private var cents = 0
    private var target = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun set(note: String?, hz: Float, cents: Int, target: Float) {
        this.note = note; this.hz = hz; this.cents = cents; this.target = target
        invalidate()
    }

    private fun tone(c: Int) = when {
        Math.abs(c) <= 5 -> Color.rgb(0x2E, 0x7D, 0x32)
        Math.abs(c) <= 15 -> Color.rgb(0xEF, 0x8F, 0x00)
        else -> Color.rgb(0xC6, 0x28, 0x28)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density
        val n = note
        val col = if (n == null) Pal.hint else tone(cents)
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.color = col
        val big = minOf(h * 0.38f, w * 0.30f)
        p.textSize = big
        if (n != null) c.drawText(n, w / 2, h * 0.34f, p)
        p.typeface = Typeface.DEFAULT
        p.color = Pal.sub
        p.textSize = 16f * d
        val line = if (n == null) "Ton spielen oder singen (nah ans Mikrofon)"
        else String.format(java.util.Locale.GERMANY, "%.1f Hz   Soll %.1f Hz   %+d Cent", hz, target, cents)
        c.drawText(line, w / 2, h * 0.47f, p)
        if (n != null) {
            p.textSize = 20f * d
            p.color = col
            c.drawText(if (Math.abs(cents) <= 5) "gestimmt" else if (cents < 0) "zu tief ↑ höher stimmen" else "zu hoch ↓ tiefer stimmen", w / 2, h * 0.56f, p)
        }
        // Skala
        val l = w * 0.08f
        val r = w * 0.92f
        val y = h * 0.74f
        val tick = 14f * d
        p.strokeWidth = 2f * d
        p.color = Color.argb(70, 0x2E, 0x7D, 0x32)
        c.drawRect(l + (r - l) * 0.45f, y - tick * 1.6f, l + (r - l) * 0.55f, y + tick * 1.6f, p)
        p.color = Pal.grid
        for (i in -5..5) {
            val x = l + (r - l) * (i + 5) / 10f
            val t = if (i == 0) tick * 1.6f else tick
            c.drawLine(x, y - t, x, y + t, p)
        }
        c.drawLine(l, y, r, y, p)
        p.textSize = 13f * d
        p.color = Pal.hint
        c.drawText("-50", l, y + tick * 3f, p)
        c.drawText("0", (l + r) / 2, y + tick * 3f, p)
        c.drawText("+50", r, y + tick * 3f, p)
        if (n != null) {
            val x = l + (r - l) * (cents.coerceIn(-50, 50) + 50) / 100f
            p.color = col
            p.strokeWidth = 5f * d
            c.drawLine(x, y - tick * 2.2f, x, y + tick * 2.2f, p)
            c.drawCircle(x, y - tick * 2.2f, 7f * d, p)
        }
    }
}
