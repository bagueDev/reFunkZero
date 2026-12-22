package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {
    @Test
    fun formulasBecomeText() {
        assertEquals("'=1+1", Csv.field("=1+1"))
        assertEquals("'@SUM(A1)", Csv.field("@SUM(A1)"))
        assertEquals("'+49", Csv.field("+49"))
        assertEquals("'-2", Csv.field("-2"))
        assertEquals(" '=1", Csv.field(" =1"))
        assertEquals("\"\"\"'=1\"", Csv.field("\"=1"))
    }

    @Test
    fun formulaBehindSeparator() { // Excel auf Deutsch trennt am Semikolon
        assertEquals("\"Netz;'=1+1\"", Csv.field("Netz;=1+1"))
        assertEquals("\"Netz,'=1+1\"", Csv.field("Netz,=1+1"))
        assertEquals("\"a\n'=1\"", Csv.field("a\n=1"))
    }

    @Test
    fun normalNamesUnchanged() {
        assertEquals("", Csv.field(""))
        for (n in listOf("FRITZ-Box 7590", "Gast+WLAN", "a=b", "wpa2-psk", "mail@home")) assertEquals(n, Csv.field(n))
        assertEquals("\"a,b\"", Csv.field("a,b"))
        assertEquals("\"sag \"\"hi\"\"\"", Csv.field("sag \"hi\""))
    }
}
