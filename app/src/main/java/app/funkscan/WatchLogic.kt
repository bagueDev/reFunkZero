package app.funkscan

data class WatchNet(val ssid: String, val bssid: String, val freq: Int, val level: Int, val caps: String)

enum class Sev { OK, INFO, WARN }

data class Finding(val sev: Sev, val bssid: String?, val text: String)

/** Gespeichertes Heimnetz: Name, als eigen bestätigte BSSIDs (klein geschrieben) und schwächste erlaubte Sicherheitsstufe. */
data class WatchConfig(val ssid: String, val trusted: Set<String>, val baselineRank: Int)

/** Reine Auswertung ohne Android-Abhängigkeit. Erkennt nur, was ein normaler WLAN-Scan sehen kann. */
object WatchLogic {
    /** 0 offen, 1 WEP, 2 WPA bzw. WPA/WPA2 gemischt, 3 WPA2 (auch Enterprise, WPA2/WPA3 gemischt), 4 nur WPA3. */
    fun rank(caps: String): Int {
        val c = caps.uppercase()
        if ("WEP" in c) return 1
        val sae = "SAE" in c
        val psk = "PSK" in c
        val wpa2 = "RSN" in c || "WPA2" in c
        val wpa1 = "[WPA-" in c || "[WPA]" in c
        return when {
            sae && !psk -> 4
            wpa2 && wpa1 -> 2
            wpa2 -> 3
            wpa1 -> 2
            else -> 0
        }
    }

    fun rankName(r: Int): String = when (r) {
        0 -> "offen"
        1 -> "WEP"
        2 -> "WPA/gemischt"
        3 -> "WPA2"
        else -> "WPA3"
    }

    private fun norm(s: String) = s.lowercase().filter { !it.isWhitespace() }

    fun evaluate(cfg: WatchConfig, scan: List<WatchNet>): List<Finding> {
        val out = ArrayList<Finding>()
        val home = scan.filter { it.ssid == cfg.ssid }
        if (home.isEmpty()) {
            out += Finding(Sev.INFO, null, "Heimnetz \"${cfg.ssid}\" ist im letzten Scan nicht sichtbar.")
        }
        for (n in home) {
            val key = n.bssid.lowercase()
            val r = rank(n.caps)
            var any = false
            if (key !in cfg.trusted) {
                out += Finding(Sev.WARN, n.bssid, "Unbekannte BSSID für dein Netz (${rankName(r)}). Ist das dein Repeater? Dann antippen und bestätigen.")
                any = true
            } else if (r < cfg.baselineRank) {
                out += Finding(Sev.WARN, n.bssid, "Verschlüsselung schwächer als gespeichert: ${rankName(r)} statt ${rankName(cfg.baselineRank)}.")
                any = true
            }
            if (r <= 1 && key in cfg.trusted) {
                out += Finding(Sev.WARN, n.bssid, "Unsichere Verschlüsselung: ${rankName(r)}.")
                any = true
            }
            if ("WPS" in n.caps.uppercase()) {
                out += Finding(Sev.INFO, n.bssid, "WPS ist aktiv. Am Router ausschalten.")
                any = true
            }
            if ("TKIP" in n.caps.uppercase()) {
                out += Finding(Sev.INFO, n.bssid, "TKIP ist veraltet. Am Router auf AES/CCMP stellen.")
                any = true
            }
            if (!any) out += Finding(Sev.OK, n.bssid, "unauffällig")
        }
        if (cfg.ssid.isNotEmpty()) {
            for (n in scan) {
                if (n.ssid.isNotEmpty() && n.ssid != cfg.ssid && norm(n.ssid) == norm(cfg.ssid)) {
                    out += Finding(Sev.WARN, n.bssid, "Netz mit fast gleichem Namen \"${n.ssid}\": mögliche Nachahmung.")
                }
            }
        }
        return out
    }

    fun worst(f: List<Finding>): Sev = when {
        f.any { it.sev == Sev.WARN } -> Sev.WARN
        f.any { it.sev == Sev.INFO } -> Sev.INFO
        else -> Sev.OK
    }
}
