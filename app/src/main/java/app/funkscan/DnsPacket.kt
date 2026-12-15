package app.funkscan

/**
 * Reine Paket-Funktionen für den DNS-Log: IPv4/UDP aus dem VPN-Tunnel lesen und verpacken, DNS-Fragen und -Antworten lesen.
 * Keine Android-Klassen, damit alles per Unit-Test prüfbar ist.
 */
object DnsPacket {
    class IpUdp(val src: ByteArray, val dst: ByteArray, val srcPort: Int, val dstPort: Int, val payload: ByteArray)
    class Question(val name: String, val type: Int)
    class Answer(val rcode: Int, val ips: List<String>, val names: List<String> = emptyList())

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun u16(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)

    /** Liest ein IPv4/UDP-Paket. Null bei allem anderen (IPv6, TCP, Fragmente, kaputte Längen). */
    fun parseIpUdp(p: ByteArray, len: Int = p.size): IpUdp? {
        if (len < 28 || len > p.size) return null
        if ((u8(p, 0) shr 4) != 4) return null
        val ihl = (u8(p, 0) and 0x0F) * 4
        if (ihl < 20 || len < ihl + 8) return null
        if (u8(p, 9) != 17) return null
        if ((u16(p, 6) and 0x3FFF) != 0) return null // Fragment
        val end = minOf(u16(p, 2), len)
        if (end < ihl + 8) return null
        val ulen = u16(p, ihl + 4)
        val pend = minOf(ihl + ulen, end)
        if (pend < ihl + 8) return null
        return IpUdp(p.copyOfRange(12, 16), p.copyOfRange(16, 20), u16(p, ihl), u16(p, ihl + 2), p.copyOfRange(ihl + 8, pend))
    }

