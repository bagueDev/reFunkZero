package app.funkscan

import org.junit.Assert.*
import org.junit.Test

class DnsPacketTest {
    private fun name(vararg labels: String): ByteArray =
        labels.flatMap { l -> listOf(l.length.toByte()) + l.toByteArray().toList() }.toByteArray() + byteArrayOf(0)

    private fun query(id: Int, type: Int, vararg labels: String): ByteArray =
        byteArrayOf((id shr 8).toByte(), id.toByte(), 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) +
            name(*labels) + byteArrayOf((type shr 8).toByte(), type.toByte(), 0, 1)

    @Test fun parsesQuestion() {
        val q = DnsPacket.parseQuestion(query(0x1234, 1, "Example", "COM"))!!
        assertEquals("example.com", q.name)
        assertEquals(1, q.type)
    }

    @Test fun rejectsGarbageAndResponses() {
        assertNull(DnsPacket.parseQuestion(ByteArray(5)))
        val resp = query(1, 1, "a", "de").also { it[2] = 0x81.toByte() }
        assertNull(DnsPacket.parseQuestion(resp))
        // Zeiger-Schleife darf nicht hängen
        val loop = byteArrayOf(0, 1, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0xC0.toByte(), 12, 0, 1, 0, 1)
        assertNull(DnsPacket.parseQuestion(loop))
        // Label länger als Paket
        assertNull(DnsPacket.parseQuestion(byteArrayOf(0, 1, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 60, 65, 66)))
    }

    @Test fun nxdomainKeepsIdAndQuestion() {
        val q = query(0xBEEF, 28, "ads", "doubleclick", "net")
        val r = DnsPacket.nxdomain(q)!!
        assertEquals(0xBE, r[0].toInt() and 0xFF); assertEquals(0xEF, r[1].toInt() and 0xFF)
        assertTrue((r[2].toInt() and 0x80) != 0)         // Antwort
        assertEquals(3, r[3].toInt() and 0x0F)            // NXDOMAIN
        assertEquals(0, (r[6].toInt() shl 8) or r[7].toInt()) // keine Antworten
        val a = DnsPacket.parseResponse(r)!!
        assertEquals(3, a.rcode)
        assertTrue(a.ips.isEmpty())
        assertEquals(q.size, r.size)
    }

    @Test fun parsesAnswersWithCompression() {
        val q = query(7, 1, "example", "com")
        // Antwort: Header mit 1 Antwort, Frage, dann Name als Zeiger auf Offset 12, A 93.184.216.34
        val h = q.copyOf(); h[2] = 0x81.toByte(); h[3] = 0x80.toByte(); h[7] = 1
        val ans = byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 93, 184.toByte(), 216.toByte(), 34)
        val r = DnsPacket.parseResponse(h + ans)!!
        assertEquals(0, r.rcode)
        assertEquals(listOf("93.184.216.34"), r.ips)
    }

    @Test fun parsesAaaaInSameFormatAsNetParse() {
        val q = query(7, 28, "example", "com")
        val h = q.copyOf(); h[2] = 0x81.toByte(); h[3] = 0x80.toByte(); h[7] = 1
        val ip = byteArrayOf(0x20, 0x01, 0x48, 0x60, 0x48, 0x40, 0x04, 0x00, 0, 0, 0, 0, 0, 0, 0, 0)
        val ans = byteArrayOf(0xC0.toByte(), 12, 0, 28, 0, 1, 0, 0, 0, 60, 0, 16) + ip
        val r = DnsPacket.parseResponse(h + ans)!!
        assertEquals(listOf("2001:4860:4840:400::"), r.ips) // wie in den Verbindungslisten
    }

    @Test fun ipUdpRoundTripAndChecksum() {
        val payload = query(9, 1, "a", "b")
        val src = byteArrayOf(10, 111, 34.toByte(), 2); val dst = byteArrayOf(10, 111, 34.toByte(), 1)
        val pkt = DnsPacket.wrapIpUdp(src, dst, 53, 40000, payload)
        assertEquals(0, DnsPacket.checksum(pkt, 0, 20)) // gültige Kopfprüfsumme ergibt 0
        val back = DnsPacket.parseIpUdp(pkt)!!
        assertEquals(53, back.srcPort); assertEquals(40000, back.dstPort)
        assertArrayEquals(payload, back.payload)
        assertArrayEquals(src, back.src)
    }

    @Test fun parsesPtrAnswerName() {
        val q = query(5, 12, "1", "188", "168", "192", "in-addr", "arpa")
        val h = q.copyOf(); h[2] = 0x81.toByte(); h[3] = 0x80.toByte(); h[7] = 1
        val rdata = name("fritz", "box")
        val ans = byteArrayOf(0xC0.toByte(), 12, 0, 12, 0, 1, 0, 0, 0, 60, 0, rdata.size.toByte()) + rdata
        val r = DnsPacket.parseResponse(h + ans)!!
        assertEquals(listOf("fritz.box"), r.names)
        assertTrue(r.ips.isEmpty())
    }

    @Test fun ptrAnswerWithCompressedTarget() {
        val q = query(5, 12, "1", "188", "168", "192", "in-addr", "arpa")
        val h = q.copyOf(); h[2] = 0x81.toByte(); h[3] = 0x80.toByte(); h[7] = 1
        // Ziel: "host" + Zeiger auf "in-addr.arpa" der Frage (Offset 12 + 2 + 4 + 4 + 4 = 26)
        val rdata = byteArrayOf(4, 'h'.code.toByte(), 'o'.code.toByte(), 's'.code.toByte(), 't'.code.toByte(), 0xC0.toByte(), 26)
        val ans = byteArrayOf(0xC0.toByte(), 12, 0, 12, 0, 1, 0, 0, 0, 60, 0, rdata.size.toByte()) + rdata
        assertEquals(listOf("host.in-addr.arpa"), DnsPacket.parseResponse(h + ans)!!.names)
    }

    @Test fun reverseNamesBecomeAddresses() {
        assertEquals("192.168.188.104", DnsPacket.reverseIp("104.188.168.192.in-addr.arpa"))
        assertEquals("192.168.188.1", DnsPacket.reverseIp("1.188.168.192.IN-ADDR.ARPA."))
        assertNull(DnsPacket.reverseIp("300.1.1.1.in-addr.arpa"))
        assertNull(DnsPacket.reverseIp("1.1.1.in-addr.arpa"))
        assertNull(DnsPacket.reverseIp("example.com"))
        val v6 = "1.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.8.b.d.0.1.0.0.2.ip6.arpa"
        assertEquals("2001:db8::1", DnsPacket.reverseIp(v6))
        assertNull(DnsPacket.reverseIp("g.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.8.b.d.0.1.0.0.2.ip6.arpa"))
    }

    @Test fun ignoresNonUdpAndFragments() {
        val pkt = DnsPacket.wrapIpUdp(ByteArray(4), ByteArray(4), 1, 2, ByteArray(4))
        val tcp = pkt.copyOf(); tcp[9] = 6
        assertNull(DnsPacket.parseIpUdp(tcp))
        val frag = pkt.copyOf(); frag[6] = 0x20
        assertNull(DnsPacket.parseIpUdp(frag))
        val v6 = pkt.copyOf(); v6[0] = 0x60
        assertNull(DnsPacket.parseIpUdp(v6))
        assertNull(DnsPacket.parseIpUdp(ByteArray(10)))
    }
}
