package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetParseTest {
    @Test
    fun ipv4() {
        assertEquals("127.0.0.1", NetParse.hexToIp("0100007F"))
        assertEquals("192.168.1.20", NetParse.hexToIp("1401A8C0"))
        assertEquals("8.8.8.8", NetParse.hexToIp("08080808"))
    }

    @Test
    fun ipv6AndMapped() {
        assertEquals("127.0.0.1", NetParse.hexToIp("0000000000000000FFFF00000100007F"))
        assertEquals("2001:4860:4840:400::", NetParse.hexToIp("60480120000440480000000000000000"))
        assertEquals("::1", NetParse.hexToIp("00000000000000000000000001000000"))
        assertEquals("::", NetParse.hexToIp("00000000000000000000000000000000"))
    }

    @Test
    fun invalidHex() {
        assertNull(NetParse.hexToIp("xyz"))
        assertNull(NetParse.hexToIp("0100"))
    }

    @Test
    fun parseLines() {
        val tcp6 = "   0: EF00032000382AA776BF1D79C3FE1980:8B09 60480120000440480000000000000000:01BB 01 00000000:00000039 00:00000000 00000000 10014        0 135497 1 00"
        val c = NetParse.parseLine("TCP", tcp6)!!
        assertEquals("2001:4860:4840:400::", c.remoteIp)
        assertEquals(443, c.remotePort)
        assertEquals(10014, c.uid)
        assertEquals(1, c.state)
        assertTrue(NetParse.isActive(c))
        assertEquals("verbunden", NetParse.stateName("TCP", c.state))
        val v4 = "   1: 1401A8C0:C350 08080808:0035 06 00000000:00000000 00:00000000 00000000 1000 0 99 1 00"
        val d = NetParse.parseLine("TCP", v4)!!
        assertEquals("8.8.8.8", d.remoteIp)
        assertEquals(53, d.remotePort)
        assertFalse(NetParse.isActive(d))   // TIME_WAIT
        assertNull(NetParse.parseLine("TCP", "  sl  local_address rem_address"))
    }

    @Test
    fun tableSkipsHeader() {
        val text = "  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode\n" +
            "   0: 0100007F:1F90 00000000:0000 0A 00000000:00000000 00:00000000 00000000 10050 0 1 1 00\n"
        val rows = NetParse.parseTable("TCP", text)
        assertEquals(1, rows.size)
        assertFalse(NetParse.hasRemote(rows[0]))   // Hörsocket ohne Gegenstelle
        assertEquals("hört zu", NetParse.stateName("TCP", rows[0].state))
    }

    @Test
    fun classify() {
        assertTrue(NetParse.isPrivate("192.168.178.1"))
        assertTrue(NetParse.isPrivate("172.20.1.1"))
        assertFalse(NetParse.isPrivate("172.32.1.1"))
        assertFalse(NetParse.isPrivate("8.8.8.8"))
        assertTrue(NetParse.isLoopback("127.0.0.1"))
        assertTrue(NetParse.isLoopback("::1"))
    }
}
