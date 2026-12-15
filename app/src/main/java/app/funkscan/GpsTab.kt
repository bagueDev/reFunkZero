package app.funkscan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.location.GpsStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.util.Locale

@Suppress("DEPRECATION")
class GpsTab(private val act: Activity) : Tab {
    override val title = "GPS"

    private data class Sat(val prn: Int, val snr: Float, val elev: Float, val azim: Float, val used: Boolean)

    private val lm = act.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val handler = Handler(Looper.getMainLooper())

    private val info = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
    }
    private val settingsBtn = Button(act).apply {
        text = "Standort-Einstellungen öffnen"
        visibility = View.GONE
        setOnClickListener { act.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
    }
    private val adapter = RowAdapter<Sat>(act) { s, t1, t2, t3 ->
        t1.text = "PRN ${s.prn}" + if (s.used) "  (im Fix)" else ""
        t2.text = String.format(Locale.US, "SNR %4.1f dB-Hz   Elev %2.0f°   Azim %3.0f°", s.snr, s.elev, s.azim)
        t3.visibility = View.GONE
        t1.setTextColor(if (s.used) signalColor(-55) else android.graphics.Color.GRAY)
    }
    private val list = ListView(act).apply { adapter = this@GpsTab.adapter }
    private val sky = SkyplotView(act)
    override val view: View = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(info)
        addView(settingsBtn)
        addView(AdaptiveBody(act, sky, 0.5f, mapOf(
            sky to LinearLayout.LayoutParams(-1, 0, 3f),
            list to LinearLayout.LayoutParams(-1, 0, 2f)
        )) { l -> info.setLandscapeCollapse(l) }.apply {
            addView(sky, LinearLayout.LayoutParams(-1, 0, 3f))
            addView(list, LinearLayout.LayoutParams(-1, 0, 2f))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private var running = false
    private var sats: List<Sat> = emptyList()
    private var inView = 0
    private var used = 0

    private val gpsListener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            LogStore.gpsFix = l
            LogStore.addGps(
                GpsPoint(
                    System.currentTimeMillis(), l.latitude, l.longitude,
                    if (l.hasAltitude()) l.altitude else null,
                    if (l.hasAccuracy()) l.accuracy else null,
                    if (l.hasSpeed()) l.speed else null,
                    if (l.hasBearing()) l.bearing else null,
                    inView, used
                )
            )
            refresh()
        }
        override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) = refresh()
        override fun onProviderDisabled(p: String) = refresh()
    }

    private val netListener = object : LocationListener {
        override fun onLocationChanged(l: Location) { LogStore.netFix = l }
        override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    private val statusListener = GpsStatus.Listener {
        try {
            val st = lm.getGpsStatus(null) ?: return@Listener
            val l = ArrayList<Sat>()
            for (s in st.satellites) l += Sat(s.prn, s.snr, s.elevation, s.azimuth, s.usedInFix())
            l.sortWith(compareByDescending<Sat> { it.used }.thenByDescending { it.snr })
            sats = l
            inView = l.size
            used = l.count { it.used }
            adapter.items = l
            sky.sats = l.map { SkySat(it.prn, it.snr, it.elev, it.azim, it.used) }
            refresh()
        } catch (_: SecurityException) {
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!running) return
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    private fun hasPerm() =
        act.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun setActive(resumed: Boolean, selected: Boolean) {
        if (resumed) start() else stop()
    }

    private fun start() {
        if (running) return
        running = true
        if (hasPerm()) {
            try {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, gpsListener)
                lm.addGpsStatusListener(statusListener)
                if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, netListener)
                }
            } catch (_: SecurityException) {
            }
        }
        handler.post(ticker)
    }

    private fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(ticker)
        try {
            lm.removeUpdates(gpsListener)
            lm.removeUpdates(netListener)
            lm.removeGpsStatusListener(statusListener)
        } catch (_: SecurityException) {
        }
    }

    private fun refresh() {
        if (!hasPerm()) {
            info.text = "Standort-Berechtigung fehlt."
            return
        }
        val gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
        settingsBtn.visibility = if (gpsOn) View.GONE else View.VISIBLE
        if (!gpsOn) {
            info.text = "GPS ist ausgeschaltet. Bitte Standortdienste (Modus „Nur Gerät“ oder „Hohe Genauigkeit“) aktivieren."
            return
        }
        val l = LogStore.gpsFix
        val sb = StringBuilder()
        if (l == null) {
            sb.append("Warte auf GPS-Fix ...  (am besten im Freien)\n")
        } else {
            val age = (System.currentTimeMillis() - l.time) / 1000
            sb.append(String.format(Locale.US, "Breite:     %.6f°\n", l.latitude))
            sb.append(String.format(Locale.US, "Länge:      %.6f°\n", l.longitude))
            sb.append("Höhe:       ${if (l.hasAltitude()) String.format(Locale.US, "%.1f m", l.altitude) else "-"}\n")
            sb.append("Genauigkeit:${if (l.hasAccuracy()) String.format(Locale.US, " ±%.1f m", l.accuracy) else " -"}\n")
            sb.append("Speed:      ${if (l.hasSpeed()) String.format(Locale.US, "%.1f km/h", l.speed * 3.6f) else "-"}\n")
            sb.append("Kurs:       ${if (l.hasBearing()) String.format(Locale.US, "%.0f°", l.bearing) else "-"}\n")
            sb.append("Fix-Alter:  ${age} s   (${fmtTime(l.time)})\n")
        }
        sb.append("Satelliten: $inView sichtbar, $used im Fix\n")
        sb.append("Track-Log:  ${LogStore.gps.size} Punkte")
        info.text = sb.toString()
        if (Live.on) Live.setGps(
            inView, used,
            if (l != null && l.hasAccuracy()) l.accuracy else null,
            if (l != null && l.hasSpeed()) l.speed * 3.6f else null,
            l?.let { (System.currentTimeMillis() - it.time) / 1000 },
            sats.map { SkySat(it.prn, it.snr, it.elev, it.azim, it.used) }
        )
    }
}
