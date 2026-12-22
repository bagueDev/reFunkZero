package app.funkscan

import java.io.InputStream

/** Schutzregeln der Web-Ansicht ohne Android-Klassen, damit alles per Unit-Test prüfbar ist. */
object WebGuard {
    const val MAX_LINE = 2048
    const val MAX_HEAD = 16384

    /**
     * Liest den Kopf einer HTTP-Anfrage und gibt die erste Zeile zurück. Null, sobald die erste Zeile oder der ganze Kopf
     * zu lang ist oder die Verbindung vorher endet. Es wird nie mehr als [MAX_HEAD] gelesen und nie mehr als [MAX_LINE] gemerkt.
     */
    fun readRequestLine(input: InputStream): String? {
        val first = StringBuilder()
        var inFirst = true
        var lineLen = 0
        var total = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (++total > MAX_HEAD) return null
            when (b) {
                '\r'.code -> {}
                '\n'.code -> {
                    if (lineLen == 0) return if (inFirst) null else first.toString()
                    inFirst = false
                    lineLen = 0
                }
                else -> {
                    lineLen++
                    if (inFirst) {
                        if (lineLen > MAX_LINE) return null
                        first.append(b.toChar())
                    }
                }
            }
        }
    }

    /** Nur WLAN, Hotspot und Netzwerkkabel, nicht Mobilfunk (rmnet, ccmni, …) und nicht VPN (tun). */
    fun isLanInterface(name: String): Boolean =
        listOf("wlan", "swlan", "wifi", "ap", "softap", "eth").any { name.startsWith(it) }

    /**
     * Sperrt eine Adresse für [lockMs], wenn sie [maxWrong] verschiedene falsche Codes probiert hat. Derselbe falsche Code
     * zählt nur einmal: sonst würde ein alter Browser-Tab mit abgelaufenem Code den eigenen Computer aussperren.
     */
    class Lockout(private val maxWrong: Int = 10, private val lockMs: Long = 60_000, private val maxHosts: Int = 256) {
        private class Entry { val wrong = HashSet<String>(); var until = 0L }
        private val hosts = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > maxHosts
        }

        @Synchronized fun locked(host: String, now: Long): Boolean = (hosts[host]?.until ?: 0L) > now

        @Synchronized fun wrong(host: String, code: String, now: Long) {
            if (code.isEmpty()) return // z. B. favicon.ico, kein Rateversuch
            val e = hosts.getOrPut(host) { Entry() }
            e.wrong += code.take(16)
            if (e.wrong.size >= maxWrong) { e.until = now + lockMs; e.wrong.clear() }
        }

        @Synchronized fun clear() = hosts.clear()
    }

    /** Höchstens [perHost] gleichzeitige Verbindungen je Adresse, damit ein Gerät nicht alle Plätze belegt. */
    class Slots(private val perHost: Int) {
        private val used = HashMap<String, Int>()
        @Synchronized fun take(host: String): Boolean {
            val n = used[host] ?: 0
            if (n >= perHost) return false
            used[host] = n + 1
            return true
        }
        @Synchronized fun release(host: String) {
            val n = (used[host] ?: return) - 1
            if (n <= 0) used.remove(host) else used[host] = n
        }
    }
}
