package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMathTest {
    @Test
    fun currentUnits() {
        assertEquals(425, DeviceMath.currentMa(425))        // schon mA (Samsung)
        assertEquals(425, DeviceMath.currentMa(-425000))    // µA, entladend
        assertEquals(1500, DeviceMath.currentMa(1500000))
        assertEquals(0, DeviceMath.currentMa(0))
    }

    @Test
    fun texts() {
        assertEquals("3,0 GB", DeviceMath.fmtBytes(3221225472L))
        assertEquals("512 MB", DeviceMath.fmtBytes(536870912L))
        assertEquals("2 T 3 h 4 min", DeviceMath.fmtUptime((2L * 1440 + 3 * 60 + 4) * 60000))
        assertEquals("5 min", DeviceMath.fmtUptime(5 * 60000L))
        assertEquals("USB (z. B. PC-Anschluss)", DeviceMath.plugText(2))
        assertEquals("kabellos", DeviceMath.plugText(4))
        assertEquals("nicht angeschlossen", DeviceMath.plugText(0))
        assertEquals("lädt", DeviceMath.statusText(2))
        assertEquals("gut", DeviceMath.healthText(2))
    }

    @Test
    fun speedAndPower() {
        assertTrue(DeviceMath.chargeSpeed(425).startsWith("langsam"))
        assertEquals("schnell", DeviceMath.chargeSpeed(2000))
        assertEquals(1.64, DeviceMath.watts(425, 3861), 0.01)
        assertEquals("1190 MHz", DeviceMath.fmtMHz(1190400))
    }
}
