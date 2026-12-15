package app.funkscan

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

class WifiTab(private val act: Activity) : Tab {
    override val title = "WLAN"

    private data class Row(
        val ssid: String, val bssid: String, val freq: Int, val channel: Int,
        val level: Int, val security: String, val caps: String
    )

    private val wm = act.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val lm = act.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())

    private val status = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
    }
    private val adapter = RowAdapter<Row>(act) { r, t1, t2, t3 ->
        t1.text = if (r.ssid.isEmpty()) "<versteckt>" else r.ssid
        t2.text = "${r.bssid}   Kanal ${r.channel} (${r.freq} MHz, ${freqToBand(r.freq)})"
        t3.text = "${r.level} dBm   ${r.security}"
        t3.setTextColor(signalColor(r.level))
    }
    private val list = ListView(act).apply {
        adapter = this@WifiTab.adapter
        setOnItemClickListener { _, _, pos, _ -> toggleTrack(this@WifiTab.adapter.items[pos]) }
    }

    // ---- Signalverlauf ----
    private val scanSeries = ArrayList<Map<String, Int>>()
    private val tracked = LinkedHashSet<String>()
    private val histGraph = SeriesGraphView(act).apply {
        yMin = -100f; yMax = -30f
        emptyText = "Warte auf Scans (alle 6 s) …"
        visibility = View.GONE
    }
    private val palette = intArrayOf(
        android.graphics.Color.rgb(0x1E, 0x88, 0xE5), android.graphics.Color.rgb(0xE5, 0x39, 0x35),
        android.graphics.Color.rgb(0x43, 0xA0, 0x47), android.graphics.Color.rgb(0xFB, 0x8C, 0x00),
        android.graphics.Color.rgb(0x8E, 0x24, 0xAA), android.graphics.Color.rgb(0x00, 0x89, 0x7B)
    )

    private fun toggleTrack(r: Row) {
        val key = r.bssid
        val name = if (r.ssid.isEmpty()) key else r.ssid
        if (!tracked.add(key)) {
            tracked.remove(key)
            android.widget.Toast.makeText(act, "Nicht mehr im Verlauf: $name", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            if (tracked.size > 6) tracked.remove(tracked.first())
            android.widget.Toast.makeText(act, "Im Verlauf: $name", android.widget.Toast.LENGTH_SHORT).show()
        }
        refreshHist()
    }

    private fun refreshHist() {
        val latest = lastNets
        val keys: List<String> = when {
            tracked.isNotEmpty() -> tracked.toList()
            else -> latest.sortedByDescending { it.level }.take(3).map { it.bssid }
        }
        val series = keys.mapIndexed { i, k ->
            val n = latest.firstOrNull { it.bssid == k }
            val name = (n?.ssid ?: "").ifEmpty { "<versteckt>" }
            val values = scanSeries.map { it[k]?.toFloat() }
            val last = values.lastOrNull { it != null }
            SeriesGraphView.Series(
                "$name ${k.takeLast(5)}   ${if (last != null) "${last.toInt()} dBm" else "nicht sichtbar"}",
                palette[i % palette.size], values
            )
        }
        histGraph.series = series
        histGraph.emptyText = if (tracked.isEmpty()) "Zeigt die 3 stärksten Netze. In der Liste auf ein Netz tippen, um es zu verfolgen." else "Warte auf Scans (alle 6 s) …"
    }
    private val graph = ChannelGraphView(act).apply { visibility = View.GONE }

    // ---- Wächter für das Heimnetz ----
    private data class WRow(val title: String, val line2: String, val line3: String, val sev: Sev, val bssid: String, val ssid: String)

    private val prefs = act.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private var cfg: WatchConfig? = prefs.getString("ssid", null)?.let {
        WatchConfig(it, HashSet(prefs.getStringSet("trusted", emptySet()) ?: emptySet()), prefs.getInt("base", 3))
    }
    private var lastNets: List<WatchNet> = emptyList()

    private fun saveCfg() {
        val c = cfg
        if (c == null) prefs.edit().clear().apply()
        else prefs.edit().putString("ssid", c.ssid).putStringSet("trusted", HashSet(c.trusted)).putInt("base", c.baselineRank).apply()
    }

    private fun sevColor(s: Sev) = when (s) {
        Sev.OK -> android.graphics.Color.rgb(0x2E, 0x7D, 0x32)
        Sev.INFO -> android.graphics.Color.rgb(0xEF, 0x8F, 0x00)
        Sev.WARN -> android.graphics.Color.rgb(0xC6, 0x28, 0x28)
    }

    private val watchSummary = TextView(act).apply {
        textSize = 14f
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(4))
    }
    private val watchAdapter = RowAdapter<WRow>(act) { r, t1, t2, t3 ->
        t1.text = r.title
        t2.text = r.line2
        t3.text = r.line3
        t3.setTextColor(sevColor(r.sev))
    }
    private val watchList = ListView(act).apply {
        adapter = watchAdapter
        setOnItemClickListener { _, _, pos, _ -> onWatchRowClick(watchAdapter.items[pos]) }
    }
    private val watchView = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(watchSummary)
        addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(android.widget.Button(act).apply {
                text = "Heimnetz wählen …"
                setOnClickListener { chooseHome() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.widget.Button(act).apply {
                text = "Wächter aus"
                setOnClickListener { cfg = null; saveCfg(); refreshWatch() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        addView(watchList, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun chooseHome() {
        val names = lastNets.filter { it.ssid.isNotEmpty() }.sortedByDescending { it.level }.map { it.ssid }.distinct()
        if (names.isEmpty()) {
            android.widget.Toast.makeText(act, "Noch keine Netze gescannt.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        android.app.AlertDialog.Builder(act)
            .setTitle("Dein Heimnetz")
            .setItems(names.toTypedArray()) { _, i ->
                val strongest = lastNets.filter { it.ssid == names[i] }.maxByOrNull { it.level }!!
                cfg = WatchConfig(names[i], setOf(strongest.bssid.lowercase()), WatchLogic.rank(strongest.caps))
                saveCfg()
                refreshWatch()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun onWatchRowClick(r: WRow) {
        val c = cfg ?: return
        val key = r.bssid.lowercase()
        if (r.ssid != c.ssid) {
            android.widget.Toast.makeText(act, "Fremdes Netz mit ähnlichem Namen. Nicht vertrauen, wenn du es nicht kennst.", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (key in c.trusted) {
            android.app.AlertDialog.Builder(act).setTitle("Vertrauen entziehen?")
                .setMessage("${r.bssid} wird wieder als unbekannt gewertet.")
                .setPositiveButton("Entziehen") { _, _ -> cfg = c.copy(trusted = c.trusted - key); saveCfg(); refreshWatch() }
                .setNegativeButton("Abbrechen", null).show()
        } else {
            val net = lastNets.firstOrNull { it.bssid.lowercase() == key }
            android.app.AlertDialog.Builder(act).setTitle("Als eigenes Gerät bestätigen?")
                .setMessage("${r.bssid}\n\nNur bestätigen, wenn das dein Repeater, Mesh-Knoten oder zweiter Router ist. Ein Angreifer könnte denselben Namen verwenden.")
                .setPositiveButton("Ist meins") { _, _ ->
                    val base = if (net != null) minOf(c.baselineRank, WatchLogic.rank(net.caps)) else c.baselineRank
                    cfg = c.copy(trusted = c.trusted + key, baselineRank = base)
                    saveCfg(); refreshWatch()
                }
                .setNegativeButton("Abbrechen", null).show()
        }
    }

    private fun refreshWatch() {
        val c = cfg
        if (c == null) {
            watchSummary.text = "Wächter nicht eingerichtet.\nWähle dein Heimnetz. Die App merkt sich dessen stärkste BSSID und warnt bei unbekannten Geräten mit gleichem Namen, schwächerer Verschlüsselung und ähnlichen Namen."
            watchAdapter.items = emptyList()
            watchSummary.setTextColor(android.graphics.Color.DKGRAY)
            modeButtons.getOrNull(4)?.text = "Wächter"
            return
        }
        val f = WatchLogic.evaluate(c, lastNets)
        val warns = f.count { it.sev == Sev.WARN }
        val worst = WatchLogic.worst(f)
        val general = f.filter { it.bssid == null }.joinToString("\n") { it.text }
        watchSummary.text = "Heimnetz: ${c.ssid}   (${c.trusted.size} bestätigt)\n" +
            when (worst) {
                Sev.OK -> "Unauffällig."
                Sev.INFO -> "Hinweise vorhanden."
                Sev.WARN -> "$warns Warnung(en)!"
            } + (if (general.isEmpty()) "" else "\n$general")
        watchSummary.setTextColor(sevColor(worst))
        modeButtons.getOrNull(4)?.text = if (warns > 0) "Wächter ($warns)" else "Wächter"

        val byBssid = f.filter { it.bssid != null }.groupBy { it.bssid!! }
        watchAdapter.items = byBssid.map { (b, list) ->
            val n = lastNets.firstOrNull { it.bssid == b }
            val trusted = b.lowercase() in c.trusted
            WRow(
                "$b  ${if (n != null && n.ssid == c.ssid) (if (trusted) "[eigen]" else "[UNBEKANNT]") else "[ähnlicher Name]"}",
                if (n != null) "${n.ssid}   Kanal ${freqToChannel(n.freq)}   ${n.level} dBm   ${securityLabel(n.caps)}" else "",
                list.filter { it.text != "unauffällig" }.joinToString("\n") { it.text }.ifEmpty { "unauffällig" },
                WatchLogic.worst(list), b, n?.ssid ?: ""
            )
        }.sortedByDescending { it.sev.ordinal }
    }

    private val modeButtons = ArrayList<TextView>()
    private val modeBar = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        listOf("Liste", "Kanal 2,4", "Kanal 5", "Verlauf", "Wächter").forEachIndexed { i, t ->
            val b = TextView(act).apply {
                text = t
                textSize = 13f
                gravity = android.view.Gravity.CENTER
                setPadding(0, act.dp(8), 0, act.dp(8))
                setOnClickListener { setMode(i) }
            }
            modeButtons += b
            addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private var land = false
    private var curMode = 0

    private fun setMode(m: Int) {
        curMode = m
        // Querformat: Liste links, Grafik rechts (Modus „Liste“ zeigt dann die 2,4-GHz-Kanalgrafik dazu)
        list.visibility = if (m == 0 || (land && m in 1..3)) View.VISIBLE else View.GONE
        graph.visibility = if (m == 1 || m == 2 || (land && m == 0)) View.VISIBLE else View.GONE
        histGraph.visibility = if (m == 3) View.VISIBLE else View.GONE
        watchView.visibility = if (m == 4) View.VISIBLE else View.GONE
        graph.band5 = m == 2
        modeButtons.forEachIndexed { i, b ->
            b.setBackgroundColor(if (i == m) android.graphics.Color.rgb(0x00, 0x69, 0x5C) else android.graphics.Color.rgb(0xDD, 0xDD, 0xDD))
            b.setTextColor(if (i == m) android.graphics.Color.WHITE else android.graphics.Color.DKGRAY)
        }
    }

    override val view: View = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(status)
        addView(modeBar)
        addView(AdaptiveBody(act, list, 0.42f) { l ->
            land = l
            status.setLandscapeCollapse(l)
            setMode(curMode)
        }.apply {
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(graph, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(histGraph, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(watchView, LinearLayout.LayoutParams(-1, 0, 1f))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    init { setMode(0); refreshWatch() }

    private var running = false
    private var registered = false
    private var lastScanTime = 0L
    private val lastStamp = HashMap<String, Long>()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = handleResults()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            if (prerequisitesOk()) {
                @Suppress("DEPRECATION")
                if (!wm.startScan()) status.text = "startScan() wurde vom System abgelehnt"
            }
            handler.postDelayed(this, 6000)
        }
    }

    override fun setActive(resumed: Boolean, selected: Boolean) {
        if (resumed) start() else stop()
    }

    private fun start() {
        if (running) return
        running = true
        if (!registered) {
            act.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
            registered = true
        }
        handler.post(tick)
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(tick)
        if (registered) {
            try { act.unregisterReceiver(receiver) } catch (_: IllegalArgumentException) {}
            registered = false
        }
    }

    private fun prerequisitesOk(): Boolean {
        if (act.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Standort-Berechtigung fehlt (Android 6 braucht sie für WLAN-Scans)."
            return false
        }
        if (!wm.isWifiEnabled) {
            status.text = "WLAN ist ausgeschaltet. Bitte einschalten."
            return false
        }
        val locOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        if (!locOn) {
            status.text = "Standortdienste sind aus. Android 6 liefert dann keine WLAN-Scanergebnisse."
            return false
        }
        return true
    }

    private fun handleResults() {
        if (!prerequisitesOk()) return
        val results: List<ScanResult> = try { wm.scanResults ?: emptyList() } catch (e: SecurityException) { emptyList() }
        val now = System.currentTimeMillis()
        lastScanTime = now
        val pos = LogStore.currentPos()
        val rows = ArrayList<Row>(results.size)
        for (r in results) {
            val ch = freqToChannel(r.frequency)
            val sec = securityLabel(r.capabilities ?: "")
            rows += Row(r.SSID ?: "", r.BSSID ?: "", r.frequency, ch, r.level, sec, r.capabilities ?: "")
            // Nur neue Messungen loggen (Zeitstempel pro BSSID), damit zwischengespeicherte Ergebnisse nicht doppelt zählen.
            val key = r.BSSID ?: continue
            if (lastStamp[key] != r.timestamp) {
                lastStamp[key] = r.timestamp
                LogStore.addWifi(WifiObs(now, r.SSID ?: "", key, r.frequency, ch, r.level, sec, pos))
            }
        }
        rows.sortByDescending { it.level }
        adapter.items = rows
        graph.nets = rows.map { ChannelGraphView.Net(it.ssid, it.freq, it.level) }
        Live.setWifi(graph.nets) { freqToChannel(it) }
        lastNets = rows.filter { it.bssid.isNotEmpty() }.map { WatchNet(it.ssid, it.bssid, it.freq, it.level, it.caps) }
        refreshWatch()
        scanSeries.add(rows.filter { it.bssid.isNotEmpty() }.associate { it.bssid to it.level })
        if (scanSeries.size > 150) scanSeries.removeAt(0)
        refreshHist()

        val ch24 = rows.filter { it.freq < 3000 }.groupingBy { it.channel }.eachCount().toSortedMap()
        val sb = StringBuilder()
        sb.append("${rows.size} Netze, letzter Scan ${fmtTime(lastScanTime)}\n")
        sb.append("2,4 GHz Belegung: ")
        sb.append(if (ch24.isEmpty()) "-" else ch24.entries.joinToString("  ") { "K${it.key}:${it.value}" })
        sb.append("\n5 GHz: ${rows.count { it.freq in 3000..5899 }} Netze")
        sb.append("   Log: ${LogStore.wifi.size} Messungen")
        status.text = sb.toString()
    }
}
