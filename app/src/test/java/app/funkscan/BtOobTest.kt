package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class BtOobTest {
    // Echte Bytes aus dem NFC-Tag des Sony SRS-XB30 (die ersten 48 von 55 Byte, wie in der App angezeigt)
    private val hex = "37 00 65 A7 41 0B D5 B8 17 09 53 52 53 2D 58 42 33 30 00 00 00 00 00 00 00 00 00 00 00 00 00 00 04 0D 14 04 24 11 03 08 11 0B 11 0C 11 0D 11 0E"
    private val bytes = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun decodesSonySpeaker() {
        val b = BtOobParser.parse(bytes)
        assertNotNull(b)
        assertEquals("B8:D5:0B:41:A7:65", b!!.mac)
        assertEquals("SRS-XB30", b.name)
        assertEquals(0x240414, b.cod)
        assertEquals("Audio/Video, Lautsprecher", b.deviceClass())
        // Die Daten enden mitten im 5. UUID (0E statt 0E 11): nur die 4 vollständigen werden gelesen
        assertEquals(listOf(0x1108, 0x110B, 0x110C, 0x110D), b.uuids)
    }

    @Test
    fun decodesFifthUuidWhenComplete() {
        val full = bytes + 0x11.toByte()
        assertEquals(listOf(0x1108, 0x110B, 0x110C, 0x110D, 0x110E), BtOobParser.parse(full)!!.uuids)
    }

    @Test
    fun rejectsTooShort() {
        assertEquals(null, BtOobParser.parse(ByteArray(3)))
    }
}
