package app.funkscan

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Netz-Tab, Stufe 1: zeigt rein lesend, welche Apps dieses Handy gerade mit welchen Zielen verbinden
 * (aus /proc/net/tcp, tcp6, udp, udp6). Es werden weder Pakete mitgeschnitten noch Verbindungen verändert.
 * Auf Android 10 und neuer sind die Tabellen für Apps gesperrt, dann bleibt die Liste leer.
 */
class NetTab(private val act: Activity) : Tab {
    companion object { const val REQ_VPN = 77 }
    override val title = "Netz"

    private data class Row(val title: String, val line2: String, val line3: String, val color: Int, val dns: String? = null)
    private class Seen(val time: Long, val app: String, val conn: Conn)

    private val handler = Handler(Looper.getMainLooper())
    private val pm = act.packageManager
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.GERMANY)
    private val prefs = act.getSharedPreferences("net", Context.MODE_PRIVATE)

    private var mode = 0                  // 0 Jetzt, 1 Pro App, 2 Log
    private var resolveNames = false      // Rückwärtsabfrage der IPs (sendet die IPs an den DNS-Server)
    private var showEnded = false
    private var showLocal = false         // Ziele im eigenen Netz (192.168.x.x usw.)
    private var running = false
    private var unreadable = false

    private val appNames = HashMap<Int, String>()
    private val hostNames = ConcurrentHashMap<String, String>()
    private val pending: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val resolver = Executors.newFixedThreadPool(2) { r -> Thread(r).apply { isDaemon = true } }

    private val seenKeys = HashSet<String>()
    private val seenLog = ArrayList<Seen>()

    // ---- Oberfläche ----
    private val status = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(4))
    }
    private val modeButtons = ArrayList<TextView>()
    private val modeBar = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        listOf("Jetzt", "Pro App", "Log", "DNS").forEachIndexed { i, t ->
            val b = TextView(act).apply {
                text = t
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, act.dp(8), 0, act.dp(8))
                setOnClickListener { setMode(i) }
            }
            modeButtons += b
            addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }
    /** Schalterbeschriftung: mit Haken = an. */
    private fun flag(name: String, on: Boolean) = if (on) "✓ $name" else name

    private val namesBtn = Button(act).apply {
        text = "Namen"
        setOnClickListener {
            resolveNames = !resolveNames
            text = flag("Namen", resolveNames)
            if (resolveNames) Toast.makeText(act, "Die Ziel-IPs werden bei deinem DNS-Server nach Namen gefragt.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }
    private val endedBtn = Button(act).apply {
        text = "Beendete"
        setOnClickListener { showEnded = !showEnded; text = flag("Beendete", showEnded); refresh() }
    }
    private val localBtn = Button(act).apply {
        text = "Heimnetz"
        setOnClickListener { showLocal = !showLocal; text = flag("Heimnetz", showLocal); refresh() }
    }
    private val exportBtn = Button(act).apply {
        text = flag("Export", LogStore.netExport)
        setOnClickListener {
            LogStore.netExport = !LogStore.netExport
            text = flag("Export", LogStore.netExport)
            Toast.makeText(
                act,
                if (LogStore.netExport) "Das Netz-Log kommt in den Export (Datei netz_….csv)." else "Das Netz-Log bleibt aus dem Export.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    private val buttons = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        for (b in listOf(namesBtn, endedBtn, localBtn, exportBtn)) {
            b.isAllCaps = false
            b.textSize = 13f
            addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }
    private val vpnBtn = Button(act).apply {
        isAllCaps = false; textSize = 13f
        setOnClickListener { toggleVpn() }
    }
    private val blockBtn = Button(act).apply {
        isAllCaps = false; textSize = 13f
        setOnClickListener {
            Blocklist.init(act)
            Blocklist.setEnabled(!Blocklist.enabled)
            if (Blocklist.enabled) Toast.makeText(act, "Gesperrt wird nur, solange der DNS-Log läuft. Antippen eines Eintrags sperrt oder gibt frei.", Toast.LENGTH_LONG).show()
            refresh()
        }
    }
    private val dnsRow = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        visibility = View.GONE
        addView(vpnBtn, LinearLayout.LayoutParams(0, -2, 2f))
        addView(blockBtn, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private val adapter = RowAdapter<Row>(act) { r, t1, t2, t3 ->
        t1.text = r.title
        t2.text = r.line2
        t3.text = r.line3
        t3.setTextColor(r.color)
    }
    private val list = ListView(act).apply {
        adapter = this@NetTab.adapter
        setOnItemClickListener { _, _, pos, _ ->
            val name = this@NetTab.adapter.items.getOrNull(pos)?.dns ?: return@setOnItemClickListener
            Blocklist.init(act)
            val listed = Blocklist.toggle(name)
            Toast.makeText(
                act,
                if (listed) "$name steht jetzt auf der Sperrliste" + (if (!Blocklist.enabled) " (Sperren ist aus)" else "") else "$name ist freigegeben",
                Toast.LENGTH_SHORT
            ).show()
            refresh()
        }
    }
    private var landSet: Boolean? = null

    override val view: View = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(status)
        addView(modeBar)
        addView(buttons)
        addView(dnsRow)
        addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val land = (r - l) > (b - t)
            if (land != landSet) { landSet = land; status.setLandscapeCollapse(land) }
        }
    }

    init { setMode(0) }

    private fun setMode(m: Int) {
        mode = m
        modeButtons.forEachIndexed { i, b ->
            b.setBackgroundColor(if (i == m) Color.rgb(0x00, 0x69, 0x5C) else Pal.btnOff)
            b.setTextColor(if (i == m) Color.WHITE else Pal.sub)
        }
        dnsRow.visibility = if (m == 3) View.VISIBLE else View.GONE
        for (b in listOf(namesBtn, endedBtn, localBtn)) b.visibility = if (m == 3) View.GONE else View.VISIBLE
        refresh()
    }

    fun clearLog() {
        DnsLog.clear()
        seenKeys.clear()
        seenLog.clear()
        refresh()
    }

    override fun setActive(resumed: Boolean, selected: Boolean) {
        val want = resumed && selected
        if (want && !running) { running = true; handler.post(tick) }
        if (!want && running) { running = false; handler.removeCallbacks(tick) }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            refresh()
            handler.postDelayed(this, 2000)
        }
    }

    // ---- Daten ----
    private fun readTables(): List<Conn> {
        val out = ArrayList<Conn>()
        var ok = false
        for ((proto, path) in listOf("TCP" to "/proc/net/tcp", "TCP" to "/proc/net/tcp6", "UDP" to "/proc/net/udp", "UDP" to "/proc/net/udp6")) {
            try {
                out += NetParse.parseTable(proto, File(path).readText())
                ok = true
            } catch (_: Exception) {
            }
        }
        unreadable = !ok
        return out
    }

    private fun appName(uid: Int): String = appNames.getOrPut(uid) {
        when {
            uid == act.applicationInfo.uid -> "reFunkZero (diese App)"
            uid == 0 -> "System (root)"
            uid == 1000 -> "Android-System"
            uid == 1001 -> "Telefonie"
            uid == 1002 -> "Bluetooth"
            uid == 1010 -> "WLAN-Dienst"
            uid == 1021 -> "GPS-Dienst"
            uid < 10000 -> "Systemdienst (UID $uid)"
            else -> try {
                val pkgs = pm.getPackagesForUid(uid)
                val first = pkgs?.firstOrNull()
                if (first == null) "UID $uid" else {
                    val label = pm.getApplicationLabel(pm.getApplicationInfo(first, 0)).toString()
                    if (pkgs.size > 1) "$label (+${pkgs.size - 1})" else label
                }
            } catch (_: Exception) {
                "UID $uid"
            }
        }
    }

    private fun hostOf(ip: String): String? {
        if (!resolveNames) return null
        hostNames[ip]?.let { return it }
        if (pending.add(ip)) {
            resolver.execute {
                val name = try {
                    val n = InetAddress.getByName(ip).hostName
                    if (n == ip) "" else n
                } catch (_: Exception) {
                    ""
                }
                hostNames[ip] = name
                pending.remove(ip)
                handler.post { if (running) refresh() }
            }
        }
        return null
    }

    private fun target(c: Conn): String {
        val h = (DnsLog.nameFor(c.remoteIp) ?: hostOf(c.remoteIp))?.takeIf { it.isNotEmpty() }
        val ip = if (c.remoteIp.contains(':')) "[${c.remoteIp}]" else c.remoteIp
        return if (h != null) "$h\n$ip:${c.remotePort}" else "$ip:${c.remotePort}"
    }

    // ---- DNS-Log (lokaler VPN, Stufe 2) ----
    private fun updateDnsButtons() {
        Blocklist.init(act)
        vpnBtn.text = if (DnsVpnService.running) "DNS-Log: AN (tippen = aus)" else "DNS-Log starten"
        blockBtn.text = flag("Sperren", Blocklist.enabled)
    }

    private fun toggleVpn() {
        if (DnsVpnService.running) {
            DnsVpnService.stop()
            handler.postDelayed({ refresh() }, 500)
            return
        }
        android.app.AlertDialog.Builder(act).setTitle("DNS-Log starten")
            .setMessage(
                "Android legt dafür einen lokalen VPN an. Er leitet nur die Namensanfragen (DNS) dieses Handys durch die App; " +
                    "der übrige Datenverkehr läuft wie bisher. Die App schreibt mit, nach welchen Namen gefragt wird, und gibt sie unverändert an den DNS-Server deines Netzes weiter.\n\n" +
                    "Das Log bleibt im Speicher der App. Android zeigt dazu ein Schlüssel-Symbol und fragt nach deiner Erlaubnis."
            )
            .setPositiveButton("Weiter") { _, _ ->
                val i = android.net.VpnService.prepare(act)
                if (i != null) act.startActivityForResult(i, REQ_VPN) else startVpn()
            }
            .setNegativeButton("Abbrechen", null).show()
    }

    private fun startVpn() {
        act.startService(android.content.Intent(act, DnsVpnService::class.java))
        handler.postDelayed({ refresh() }, 800)
    }

    /** Von MainActivity.onActivityResult aufgerufen. */
    fun onVpnResult(requestCode: Int, resultCode: Int) {
        if (requestCode != REQ_VPN) return
        if (resultCode == Activity.RESULT_OK) startVpn()
        else Toast.makeText(act, "VPN-Erlaubnis nicht erteilt, der DNS-Log bleibt aus.", Toast.LENGTH_LONG).show()
    }

    private fun refreshDns() {
        updateDnsButtons()
        val snap = DnsLog.snapshot()
        class Agg(val name: String) { var n = 0; var last = 0L; var blocked = 0; var types = LinkedHashSet<String>(); var rcode = 0; var ips = LinkedHashSet<String>(); var names = LinkedHashSet<String>() }
        val by = LinkedHashMap<String, Agg>()
        for (o in snap) {
            val a = by.getOrPut(o.name) { Agg(o.name) }
            a.n++; a.last = o.time; a.types += DnsPacket.typeName(o.type)
            if (o.blocked) a.blocked++
            a.rcode = o.rcode
            for (ip in o.ips) a.ips += ip
            for (nm in o.names) a.names += nm
        }
        val running = DnsVpnService.running
        status.text = (if (running) "DNS-Log läuft: ${snap.size} Anfragen, ${by.size} Namen, ${snap.count { it.blocked }} gesperrt\n" else "DNS-Log ist aus.\n") +
            (DnsVpnService.lastError?.let { "$it\n" } ?: "") +
            "Zeigt Namen, keine App und keine Inhalte. Tippen = sperren/freigeben."
        adapter.items = by.values.sortedByDescending { it.last }.take(400).map { a ->
            val listed = Blocklist.listed(a.name)
            val rev = DnsPacket.reverseIp(a.name)
            val l3 = if (rev != null) when {
                a.rcode == -1 -> "keine Antwort"
                a.rcode == 3 -> "kein Name hinterlegt (normal im Heimnetz)"
                a.names.isNotEmpty() -> "→ " + a.names.take(2).joinToString(", ")
                else -> "Name zur Adresse gesucht"
            } else when {
                a.blocked > 0 -> "gesperrt (${a.blocked}x)"
                a.rcode == 3 -> "gibt es nicht"
                a.rcode == -1 -> "keine Antwort"
                a.ips.isNotEmpty() -> "→ " + a.ips.take(2).joinToString(", ") + if (a.ips.size > 2) " …" else ""
                else -> "ohne Adresse"
            } + if (listed && a.blocked == 0) "   [auf der Sperrliste${if (!Blocklist.enabled) ", Sperren aus" else ""}]" else ""
            Row(
                if (rev != null) "Wer ist $rev?" else a.name,
                "${a.n}x   zuletzt ${timeFmt.format(Date(a.last))}   " + if (rev != null) "Rückwärtsabfrage" else a.types.joinToString(", "),
                l3,
                if (a.blocked > 0) Color.rgb(0xC6, 0x28, 0x28) else if (listed) Color.rgb(0xEF, 0x6C, 0x00) else if (rev != null) Pal.hint else Color.rgb(0x2E, 0x7D, 0x32),
                a.name
            )
        }
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        val all = readTables().filter { NetParse.hasRemote(it) }
        val visible = all.filter { (showEnded || NetParse.isActive(it)) && (showLocal || !NetParse.isPrivate(it.remoteIp)) }

        // Log: jedes neue Ziel pro App einmal festhalten (auch kurze Verbindungen, solange sie beim Abfragen offen sind)
        for (c in all) {
            if (!NetParse.isActive(c)) continue
            if (!showLocal && NetParse.isPrivate(c.remoteIp)) continue
            val key = "${c.uid}|${c.proto}|${c.remoteIp}|${c.remotePort}"
            if (seenKeys.add(key)) {
                val app = appName(c.uid)
                seenLog.add(Seen(now, app, c))
                if (seenLog.size > 2000) seenLog.removeAt(0)
                LogStore.addNet(NetObs(now, app, c.proto, c.remoteIp, c.remotePort, hostNames[c.remoteIp]?.takeIf { it.isNotEmpty() }))
            }
        }

        if (Live.on && Live.shareNet) Live.setNet(visible.map { Live.NetRow(appName(it.uid), it.remoteIp, it.remotePort, it.proto, NetParse.stateName(it.proto, it.state)) })
        if (mode == 3) { refreshDns(); return }
        if (unreadable) {
            status.text = "Die Verbindungstabellen sind auf diesem Android nicht lesbar (ab Android 10 für Apps gesperrt)."
            adapter.items = emptyList()
            return
        }
        val apps = visible.map { it.uid }.toSet().size
        status.text = "${visible.size} Verbindungen, $apps Apps, Log ${seenLog.size} Ziele\n" +
            "Nur Mitlesen, keine Pakete. Abfrage alle 2 s."

        adapter.items = when (mode) {
            0 -> visible.sortedWith(compareBy({ appName(it.uid) }, { it.remoteIp }, { it.remotePort })).map { c ->
                Row(
                    appName(c.uid),
                    target(c),
                    (if (c.proto == "UDP") "UDP" else "TCP  ${NetParse.stateName(c.proto, c.state)}") + "  lokaler Port ${c.localPort}",
                    if (c.state == 0x01 || c.proto == "UDP") Color.rgb(0x2E, 0x7D, 0x32) else Pal.hint
                )
            }
            1 -> visible.groupBy { it.uid }.entries.sortedByDescending { it.value.size }.map { (uid, cs) ->
                val targets = cs.map { it.remoteIp }.toSet()
                val sample = targets.take(4).joinToString(", ") { hostNames[it]?.takeIf { h -> h.isNotEmpty() } ?: it }
                Row(appName(uid), "${cs.size} ${if (cs.size == 1) "Verbindung" else "Verbindungen"} zu ${targets.size} ${if (targets.size == 1) "Ziel" else "Zielen"}", sample + if (targets.size > 4) " …" else "", Pal.sub)
            }
            else -> seenLog.asReversed().map { s ->
                Row(
                    "${timeFmt.format(Date(s.time))}  ${s.app}",
                    target(s.conn),
                    "${s.conn.proto}  Port ${s.conn.remotePort}",
                    Pal.hint
                )
            }
        }
    }
}
