package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AudioMathTest {
    private val fs = 44100
    private val n = 2048

    private fun sine(freq: Double, amp: Double): ShortArray =
        ShortArray(n) { (amp * 32767.0 * sin(2.0 * PI * freq * it / fs)).toInt().toShort() }

    @Test
    fun fftFindsBin() {
        val re = DoubleArray(8) { sin(2.0 * PI * 2 * it / 8) }
        val im = DoubleArray(8)
        AudioMath.fft(re, im)
        val mag = DoubleArray(8) { Math.hypot(re[it], im[it]) }
        assertEquals(4.0, mag[2], 1e-9)
        assertEquals(0.0, mag[1], 1e-9)
    }

    @Test
    fun aWeightingReferenceValues() {
        assertEquals(0.0, AudioMath.aWeightingDb(1000.0), 0.1)
        assertEquals(-19.1, AudioMath.aWeightingDb(100.0), 0.3)
        assertEquals(1.2, AudioMath.aWeightingDb(2500.0), 0.3)
        assertTrue(AudioMath.aWeightingDb(50.0) < -25.0)
    }

    @Test
    fun levelOfHalfScaleSine() {
        val f = AudioMath.analyze(sine(990.5, 0.5), n, fs) // Bin-Mitte
        assertEquals(-9.0f, f.rmsDb, 0.3f)  // 20*log10(0.5/sqrt2)
        assertEquals(-9.0f, f.dbA, 0.7f)    // bei 1 kHz ist die A-Bewertung 0 dB
    }

    @Test
    fun peakFrequencyOfSine() {
        val f = AudioMath.analyze(sine(1000.0, 0.5), n, fs)
        assertEquals(1000f, f.peakHz, 6f)
        val g = AudioMath.analyze(sine(440.0, 0.5), n, fs)
        assertEquals(440f, g.peakHz, 6f)
    }

    @Test
    fun ultrasoundDetection() {
        assertTrue(AudioMath.analyze(sine(19000.0, 0.2), n, fs).ultrasound)
        assertEquals(19000f, AudioMath.analyze(sine(19000.0, 0.2), n, fs).ultraHz, 40f)
        assertFalse(AudioMath.analyze(sine(1000.0, 0.5), n, fs).ultrasound)
        val r = java.util.Random(1)
        val noise = ShortArray(n) { (r.nextGaussian() * 3000).toInt().toShort() }
        assertFalse(AudioMath.analyze(noise, n, fs).ultrasound)
    }

    @Test
    fun silenceIsVeryQuiet() {
        val f = AudioMath.analyze(ShortArray(n), n, fs)
        assertTrue(f.rmsDb < -100f)
        assertFalse(f.ultrasound)
    }

    @Test
    fun noteNames() {
        assertEquals("A4" to 0, AudioMath.noteName(440.0))
        assertEquals("C4", AudioMath.noteName(261.63).first)
        assertTrue(abs(AudioMath.noteName(261.63).second) <= 1)
        assertEquals("A5" to 0, AudioMath.noteName(880.0))
        assertEquals("A#4", AudioMath.noteName(466.16).first)
        assertEquals("A4", AudioMath.noteName(448.0).first)
        assertTrue(AudioMath.noteName(448.0).second > 20)
    }

    @Test
    fun soundLevels() {
        assertEquals(0, SoundLevels.of(30f).rank)
        assertEquals(1, SoundLevels.of(45f).rank)
        assertEquals(2, SoundLevels.of(65f).rank)
        assertEquals(3, SoundLevels.of(80f).rank)
        assertEquals(4, SoundLevels.of(90f).rank)
        assertEquals(5, SoundLevels.of(110f).rank)
    }
}

class CalibrationTest {
    @org.junit.Test
    fun offsetReachesReference() {
        org.junit.Assert.assertEquals(95f, Calibration.offset(60f, -35f)!!, 1e-4f)
        org.junit.Assert.assertNull(Calibration.offset(5f, -35f))      // Referenz unsinnig
        org.junit.Assert.assertNull(Calibration.offset(200f, -35f))
        org.junit.Assert.assertNull(Calibration.offset(60f, -120f))    // praktisch Stille
        org.junit.Assert.assertNull(Calibration.offset(60f, 10f))      // Versatz außerhalb 40..160
        org.junit.Assert.assertNull(Calibration.offset(Float.NaN, -35f))
    }
}
