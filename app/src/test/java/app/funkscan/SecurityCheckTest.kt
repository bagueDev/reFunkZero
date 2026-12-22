package app.funkscan

import app.funkscan.SecurityCheck.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityCheckTest {
    @Test
    fun patchAge() {
        assertEquals(112, SecurityCheck.patchAgeMonths("2017-08-01", 2026, 12))
        assertEquals(0, SecurityCheck.patchAgeMonths("2027-01-05", 2026, 12))
        assertNull(SecurityCheck.patchAgeMonths("2017-08-01", 2014, 1)) // Uhr falsch
        for (p in listOf(null, "", "?", "2017-13-01")) assertNull(SecurityCheck.patchAgeMonths(p, 2026, 12))
        assertEquals("9 Jahre alt", SecurityCheck.fmtAge(112))
    }

    @Test
    fun patchLevels() {
        assertEquals(Level.RISK, SecurityCheck.patch("2017-08-01", 2026, 12).level)
        assertEquals(Level.WARN, SecurityCheck.patch("2025-12-01", 2026, 12).level)
        assertEquals(Level.OK, SecurityCheck.patch("2026-10-01", 2026, 12).level)
        assertEquals(Level.UNKNOWN, SecurityCheck.patch("?", 2026, 12).level)
    }

    @Test
    fun bluetoothLevels() {
        assertEquals(Level.OK, SecurityCheck.bluetooth(false, "2017-08-01", 2026, 12).level)
        val r = SecurityCheck.bluetooth(true, "2017-08-01", 2026, 12)
        assertEquals(Level.RISK, r.level)
        assertTrue("BlueBorne" in r.text)
        assertEquals(Level.WARN, SecurityCheck.bluetooth(true, "2017-09-01", 2026, 12).level)
        assertEquals(Level.WARN, SecurityCheck.bluetooth(true, null, 2026, 12).level)
        assertEquals(Level.OK, SecurityCheck.bluetooth(true, "2026-10-01", 2026, 12).level)
        assertEquals(Level.UNKNOWN, SecurityCheck.bluetooth(null, "2026-10-01", 2026, 12).level)
    }

    @Test
    fun othersAndSummary() {
        assertEquals(Level.RISK, SecurityCheck.encryption(1).level)
        assertEquals(Level.OK, SecurityCheck.encryption(5).level)
        assertEquals(Level.UNKNOWN, SecurityCheck.encryption(-1).level)
        assertEquals("1 × Risiko, 1 × Achtung", SecurityCheck.summary(listOf(SecurityCheck.encryption(1), SecurityCheck.usbDebugging(true), SecurityCheck.usbDebugging(false))))
        assertEquals("Alles gut", SecurityCheck.summary(listOf(SecurityCheck.usbDebugging(false))))
    }
}
