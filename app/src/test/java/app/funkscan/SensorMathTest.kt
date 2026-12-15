package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorMathTest {
    @Test
    fun magnitudeOfVector() {
        assertEquals(5f, SensorMath.magnitude(3f, 4f, 0f), 0.001f)
        assertEquals(0f, SensorMath.magnitude(0f, 0f, 0f), 0.001f)
    }

    @Test
    fun geigerIsSilentBelowThresholdAndFasterWithMore() {
        assertNull(SensorMath.tickIntervalMs(1f))
        assertNull(SensorMath.tickIntervalMs(-1.5f))
        val slow = SensorMath.tickIntervalMs(5f)
        val fast = SensorMath.tickIntervalMs(30f)
        assertNotNull(slow); assertNotNull(fast)
        assertTrue(fast!! < slow!!)
        assertEquals(slow, SensorMath.tickIntervalMs(-5f)) // Vorzeichen egal
        assertTrue(SensorMath.tickIntervalMs(500f)!! >= 33) // höchstens 30 Ticks pro Sekunde
    }

    @Test
    fun altitudeFromPressure() {
        assertEquals(0f, SensorMath.altitude(1013.25f, 1013.25f), 0.001f)
        // 1 hPa weniger entspricht in Meereshöhe etwa 8,4 m mehr Höhe
        assertEquals(8.4f, SensorMath.altitude(1013.25f, 1012.25f), 0.3f)
        assertTrue(SensorMath.altitude(1013.25f, 900f) > 900f)
        assertTrue(SensorMath.altitude(1000f, 1001f) < 0f)
    }

    @Test
    fun niceSteps() {
        assertEquals(1f, SensorMath.niceStep(0.8f), 0.0001f)
        assertEquals(2f, SensorMath.niceStep(1.7f), 0.0001f)
        assertEquals(5f, SensorMath.niceStep(3.2f), 0.0001f)
        assertEquals(10f, SensorMath.niceStep(7.5f), 0.0001f)
        assertEquals(20f, SensorMath.niceStep(17f), 0.0001f)
        assertEquals(0.5f, SensorMath.niceStep(0.4f), 0.0001f)
        assertEquals(1f, SensorMath.niceStep(0f), 0.0001f)
    }

    @Test
    fun radarAngleIsStableAndInRange() {
        val a = RadarMath.angleDeg("AA:BB:CC:DD:EE:FF")
        assertEquals(a, RadarMath.angleDeg("AA:BB:CC:DD:EE:FF"), 0f)
        assertTrue(a >= 0f && a < 360f)
        assertTrue(RadarMath.angleDeg("") in 0f..359f)
    }

    @Test
    fun radarRadiusGrowsWithWeakerSignal() {
        assertTrue(RadarMath.radius(-50f) < RadarMath.radius(-70f))
        assertTrue(RadarMath.radius(-70f) < RadarMath.radius(-90f))
        assertEquals(1f, RadarMath.radius(-127f), 0f)
        assertEquals(0.05f, RadarMath.radius(-10f), 0f)
    }
}

class MagLevelsTest {
    @org.junit.Test
    fun levelBoundaries() {
        org.junit.Assert.assertEquals(0, MagLevels.of(10f).rank)
        org.junit.Assert.assertEquals(1, MagLevels.of(25f).rank)
        org.junit.Assert.assertEquals(1, MagLevels.of(48f).rank)
        org.junit.Assert.assertEquals(1, MagLevels.of(65f).rank)
        org.junit.Assert.assertEquals(2, MagLevels.of(80f).rank)
        org.junit.Assert.assertEquals(3, MagLevels.of(161f).rank)
        org.junit.Assert.assertEquals(4, MagLevels.of(500f).rank)
        org.junit.Assert.assertEquals(5, MagLevels.of(2000f).rank)
    }
}
