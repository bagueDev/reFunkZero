package app.funkscan

import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebGuardTest {
    private fun read(s: String) = WebGuard.readRequestLine(s.byteInputStream(Charsets.ISO_8859_1))

    @Test
    fun normalRequest() {
        assertEquals("GET /?t=abc HTTP/1.1", read("GET /?t=abc HTTP/1.1\r\nHost: x\r\nAccept: */*\r\n\r\n"))
        assertEquals("GET / HTTP/1.0", read("GET / HTTP/1.0\n\n"))
    }

    @Test
    fun incompleteOrEmpty() {
        assertNull(read(""))
        assertNull(read("\r\n"))
        assertNull(read("GET / HTTP/1.1\r\nHost: x\r\n"))
    }

    @Test
    fun endlessInputStopsAtLimit() {
        class Endless(val prefix: String) : InputStream() {
            var n = 0
            override fun read(): Int = if (n < prefix.length) prefix[n++].code else { n++; 'A'.code }
        }
        val line = Endless("GET /")
        assertNull(WebGuard.readRequestLine(line))
        assertTrue(line.n <= WebGuard.MAX_LINE + 1)
        val head = Endless("GET / HTTP/1.1\r\nX: ")
        assertNull(WebGuard.readRequestLine(head))
        assertTrue(head.n <= WebGuard.MAX_HEAD + 1)
    }

    @Test
    fun onlyLanInterfaces() {
        for (n in listOf("wlan0", "swlan0", "ap0", "softap0", "eth0")) assertTrue(n, WebGuard.isLanInterface(n))
        for (n in listOf("rmnet0", "rmnet_data1", "ccmni0", "seth_lte0", "tun0", "lo", "p2p0")) assertFalse(n, WebGuard.isLanInterface(n))
    }

    @Test
    fun lockoutCountsDifferentCodes() {
        val l = WebGuard.Lockout(maxWrong = 3, lockMs = 1000)
        repeat(50) { l.wrong("a", "alt", 0); l.wrong("a", "", 0) }
        assertFalse(l.locked("a", 0)) // alter Tab mit demselben Code sperrt nicht
        l.wrong("a", "x1", 0)
        assertFalse(l.locked("a", 0))
        l.wrong("a", "x2", 0)
        assertTrue(l.locked("a", 999))
        assertFalse(l.locked("b", 0))
        assertFalse(l.locked("a", 1000))
    }

    @Test
    fun slotsPerHost() {
        val s = WebGuard.Slots(2)
        assertTrue(s.take("a")); assertTrue(s.take("a")); assertFalse(s.take("a"))
        assertTrue(s.take("b"))
        s.release("a")
        assertTrue(s.take("a"))
    }
}
