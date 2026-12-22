package app.funkscan

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class QrCodeTest {
    @Test fun sizeAndFinder() {
        val m = QrCode.encode("http://192.168.188.86:8080/?t=4cmj4ddm")!!
        assertEquals(m.size, m[0].size)
        assertEquals(29, m.size) // Version 3
        // Suchmuster links oben: Rand dunkel, innen 1 Modul hell, Kern dunkel
        assertTrue(m[0][0] && m[0][6] && m[6][0] && m[6][6])
        assertFalse(m[1][1])
        assertTrue(m[3][3])
    }

    @Test fun tooLongReturnsNull() {
        assertNull(QrCode.encode("x".repeat(200)))
    }

    /** Schreibt Beispielmatrizen für einen Decoder-Test außerhalb der JVM (siehe build/qr). */
    @Test fun dumpSamples() {
        val dir = File("build/qr"); dir.mkdirs()
        val samples = listOf(
            VCard.build("Jörg Müller", "+4930123456", "joerg@example.org", "example.org", "Löt, Funk"), "a", "http://192.168.188.86:8080/?t=4cmj4ddm", "http://10.0.0.5:8081/?t=abcdefgh",
            "x".repeat(60), "Ümläut ß", "y".repeat(120), "z".repeat(170),
            (0 until 140).map { "abcdefghijklmnopqrstuvwxyz0123456789"[(it * 7 + it / 5) % 36] }.joinToString(""),
            (0 until 175).map { "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"[(it * 11 + it / 3) % 36] }.joinToString(""),
            (0 until 100).map { "abcdefghijklmnopqrstuvwxyz0123456789"[(it * 5 + it / 7) % 36] }.joinToString("")
        )
        samples.forEachIndexed { i, s ->
            val m = QrCode.encode(s)!!
            File(dir, "s$i.txt").writeText(s + "\n" + m.joinToString("\n") { r -> r.joinToString("") { if (it) "1" else "0" } })
        }
    }
}
