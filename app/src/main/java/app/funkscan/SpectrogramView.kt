package app.funkscan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.TypedValue
import android.view.View

/** Spektrogramm: x = Zeit (rechts neu), y = Frequenz bis 22 kHz, Farbe = Pegel. */
class SpectrogramView(ctx: Context) : View(ctx) {
    private val cols = 300
    private val rows = 256
    private val maxHz = 22050f
    private val bmp = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888)
    private var head = 0
    private val colBuf = IntArray(rows)
    private val palette = IntArray(256) { color(it / 255f) }

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dpf(v: Float) = v * resources.displayMetrics.density
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = sp(10f) }
    private val mark = Paint().apply { color = Color.rgb(0xFF, 0x52, 0x52); strokeWidth = dpf(1f) }

    init { bmp.eraseColor(color(0f)) }

    private fun lerp(a: Int, b: Int, t: Float) = (a + (b - a) * t).toInt()

    private fun color(t0: Float): Int {
        val t = t0.coerceIn(0f, 1f)
        return when {
            t < 0.25f -> { val u = t / 0.25f; Color.rgb(0, 0, lerp(20, 200, u)) }
            t < 0.5f -> { val u = (t - 0.25f) / 0.25f; Color.rgb(0, lerp(0, 220, u), lerp(200, 220, u)) }
            t < 0.75f -> { val u = (t - 0.5f) / 0.25f; Color.rgb(lerp(0, 255, u), 220, lerp(220, 0, u)) }
            else -> { val u = (t - 0.75f) / 0.25f; Color.rgb(255, lerp(220, 0, u), 0) }
        }
    }

    /** specDb: Betragsspektrum in dB (0 = Vollaussteuerung), Bereich -100 bis -20 wird dargestellt. */
    fun addFrame(specDb: FloatArray) {
        val per = specDb.size / rows
        for (r in 0 until rows) {
            var m = -200f
            for (i in r * per until (r + 1) * per) if (specDb[i] > m) m = specDb[i]
            val t = ((m + 100f) / 80f).coerceIn(0f, 1f)
            colBuf[rows - 1 - r] = palette[(t * 255).toInt()]
        }
        bmp.setPixels(colBuf, 0, 1, head, 0, 1, rows)
        head = (head + 1) % cols
        invalidate()
    }

    fun clear() { bmp.eraseColor(color(0f)); head = 0; invalidate() }

    override fun onDraw(c: Canvas) {
        c.drawColor(color(0f)) // dunkler Grund auch hinter der Frequenzbeschriftung
        val left = dpf(40f)
        val w = width - left.toInt()
        val h = height
        if (w <= 0) return
        val oldW = w * (cols - head) / cols
        c.drawBitmap(bmp, Rect(head, 0, cols, rows), Rect(left.toInt(), 0, left.toInt() + oldW, h), bmpPaint)
        if (head > 0) c.drawBitmap(bmp, Rect(0, 0, head, rows), Rect(left.toInt() + oldW, 0, width, h), bmpPaint)
        for (khz in intArrayOf(0, 5, 10, 15, 20)) {
            val y = h - h * (khz * 1000f / maxHz)
            c.drawText("${khz}k", dpf(4f), (y - dpf(2f)).coerceIn(sp(10f), h.toFloat()), text)
        }
        val yu = h - h * (17000f / maxHz)
        c.drawLine(left, yu, width.toFloat(), yu, mark)
        c.drawText("Ultraschall ab 17 kHz (experimentell)", left + dpf(6f), yu - dpf(3f), text)
    }
}
