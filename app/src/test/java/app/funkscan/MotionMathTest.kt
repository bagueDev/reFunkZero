package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionMathTest {
    private val W = 40
    private val H = 30
    private fun still(v: Int = 100) = IntArray(W * H) { v }
    /** Bild mit hellem Block (Anteil ca. share) */
    private fun withBlock(share: Float, v: Int = 100, b: Int = 220): IntArray {
        val g = still(v)
        val k = (W * H * share).toInt()
        for (i in 0 until k) g[i] = b
        return g
    }

    private fun warm(c: MotionCounter, t0: Long = 0): Long {
        var t = t0
        repeat(35) { c.onFrame(still(), t); t += 100 }
        return t
    }

    @Test fun ruhigesBildZaehltNichts() {
        val c = MotionCounter()
        var t = warm(c)
        repeat(100) { assertFalse(c.onFrame(still(), t)); t += 100 }
        assertEquals(0, c.count)
    }

    @Test fun eineBewegungZaehltEinmal() {
        val c = MotionCounter()
        var t = warm(c)
        var fired = 0
        repeat(10) { if (c.onFrame(withBlock(0.1f), t)) fired++; t += 100 }
        assertEquals(1, fired)
        assertEquals(1, c.count)
        assertTrue(c.moving)
    }

    @Test fun zuKleinesZaehltNicht() {
        val c = MotionCounter(minArea = 0.05f)
        var t = warm(c)
        repeat(10) { c.onFrame(withBlock(0.02f), t); t += 100 }
        assertEquals(0, c.count)
    }

    @Test fun pauseVerhindertDoppelzaehlung() {
        val c = MotionCounter(pauseMs = 3000)
        var t = warm(c)
        // an/aus/an innerhalb 1 s
        repeat(3) { c.onFrame(withBlock(0.1f), t); t += 100 }
        repeat(3) { c.onFrame(still(), t); t += 100 }
        repeat(3) { c.onFrame(withBlock(0.1f), t); t += 100 }
        assertEquals(1, c.count)
        // nach der Pause wieder
        repeat(10) { c.onFrame(still(), t); t += 400 }
        repeat(3) { c.onFrame(withBlock(0.1f), t); t += 100 }
        assertEquals(2, c.count)
    }

    @Test fun lichtwechselIstKeineBewegung() {
        val c = MotionCounter()
        var t = warm(c)
        repeat(10) { c.onFrame(still(230), t); t += 100 }
        assertEquals(0, c.count)
        repeat(10) { c.onFrame(still(230), t); t += 100 }
        assertEquals(0, c.count)
    }

    @Test fun langsameHelligkeitsaenderungWirdNachgezogen() {
        val c = MotionCounter()
        var t = warm(c)
        for (v in 100..160 step 2) { c.onFrame(still(v), t); t += 200 }
        assertEquals(0, c.count)
    }

    @Test fun rasterAusNv21() {
        val w = 32; val h = 16
        val d = ByteArray(w * h) { 100 }
        for (y in 0 until 8) for (x in 0 until 8) d[y * w + x] = 200.toByte()
        val g = MotionCounter.grid(d, w, h, 8)
        assertEquals(4 * 2, g.size)
        assertEquals(200, g[0]); assertEquals(100, g[1])
    }

    @Test fun jeStunde() {
        val now = 10 * 3_600_000L
        val ev = listOf(now - 10, now - 3_600_000L - 5, now - 3_600_000L - 6, now - 30 * 3_600_000L)
        val p = MotionCounter.perHour(ev, now, 24)
        assertEquals(24, p.size)
        assertEquals(1, p[23]); assertEquals(2, p[22]); assertEquals(3, p.sum())
    }
}
