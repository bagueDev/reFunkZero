package app.funkscan

import android.content.Context

/** Eine DNS-Frage eines Programms auf diesem Handy (nur Name, Typ, Ergebnis; keine Inhalte). */
data class DnsObs(val time: Long, val name: String, val type: Int, val blocked: Boolean, val rcode: Int, val ips: List<String>, val names: List<String> = emptyList())

/** Log der DNS-Fragen im Speicher dieser App. Zugriff aus VPN-Threads und Oberfläche, daher gesperrt. */
object DnsLog {
    private const val MAX = 5000
    private val lock = Any()
    private val items = ArrayDeque<DnsObs>()
    private val ipNames = HashMap<String, String>()

    fun add(o: DnsObs) = synchronized(lock) {
        if (items.size >= MAX) items.removeFirst()
        items.addLast(o)
        if (!o.blocked && o.rcode == 0) {
            if (ipNames.size > 4000) ipNames.clear()
            for (ip in o.ips) ipNames[ip] = o.name
            // Rückwärtsabfrage: der Name aus der Antwort gehört zur angefragten Adresse
            val rev = DnsPacket.reverseIp(o.name)
            if (rev != null && o.names.isNotEmpty()) ipNames[rev] = o.names[0]
        }
    }

    fun snapshot(): List<DnsObs> = synchronized(lock) { ArrayList(items) }

    /** Name, nach dem dieses Gerät zuletzt gefragt hat, bevor es sich mit dieser IP verbunden hat (ohne Rückwärtsabfrage). */
    fun nameFor(ip: String): String? = synchronized(lock) { ipNames[ip] }

    fun size() = synchronized(lock) { items.size }

    fun clear() = synchronized(lock) { items.clear(); ipNames.clear() }
}

/** Kleine Sperrliste (Werbung und Tracking), standardmäßig AUS. Eigene Einträge und Freigaben werden gespeichert. */
object Blocklist {
    val DEFAULTS = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com", "adservice.google.com",
        "app-measurement.com", "scorecardresearch.com", "adnxs.com", "criteo.com", "taboola.com", "outbrain.com",
        "moatads.com", "adcolony.com", "applovin.com", "unityads.unity3d.com", "ads.mopub.com"
    )

    private val lock = Any()
    @Volatile var enabled = false
        private set
    private val extra = HashSet<String>()
    private val allow = HashSet<String>()
    private var prefsCtx: Context? = null

    /** Name oder eine seiner Oberdomains steht in der Menge. */
    fun hit(name: String, set: Set<String>): Boolean {
        var n = name
        while (true) {
            if (n in set) return true
            val i = n.indexOf('.')
            if (i < 0) return false
            n = n.substring(i + 1)
        }
    }

    fun init(ctx: Context) = synchronized(lock) {
        if (prefsCtx != null) return@synchronized
        prefsCtx = ctx.applicationContext
        val p = ctx.applicationContext.getSharedPreferences("dns", Context.MODE_PRIVATE)
        enabled = p.getBoolean("block", false)
        extra += p.getStringSet("extra", emptySet()) ?: emptySet()
        allow += p.getStringSet("allow", emptySet()) ?: emptySet()
    }

    private fun save() {
        prefsCtx?.getSharedPreferences("dns", Context.MODE_PRIVATE)?.edit()
            ?.putBoolean("block", enabled)?.putStringSet("extra", HashSet(extra))?.putStringSet("allow", HashSet(allow))?.apply()
    }

    fun setEnabled(on: Boolean) = synchronized(lock) { enabled = on; save() }

    /** Steht die Domain auf der Liste (Standard oder eigene), unabhängig davon, ob das Sperren an ist? */
    fun listed(name: String): Boolean = synchronized(lock) {
        !hit(name, allow) && (hit(name, DEFAULTS) || hit(name, extra))
    }

    fun blocks(name: String): Boolean = enabled && listed(name)

    /** Tippen auf eine Domain: ist sie gelistet, wird sie freigegeben, sonst gesperrt. Ergebnis: jetzt gelistet? */
    fun toggle(name: String): Boolean = synchronized(lock) {
        val nowListed = !hit(name, allow) && (hit(name, DEFAULTS) || hit(name, extra))
        if (nowListed) { extra.remove(name); allow.add(name) } else { allow.remove(name); extra.add(name) }
        save()
        !nowListed
    }
}
