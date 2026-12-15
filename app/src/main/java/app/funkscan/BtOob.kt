package app.funkscan

import java.util.Locale

/** Dekodierte Bluetooth-Handover-Daten (MIME application/vnd.bluetooth.ep.oob). */
data class BtOob(val mac: String, val name: String?, val cod: Int?, val uuids: List<Int>) {

    fun deviceClass(): String? {
        val c = cod ?: return null
        val major = (c shr 8) and 0x1F
        val minor = (c shr 2) and 0x3F
        val majorName = when (major) {
            1 -> "Computer"
            2 -> "Telefon"
            3 -> "Netzwerk"
            4 -> "Audio/Video"
            5 -> "Eingabegerät"
            6 -> "Bildgerät"
            7 -> "Wearable"
            else -> "Klasse $major"
        }
        val minorName = if (major == 4) when (minor) {
            1 -> "Headset"
            2 -> "Freisprecheinrichtung"
            4 -> "Mikrofon"
            5 -> "Lautsprecher"
            6 -> "Kopfhörer"
            7 -> "Tragbares Audiogerät"
            8 -> "Autoradio"
            10 -> "HiFi-Anlage"
            else -> null
        } else null
        return if (minorName != null) "$majorName, $minorName" else majorName
    }

    fun lines(): List<String> {
        val out = ArrayList<String>()
        out += "MAC:      $mac"
        name?.let { out += "Name:     $it" }
        deviceClass()?.let { out += String.format(Locale.US, "Klasse:   %s (0x%06X)", it, cod) }
        if (uuids.isNotEmpty()) out += "Profile:  " + uuids.joinToString(", ") { uuidName(it) }
        return out
    }

    private fun uuidName(u: Int): String {
        val n = when (u) {
            0x1101 -> "SPP"
            0x1108 -> "Headset"
            0x110A -> "A2DP-Source"
            0x110B -> "A2DP-Sink"
            0x110C -> "AVRCP-Target"
            0x110D -> "A2DP"
            0x110E -> "AVRCP"
            0x111E -> "Freisprechen"
            else -> null
        }
        val hex = String.format(Locale.US, "%04X", u)
        return if (n != null) "$n ($hex)" else hex
    }
}

object BtOobParser {
    /**
     * Payload: 2 Byte Länge (LE), 6 Byte BD_ADDR (LE), danach EIR-Strukturen [Länge][Typ][Daten].
     * Abgeschnittene Daten werden toleriert.
     */
    fun parse(p: ByteArray): BtOob? {
        if (p.size < 8) return null
        val mac = (7 downTo 2).joinToString(":") { String.format(Locale.US, "%02X", p[it].toInt() and 0xFF) }
        var name: String? = null
        var cod: Int? = null
        val uuids = ArrayList<Int>()
        var i = 8
        while (i < p.size) {
            val l = p[i].toInt() and 0xFF
            if (l == 0 || i + 1 >= p.size) break
            val type = p[i + 1].toInt() and 0xFF
            val start = i + 2
            val end = minOf(i + 1 + l, p.size)
            when (type) {
                0x08, 0x09 -> name = String(p, start, end - start, Charsets.UTF_8).trimEnd('\u0000')
                0x0D -> if (end - start >= 3) {
                    cod = (p[start].toInt() and 0xFF) or ((p[start + 1].toInt() and 0xFF) shl 8) or
                        ((p[start + 2].toInt() and 0xFF) shl 16)
                }
                0x02, 0x03 -> {
                    var k = start
                    while (k + 1 < end) {
                        uuids += (p[k].toInt() and 0xFF) or ((p[k + 1].toInt() and 0xFF) shl 8)
                        k += 2
                    }
                }
            }
            i += l + 1
        }
        return BtOob(mac, name, cod, uuids)
    }
}
