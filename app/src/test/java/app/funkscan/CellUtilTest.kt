package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellUtilTest {
    @Test
    fun networkTypes() {
        assertEquals("LTE", CellUtil.networkTypeName(13))
        assertEquals("HSPA+", CellUtil.networkTypeName(15))
        assertEquals("UMTS", CellUtil.networkTypeName(3))
        assertEquals("unbekannt", CellUtil.networkTypeName(0))
    }

    @Test
    fun simAndServiceStates() {
        assertEquals("keine SIM", CellUtil.simStateName(1))
        assertEquals("bereit", CellUtil.simStateName(5))
        assertEquals("nur Notrufe", CellUtil.serviceStateName(2))
    }

    @Test
    fun unavailableValues() {
        assertFalse(CellUtil.validId(Int.MAX_VALUE))
        assertFalse(CellUtil.validId(-1))
        assertTrue(CellUtil.validId(0))
        assertEquals("-", CellUtil.idText(Int.MAX_VALUE))
        assertEquals("1234", CellUtil.idText(1234))
        assertFalse(CellUtil.validDbm(Int.MAX_VALUE))
        assertTrue(CellUtil.validDbm(-95))
    }

    @Test
    fun asuToDbm() {
        assertEquals(-113, CellUtil.gsmAsuToDbm(0))
        assertEquals(-85, CellUtil.gsmAsuToDbm(14))
        assertEquals(-51, CellUtil.gsmAsuToDbm(31))
        assertNull(CellUtil.gsmAsuToDbm(99))
    }

    @Test
    fun grades() {
        assertEquals(3, CellUtil.grade(-80))
        assertEquals(2, CellUtil.grade(-100))
        assertEquals(1, CellUtil.grade(-115))
    }
}
