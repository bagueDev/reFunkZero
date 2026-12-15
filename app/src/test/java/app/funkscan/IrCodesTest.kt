package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IrCodesTest {
    /** Rekonstruiert die 4 Bytes als Hex in der üblichen MSB-Darstellung (z. B. 0x20DF10EF). */
    private fun decodeWord(p: IntArray, firstBitIndex: Int): Long {
        var word = 0L
        for (byteIdx in 0..3) {
            var v = 0
            for (bit in 0..7) {
                val spaceIdx = firstBitIndex + (byteIdx * 8 + bit) * 2 + 1
                if (p[spaceIdx] == 1690) v = v or (1 shl bit)
            }
            word = (word shl 8) or Integer.reverse(v).ushr(24).toLong()
        }
        return word
    }

    @Test
    fun lgPowerIsKnownNecCode() {
        val s = IrCodes.nec(0x04, 0x08)
        assertEquals(38000, s.carrierHz)
        assertEquals(68, s.pattern.size)
        assertEquals(9000, s.pattern[0])
        assertEquals(4500, s.pattern[1])
        assertEquals(0x20DF10EFL, decodeWord(s.pattern, 2))
    }

    @Test
    fun lgVolumeCodes() {
        assertEquals(0x20DF40BFL, decodeWord(IrCodes.nec(0x04, 0x02).pattern, 2))
        assertEquals(0x20DFC03FL, decodeWord(IrCodes.nec(0x04, 0x03).pattern, 2))
    }

    @Test
    fun lgAndSamsungChannelCodes() {
        assertEquals(0x20DF00FFL, decodeWord(IrCodes.nec(0x04, 0x00).pattern, 2)) // LG Programm +
        assertEquals(0x20DF807FL, decodeWord(IrCodes.nec(0x04, 0x01).pattern, 2)) // LG Programm -
        assertEquals(0xE0E048B7L, decodeWord(IrCodes.samsung(0x07, 0x12).pattern, 2)) // Samsung Programm +
        assertEquals(0xE0E008F7L, decodeWord(IrCodes.samsung(0x07, 0x10).pattern, 2)) // Samsung Programm -
    }

    @Test
    fun samsungPowerIsKnownCode() {
        val s = IrCodes.samsung(0x07, 0x02)
        assertEquals(4500, s.pattern[0])
        assertEquals(4500, s.pattern[1])
        assertEquals(0xE0E040BFL, decodeWord(s.pattern, 2))
        assertEquals(0xE0E0E01FL, decodeWord(IrCodes.samsung(0x07, 0x07).pattern, 2)) // Lauter
        assertEquals(0xE0E0D02FL, decodeWord(IrCodes.samsung(0x07, 0x0B).pattern, 2)) // Leiser
    }

    @Test
    fun sonyPowerFrames() {
        val s = IrCodes.sirc(1, 0x15)
        assertEquals(40000, s.carrierHz)
        assertEquals(78, s.pattern.size) // 3 Frames x (Start 2 + 12 Bit x 2)
        assertEquals(45000, s.pattern.take(26).sum())
        assertEquals(45000, s.pattern.drop(26).take(26).sum())
        // Befehl 0x15 = 0010101 -> LSB zuerst: 1,0,1,0,1,0,0
        val marks = (0 until 7).map { s.pattern[2 + it * 2] }
        assertEquals(listOf(1200, 600, 1200, 600, 1200, 600, 600), marks)
    }

    @Test
    fun parseHexInputs() {
        assertEquals(0x1F, IrCodes.parseHex("0x1F"))
        assertEquals(0x0B, IrCodes.parseHex(" 0b "))
        assertNull(IrCodes.parseHex(""))
        assertNull(IrCodes.parseHex("xyz"))
        assertNull(IrCodes.parseHex("1FF"))
    }
}
