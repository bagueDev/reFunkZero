package app.funkscan

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TunerMathTest {
    private fun sine(hz: Double, amp: Double = 8000.0, n: Int = 2048, sr: Int = 44100, harm: Boolean = false) =
        ShortArray(n) { i ->
            val t = i.toDouble() / sr
            var v = sin(2 * PI * hz * t)
            if (harm) v += 0.5 * sin(2 * PI * 2 * hz * t) + 0.3 * sin(2 * PI * 3 * hz * t)
            (amp * v).toInt().toShort()
        }

    @Test fun kammertonA4() {
        val n = TunerMath.note(440.0)
        assertEquals("A4", n.name); assertEquals(0, n.cents)
    }

    @Test fun noteMitAbweichung() {
        val n = TunerMath.note(82.41)
        assertEquals("E2", n.name)
        assertTrue(abs(n.cents) <= 1)
        val sharp = TunerMath.note(445.0)
        assertEquals("A4", sharp.name); assertEquals(20.0, sharp.cents.toDouble(), 1.0)
        assertEquals(-40.0, TunerMath.note(430.0).cents.toDouble(), 1.0)
    }

    @Test fun andererKammerton() {
        assertEquals(0, TunerMath.note(432.0, 432.0).cents)
    }

    @Test fun erkenntGitarrensaiten() {
        for (hz in listOf(82.41, 110.0, 146.83, 196.0, 246.94, 329.63, 440.0, 880.0)) {
            val p = TunerMath.detectPitch(sine(hz), 2048, 44100)
            assertNotNull("$hz", p)
            assertEquals("$hz", hz, p!!, hz * 0.005)
        }
    }

    @Test fun grundtonTrotzObertoenUndGenauigkeit() {
        val p = TunerMath.detectPitch(sine(110.0, harm = true), 2048, 44100)!!
        assertEquals(110.0, p, 0.6)
        val q = TunerMath.detectPitch(sine(441.5), 2048, 44100)!!
        assertEquals(441.5, q, 1.0)
    }

    @Test fun stilleUndRauschenGebenNull() {
        assertNull(TunerMath.detectPitch(ShortArray(2048), 2048, 44100))
        assertNull(TunerMath.detectPitch(sine(220.0, amp = 20.0), 2048, 44100))
        val r = java.util.Random(7)
        val noise = ShortArray(2048) { (r.nextGaussian() * 6000).toInt().toShort() }
        assertNull(TunerMath.detectPitch(noise, 2048, 44100))
    }

    @Test fun medianGlaettet() {
        val s = TunerMath.Smoother(5)
        listOf(440.0, 441.0, 440.5, 880.0).forEach { s.add(it) }
        assertEquals(440.5, s.add(440.0), 0.01)
    }
}
