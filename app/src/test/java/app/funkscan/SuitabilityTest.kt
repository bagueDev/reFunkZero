package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuitabilityTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun randomUidDetected() {
        assertTrue(TagSuitability.isRandomUid(b(0x08, 0xF8, 0x03, 0xE0)))   // Bankkarte aus dem Test
        assertFalse(TagSuitability.isRandomUid(b(0x04, 0xA1, 0xB2, 0xC3, 0xD4, 0xE5, 0xF6))) // NTAG, 7 Byte
        assertFalse(TagSuitability.isRandomUid(b(0x02, 0xFE, 0, 0, 0, 0, 0, 0)))               // FeliCa IDm
        assertFalse(TagSuitability.isRandomUid(b(0x3A, 0x11, 0x22, 0x33)))                      // MIFARE, 4 Byte fest
    }

    @Test
    fun bankCardNotUsable() {
        val l = TagSuitability.evaluate(b(0x08, 0xF8, 0x03, 0xE0), null, 0, false, false)
        assertTrue(l.any { it.startsWith("Als Auslöser: NEIN") })
        assertTrue(l.any { it.startsWith("Als Schreib-Tag: NEIN") })
    }

    @Test
    fun readOnlySpeakerNotWritable() {
        val l = TagSuitability.evaluate(b(0x02, 0xFE, 0, 0, 0, 0, 0, 0), false, 368, false, false)
        assertTrue(l.any { it.startsWith("Als Auslöser: JA") })
        assertTrue(l.any { it.contains("schreibgeschützt") })
        assertTrue(l.any { it.startsWith("Als Schreib-Tag: NEIN") })
    }

    @Test
    fun blankNtagFormatable() {
        val l = TagSuitability.evaluate(b(4, 1, 2, 3, 4, 5, 6), null, 0, true, true)
        assertTrue(l.any { it.startsWith("Als Schreib-Tag: JA") })
    }

    @Test
    fun formatBlockedForOtherCards() {
        val l = TagSuitability.evaluate(b(0x3A, 1, 2, 3), null, 0, true, false)
        assertTrue(l.any { it.startsWith("Als Schreib-Tag: NEIN") })
        assertTrue(l.any { it.contains("Formatieren gesperrt") })
    }

    @Test
    fun writableNdefTag() {
        val l = TagSuitability.evaluate(b(4, 1, 2, 3, 4, 5, 6), true, 137, false, true)
        assertTrue(l.any { it.contains("bis 137 Byte") })
        assertTrue(l.any { it.startsWith("Als Schreib-Tag: JA") })
    }

    @Test
    fun urlNormalization() {
        assertEquals("https://example.org/licht", WriteUtil.normalizeUrl(" example.org/licht "))
        assertEquals("http://192.168.0.5/on", WriteUtil.normalizeUrl("http://192.168.0.5/on"))
        assertEquals("tel:+491234", WriteUtil.normalizeUrl("tel:+491234"))
        assertEquals("Von: Anna\nDatum: 15.12.2026\n\nHallo Ü", WriteUtil.postcardText(" Anna ", " Hallo Ü ", "15.12.2026"))
        assertEquals("Datum: 15.12.2026\n\nHi", WriteUtil.postcardText("  ", "Hi", "15.12.2026"))
        assertEquals("https://localhost:8123/x", WriteUtil.normalizeUrl("localhost:8123/x"))
    }
}
