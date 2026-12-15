package app.funkscan

/** Eine Zeile aus /proc/net/tcp, tcp6, udp oder udp6. Nur Lesen, keine Verbindung wird aufgebaut oder verändert. */
data class Conn(
    val proto: String,       // "TCP" oder "UDP"
    val localIp: String,
    val localPort: Int,
    val remoteIp: String,
    val remotePort: Int,
    val state: Int,          // Linux-TCP-Zustand (0x01 = ESTABLISHED, …)
    val uid: Int
)

object NetParse {
    private val hexRe = Regex("^[0-9A-Fa-f]+$")

    /** Wandelt die Hexschreibweise aus /proc/net (je 32-Bit-Wort little-endian) in Text um. Null bei Fehlern. */
    fun hexToIp(hex: String): String? {
        if (!hexRe.matches(hex)) return null
        return when (hex.length) {
            8 -> bytesOf(hex)?.let { b -> b.joinToString(".") { (it.toInt() and 0xFF).toString() } }
            32 -> {
                val b = bytesOf(hex) ?: return null
                val mapped = (0 until 10).all { b[it].toInt() == 0 } && (b[10].toInt() and 0xFF) == 0xFF && (b[11].toInt() and 0xFF) == 0xFF
                if (mapped) (12 until 16).joinToString(".") { (b[it].toInt() and 0xFF).toString() }
                else compress6(IntArray(8) { ((b[it * 2].toInt() and 0xFF) shl 8) or (b[it * 2 + 1].toInt() and 0xFF) })
            }
            else -> null
        }
    }

    /** Bytes in Netzwerkreihenfolge: je 4-Byte-Wort umgekehrt. */
    private fun bytesOf(hex: String): ByteArray? {
        val out = ByteArray(hex.length / 2)
        for (w in 0 until hex.length / 8) {
            for (i in 0 until 4) {
                val src = w * 8 + (3 - i) * 2
                out[w * 4 + i] = hex.substring(src, src + 2).toInt(16).toByte()
            }
        }
        return out
    }

    fun compress6(g: IntArray): String {
        var bestStart = -1
        var bestLen = 0
        var i = 0
        while (i < 8) {
            if (g[i] == 0) {
                var j = i
                while (j < 8 && g[j] == 0) j++
                if (j - i > bestLen) { bestStart = i; bestLen = j - i }
                i = j
            } else i++
        }
        if (bestLen < 2) return g.joinToString(":") { Integer.toHexString(it) }
        val left = g.take(bestStart).joinToString(":") { Integer.toHexString(it) }
        val right = g.drop(bestStart + bestLen).joinToString(":") { Integer.toHexString(it) }
        return "$left::$right"
    }

    fun parseLine(proto: String, line: String): Conn? {
        val f = line.trim().split(Regex("\\s+"))
        if (f.size < 8 || !f[0].endsWith(":")) return null
        val (lip, lport) = f[1].split(":").let { if (it.size == 2) it[0] to it[1] else return null }
        val (rip, rport) = f[2].split(":").let { if (it.size == 2) it[0] to it[1] else return null }
        val state = f[3].toIntOrNull(16) ?: return null
        val uid = f[7].toIntOrNull() ?: return null
        val li = hexToIp(lip) ?: return null
        val ri = hexToIp(rip) ?: return null
        val lp = lport.toIntOrNull(16) ?: return null
        val rp = rport.toIntOrNull(16) ?: return null
        return Conn(proto, li, lp, ri, rp, state, uid)
    }

    fun parseTable(proto: String, text: String): List<Conn> =
        text.lineSequence().drop(1).mapNotNull { parseLine(proto, it) }.toList()

    fun isLoopback(ip: String) = ip.startsWith("127.") || ip == "::1"
    fun isUnspecified(ip: String) = ip == "0.0.0.0" || ip == "::"
    fun isPrivate(ip: String): Boolean =
        ip.startsWith("10.") || ip.startsWith("192.168.") || Regex("^172\\.(1[6-9]|2\\d|3[01])\\..*").matches(ip) ||
            ip.startsWith("169.254.") || ip.startsWith("fe80:") || ip.startsWith("fc") || ip.startsWith("fd")

    fun stateName(proto: String, state: Int): String = if (proto == "UDP") "UDP" else when (state) {
        0x01 -> "verbunden"
        0x02 -> "baut auf"
        0x03 -> "baut auf"
        0x04, 0x05, 0x09, 0x0B -> "wird beendet"
        0x06 -> "beendet (wartet)"
        0x07 -> "geschlossen"
        0x08 -> "Gegenstelle schließt"
        0x0A -> "hört zu"
        else -> "Zustand $state"
    }

    /** Aktive Verbindung: verbunden oder im Aufbau (TCP) bzw. UDP-Socket mit festem Ziel. */
    fun isActive(c: Conn): Boolean = c.proto == "UDP" || c.state == 0x01 || c.state == 0x02 || c.state == 0x03

    /** Ziel sinnvoll anzeigbar: nicht leer, nicht Loopback. */
    fun hasRemote(c: Conn): Boolean = !isUnspecified(c.remoteIp) && !isLoopback(c.remoteIp) && c.remotePort != 0
}
