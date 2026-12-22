package app.funkscan

import android.annotation.SuppressLint
import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.util.Locale

class BleTab(private val act: Activity) : Tab {
    override val title = "BLE"

    private class Dev(val address: String, val firstSeen: Long) {
        var name: String? = null
        var rssi = -127
        var maxRssi = -127
        var lastSeen = firstSeen
        var count = 0
        var tracker: TrackerMatch? = null
        var other: String? = null
        var mfr: String = ""
        var uuids: String = ""
        var firstPos: Pos? = null
        var maxDist = 0f
        var avg = -127f
    }

    private val bm = act.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val lm = act.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private val devices = HashMap<String, Dev>()

    private val status = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
    }
    private val btBtn = Button(act).apply {
        text = "Bluetooth-Einstellungen öffnen"
        visibility = View.GONE
        setOnClickListener { act.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }
    private val footer = TextView(act).apply {
        textSize = 11f
        setTextColor(Pal.hint)
        text = "Heuristik anhand der Werbedaten: AirTags/Find-My-Zubehör und andere Tracker wechseln ihre MAC-Adresse regelmäßig, die Verfolgungsprüfung ist daher nur ein Hinweis."
        setPadding(act.dp(12), act.dp(4), act.dp(12), act.dp(4))
    }
    private val adapter = RowAdapter<Dev>(act) { d, t1, t2, t3 ->
        val now = System.currentTimeMillis()
        val stale = now - d.lastSeen > 15_000
        val tr = d.tracker
        t1.text = when {
            tr != null -> "[TRACKER] ${tr.name}"
            !d.name.isNullOrEmpty() -> d.name
            d.other != null -> d.other
            else -> "(unbenannt)"
        }
        t1.setTextColor(if (tr != null) Color.rgb(0xC6, 0x28, 0x28) else if (stale) Pal.hint else Pal.text)
        t2.text = String.format(
            Locale.US, "%s   %d dBm (max %d)   %s", d.address, d.rssi, d.maxRssi, proximity(d.rssi)
        )
        val sb = StringBuilder()
        sb.append("gesehen ${d.count}x, zuletzt vor ${(now - d.lastSeen) / 1000}s")
        if (d.mfr.isNotEmpty()) sb.append("\nHersteller: ${d.mfr}")
        if (d.uuids.isNotEmpty()) sb.append("\nUUIDs: ${d.uuids}")
        if (tr != null) {
            sb.append("\n${tr.note}")
            val mins = (d.lastSeen - d.firstSeen) / 60000
            sb.append(String.format(Locale.US, "\nBeobachtet seit %d min, bewegt: %.0f m", mins, d.maxDist))
            if (mins >= 10 && d.maxDist >= 150f) sb.append("\nACHTUNG: Gerät begleitet dich möglicherweise")
        }
        t3.text = sb.toString()
        t3.setTextColor(if (tr != null && (d.lastSeen - d.firstSeen) >= 600_000 && d.maxDist >= 150f) Color.rgb(0xC6, 0x28, 0x28) else Pal.hint)
    }
    private val list = ListView(act).apply { adapter = this@BleTab.adapter }
    private val radar = RadarView(act).apply { visibility = View.GONE }
    private val modeButtons = ArrayList<TextView>()
    private val modeBar = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        listOf("Liste", "Radar").forEachIndexed { i, t ->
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
        // Querformat: Liste und Radar nebeneinander, Umschalter entfällt
        list.visibility = if (m == 0 || land) View.VISIBLE else View.GONE
        radar.visibility = if (m == 1 || land) View.VISIBLE else View.GONE
        modeBar.visibility = if (land) View.GONE else View.VISIBLE
        modeButtons.forEachIndexed { i, b ->
            b.setBackgroundColor(if (i == m) Color.rgb(0x00, 0x69, 0x5C) else Pal.btnOff)
            b.setTextColor(if (i == m) Color.WHITE else Pal.sub)
        }
    }

    override val view: View = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(status)
        addView(btBtn)
        addView(modeBar)
        addView(AdaptiveBody(act, list, 0.5f) { l ->
            land = l
            status.setLandscapeCollapse(l)
            footer.setLandscapeCollapse(l)
            setMode(curMode)
        }.apply {
            addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(radar, LinearLayout.LayoutParams(-1, 0, 1f))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(footer)
    }

    init { setMode(0) }

    private var active = false
    private var scanner: BluetoothLeScanner? = null

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, r: ScanResult) = handle(r)
        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { handle(it) }
        override fun onScanFailed(errorCode: Int) {
            scanner = null
            status.text = "BLE-Scan fehlgeschlagen (Fehlercode $errorCode)"
        }
    }

    @SuppressLint("MissingPermission") // BLE-Berechtigungen werden vor dem Scan geprüft (startScan)
    private fun handle(r: ScanResult) {
        val now = System.currentTimeMillis()
        val addr = r.device.address ?: return
        val d = devices.getOrPut(addr) { Dev(addr, now).also { it.firstPos = LogStore.currentPos() } }
        val rec = r.scanRecord
        d.lastSeen = now
        d.count++
        d.rssi = r.rssi
        d.avg = if (d.count == 1) r.rssi.toFloat() else d.avg * 0.7f + r.rssi * 0.3f
        if (r.rssi > d.maxRssi) d.maxRssi = r.rssi
        (rec?.deviceName ?: r.device.name)?.let { d.name = it }
        if (d.tracker == null) d.tracker = TrackerDetector.classify(rec)
        if (d.other == null) d.other = TrackerDetector.describeOther(rec)
        rec?.manufacturerSpecificData?.let { sa ->
            val ids = (0 until sa.size()).map { String.format("0x%04X", sa.keyAt(it)) }
            d.mfr = ids.joinToString(", ")
        }
        rec?.serviceUuids?.let { l ->
            d.uuids = l.joinToString(", ") { u -> TrackerDetector.shortUuid(u)?.let { String.format("%04X", it) } ?: u.uuid.toString().take(8) }
        }
        // Wegstrecke seit der ersten Sichtung (nur sinnvoll mit Positionsdaten)
        val fp = d.firstPos
        val cp = LogStore.currentPos()
        if (fp != null && cp != null) {
            val out = FloatArray(1)
            android.location.Location.distanceBetween(fp.lat, fp.lon, cp.lat, cp.lon, out)
            if (out[0] > d.maxDist) d.maxDist = out[0]
        } else if (fp == null && cp != null) {
            d.firstPos = cp
        }
    }

    private fun proximity(rssi: Int) = when {
        rssi >= -55 -> "sehr nah"
        rssi >= -70 -> "nah"
        rssi >= -85 -> "mittel"
        else -> "fern"
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!active) return
            ensureScanning()
            refreshList()
            handler.postDelayed(this, 1000)
        }
    }

    override fun setActive(resumed: Boolean, selected: Boolean) {
        val want = resumed && selected
        if (want && !active) {
            active = true
            handler.post(ticker)
        } else if (!want && active) {
            active = false
            handler.removeCallbacks(ticker)
            stopScan()
        }
    }

    /** Ab Android 12 (API 31) sind BLUETOOTH_SCAN/CONNECT Laufzeit-Berechtigungen; davor gibt es nichts abzufragen. */
    private var askedBt = false

    private fun ensureScanning() {
        val missingBt = BlePerms.needed(android.os.Build.VERSION.SDK_INT)
            .filter { act.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missingBt.isNotEmpty()) {
            if (!askedBt) { // nur einmal fragen; danach zeigt der Tab den Hinweis, bis die Berechtigung in den App-Einstellungen erteilt wird
                askedBt = true
                act.requestPermissions(missingBt.toTypedArray(), 2)
            }
            status.text = "Bluetooth-Berechtigung fehlt (ab Android 12: „Geräte in der Nähe“ erlauben)."
            return
        }
        if (act.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Standort-Berechtigung fehlt (Android 6 braucht sie für BLE-Scans)."
            return
        }
        val adapter: BluetoothAdapter? = bm?.adapter
        if (adapter == null) {
            status.text = "Dieses Gerät hat kein Bluetooth."
            return
        }
        if (!adapter.isEnabled) {
            status.text = "Bluetooth ist ausgeschaltet."
            btBtn.visibility = View.VISIBLE
            scanner = null
            return
        }
        btBtn.visibility = View.GONE
        if (scanner == null) {
            val s = adapter.bluetoothLeScanner ?: return
            try {
                s.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
                scanner = s
            } catch (e: Exception) {
                status.text = "BLE-Scan konnte nicht starten: ${e.message}"
            }
        }
    }

    @SuppressLint("MissingPermission") // nur laufenden Scan beenden; in try/catch
    private fun stopScan() {
        try { scanner?.stopScan(callback) } catch (_: Exception) {}
        scanner = null
    }

    private fun refreshList() {
        val now = System.currentTimeMillis()
        // Nicht-Tracker nach 2 Minuten ohne Sichtung entfernen, Tracker bleiben für die Verlaufsanalyse
        devices.values.removeAll { it.tracker == null && now - it.lastSeen > 120_000 }
        val sorted = devices.values.sortedWith(
            compareByDescending<Dev> { it.tracker != null }
                .thenBy { now - it.lastSeen > 15_000 }
                .thenByDescending { it.rssi }
        )
        adapter.items = sorted
        var labelled = 0
        radar.dots = sorted.map { d ->
            val named = d.tracker?.name?.substringBefore(" (") ?: d.name ?: ""
            val show = d.tracker != null || (named.isNotEmpty() && labelled < 5 && d.avg > -85f)
            if (show && d.tracker == null) labelled++
            RadarDot(
                if (show) named.take(12) else "", d.avg, RadarMath.angleDeg(d.address),
                d.tracker != null, now - d.lastSeen > 15_000
            )
        }
        if (Live.on) Live.setBle(sorted.map { Live.BleRow(it.name ?: "", it.rssi, it.tracker?.name, (now - it.lastSeen) / 1000) }, radar.dots)
        val locOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        status.text = "Scan läuft: ${sorted.size} Geräte, ${sorted.count { it.tracker != null }} Tracker" +
            if (locOn) "" else "\nStandortdienste sind aus, Android 6 liefert dann evtl. keine Treffer."
    }
}