    fun checksum(b: ByteArray, off: Int, len: Int): Int {
        var sum = 0L
        var i = off
        while (i + 1 < off + len) { sum += u16(b, i); i += 2 }
        if (len % 2 == 1) sum += u8(b, off + len - 1) shl 8
        while (sum shr 16 != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    /** Baut ein IPv4/UDP-Paket (UDP-Prüfsumme 0 = bei IPv4 erlaubt). */
    fun wrapIpUdp(src: ByteArray, dst: ByteArray, sport: Int, dport: Int, payload: ByteArray): ByteArray {
        val total = 28 + payload.size
        val p = ByteArray(total)
        p[0] = 0x45
        p[2] = (total shr 8).toByte(); p[3] = total.toByte()
        p[6] = 0x40 // Don't Fragment
        p[8] = 64
        p[9] = 17
        System.arraycopy(src, 0, p, 12, 4)
        System.arraycopy(dst, 0, p, 16, 4)
        val c = checksum(p, 0, 20)
        p[10] = (c shr 8).toByte(); p[11] = c.toByte()
        p[20] = (sport shr 8).toByte(); p[21] = sport.toByte()
        p[22] = (dport shr 8).toByte(); p[23] = dport.toByte()
        val ul = 8 + payload.size
        p[24] = (ul shr 8).toByte(); p[25] = ul.toByte()
        System.arraycopy(payload, 0, p, 28, payload.size)
        return p
    }

    /** Liest einen (evtl. komprimierten) Namen ab pos. Ergebnis: Name in Kleinbuchstaben und Position hinter dem Namen. */
    private fun readName(d: ByteArray, start: Int): Pair<String, Int>? {
        val sb = StringBuilder()
        var pos = start
        var end = -1
        var jumps = 0
        while (true) {
            if (pos >= d.size) return null
            val l = u8(d, pos)
            when {
                l == 0 -> { if (end < 0) end = pos + 1; break }
                (l and 0xC0) == 0xC0 -> {
                    if (pos + 1 >= d.size || ++jumps > 10) return null
                    if (end < 0) end = pos + 2
                    pos = ((l and 0x3F) shl 8) or u8(d, pos + 1)
                }
                (l and 0xC0) != 0 -> return null
                else -> {
                    if (pos + 1 + l > d.size || sb.length + l > 253) return null
                    if (sb.isNotEmpty()) sb.append('.')
                    for (k in 1..l) sb.append(u8(d, pos + k).toChar().lowercaseChar())
                    pos += 1 + l
                }
            }
        }
        return sb.toString() to end
    }

    /** Erste Frage einer DNS-Anfrage, oder null wenn es keine gültige Anfrage ist. */
    fun parseQuestion(d: ByteArray): Question? {
        if (d.size < 12 || (u8(d, 2) and 0x80) != 0 || u16(d, 4) < 1) return null
        val (name, pos) = readName(d, 12) ?: return null
        if (pos + 4 > d.size) return null
        return Question(name, u16(d, pos))
    }

    /** NXDOMAIN-Antwort („gibt es nicht“) auf eine Anfrage; für gesperrte Domains. */
    fun nxdomain(q: ByteArray): ByteArray? {
        if (q.size < 12) return null
        val (_, pos) = readName(q, 12) ?: return null
        val qend = pos + 4
        if (qend > q.size) return null
        val r = q.copyOfRange(0, qend)
        val flags = 0x8000 or (u16(q, 2) and 0x7900) or 0x0080 or 3 // QR, Opcode+RD der Anfrage, RA, RCODE 3
        r[2] = (flags shr 8).toByte(); r[3] = flags.toByte()
        r[4] = 0; r[5] = 1
        for (i in 6..11) r[i] = 0
        return r
    }
    /** Rückgabecode und Adressen (A, AAAA) einer Antwort. */
    fun parseResponse(d: ByteArray): Answer? {
        if (d.size < 12 || (u8(d, 2) and 0x80) == 0) return null
        val rcode = u8(d, 3) and 0x0F
        var pos = 12
        repeat(u16(d, 4)) {
            val (_, p) = readName(d, pos) ?: return Answer(rcode, emptyList())
            pos = p + 4
        }
        val ips = ArrayList<String>()
        val names = ArrayList<String>()
        repeat(u16(d, 6)) {
            val (_, p) = readName(d, pos) ?: return Answer(rcode, ips, names)
            if (p + 10 > d.size) return Answer(rcode, ips, names)
            val type = u16(d, p)
            val rdlen = u16(d, p + 8)
            val rd = p + 10
            if (rd + rdlen > d.size) return Answer(rcode, ips, names)
            if (type == 1 && rdlen == 4) ips += (0 until 4).joinToString(".") { u8(d, rd + it).toString() }
            if (type == 28 && rdlen == 16) ips += NetParse.compress6(IntArray(8) { u16(d, rd + it * 2) })
            if (type == 12) readName(d, rd)?.let { if (it.first.isNotEmpty() && names.size < 4) names += it.first }
            pos = rd + rdlen
        }
        return Answer(rcode, ips, names)
    }

    /** Rückwärtsabfrage lesbar machen: "104.188.168.192.in-addr.arpa" -> "192.168.188.104" (auch ip6.arpa). Sonst null. */
    fun reverseIp(name: String): String? {
        val n = name.lowercase().trimEnd('.')
        if (n.endsWith(".in-addr.arpa")) {
            val p = n.removeSuffix(".in-addr.arpa").split('.')
            if (p.size != 4 || p.any { it.isEmpty() || it.length > 3 || !it.all { c -> c in '0'..'9' } || it.toInt() > 255 }) return null
            return p.reversed().joinToString(".")
        }
        if (n.endsWith(".ip6.arpa")) {
            val p = n.removeSuffix(".ip6.arpa").split('.')
            if (p.size != 32 || p.any { it.length != 1 || it[0] !in "0123456789abcdef" }) return null
            val r = p.reversed()
            return NetParse.compress6(IntArray(8) { g -> r.subList(g * 4, g * 4 + 4).joinToString("").toInt(16) })
        }
        return null
    }

    fun typeName(t: Int) = when (t) {
        1 -> "A"; 28 -> "AAAA"; 5 -> "CNAME"; 15 -> "MX"; 16 -> "TXT"; 12 -> "PTR"; 33 -> "SRV"; 65 -> "HTTPS"; 2 -> "NS"; 6 -> "SOA"
        else -> "Typ $t"
    }
}
