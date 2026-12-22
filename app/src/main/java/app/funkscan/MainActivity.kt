package app.funkscan

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.WindowManager
import android.view.Gravity
import android.view.View
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var tabs: List<Tab>
    private lateinit var container: FrameLayout
    private lateinit var tabBar: LinearLayout
    private val tabButtons = ArrayList<TextView>()
    private var current = 0
    private var resumed = false
    private lateinit var handle: TextView
    private val uiHandler = Handler(Looper.getMainLooper())
    private var chromeShown = false
    private val autoHide = Runnable { chromeShown = false; applyChrome() }

    private fun isLandscape() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** Hochformat: alles sichtbar. Querformat: Leisten und Statuszeile weg, Knopf oben rechts holt sie für 6 s zurück. */
    private fun applyChrome() {
        uiHandler.removeCallbacks(autoHide)
        if (!isLandscape()) {
            actionBar?.show()
            tabBar.visibility = View.VISIBLE
            handle.visibility = View.GONE
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
            return
        }
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        handle.visibility = View.VISIBLE
        if (chromeShown) {
            actionBar?.show()
            tabBar.visibility = View.VISIBLE
            handle.text = "×"
            uiHandler.postDelayed(autoHide, 6000)
        } else {
            actionBar?.hide()
            tabBar.visibility = View.GONE
            handle.text = "☰"
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        chromeShown = false
        applyChrome()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyChrome()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Pal.load(this)
        setTheme(if (Pal.dark) R.style.FunkScanThemeDark else R.style.FunkScanTheme)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        title = "reFunkZero"

        tabs = listOf(WifiTab(this), GpsTab(this), NfcTab(this), BleTab(this), CellTab(this), NetTab(this), IrTab(this), SensorTab(this), DeviceTab(this))
        current = savedInstanceState?.getInt("tab") ?: 0

        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tabBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Pal.tabBar) }
        container = FrameLayout(this)
        tabs.forEachIndexed { i, t ->
            val b = TextView(this).apply {
                text = t.title
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
                setOnClickListener { select(i) }
            }
            tabButtons += b
            tabBar.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
            container.addView(t.view, FrameLayout.LayoutParams(-1, -1))
        }
        column.addView(tabBar, LinearLayout.LayoutParams(-1, -2))
        column.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        val root = FrameLayout(this)
        root.addView(column, FrameLayout.LayoutParams(-1, -1))
        handle = TextView(this).apply {
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(200, 0x00, 0x69, 0x5C)) }
            visibility = View.GONE
            setOnClickListener { chromeShown = !chromeShown; applyChrome() }
        }
        root.addView(handle, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(10), dp(10)) })
        setContentView(root)

        val missing = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)

        select(current)
        applyChrome()
    }

    private fun select(i: Int) {
        current = i
        tabs.forEachIndexed { idx, t ->
            t.view.visibility = if (idx == i) android.view.View.VISIBLE else android.view.View.GONE
            tabButtons[idx].apply {
                setBackgroundColor(if (idx == i) Color.rgb(0x00, 0x69, 0x5C) else Color.TRANSPARENT)
                setTextColor(if (idx == i) Color.WHITE else Pal.sub)
            }
        }
        dispatch()
        if (::handle.isInitialized && chromeShown) applyChrome() // Timer neu starten
    }

    private fun dispatch() {
        tabs.forEachIndexed { idx, t -> t.setActive(resumed, idx == current) }
    }

    override fun onResume() { super.onResume(); resumed = true; dispatch() }
    override fun onPause() { resumed = false; dispatch(); super.onPause() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", current)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        dispatch()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Export (CSV + KML)").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(0, 2, 1, "Logs löschen")
        menu.add(0, 4, 2, "Web-Ansicht")
        menu.add(0, 6, 3, if (station) "Station-Modus beenden" else "Station-Modus")
        menu.add(0, 5, 3, if (Pal.dark) "Helles Design" else "Dunkles Design")
        menu.add(0, 3, 4, "Info")
        return true
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        tabs.filterIsInstance<NetTab>().forEach { it.onVpnResult(requestCode, resultCode) }
    }

    private var station = false

    /**
     * Station-Modus: Fenster stark dimmen (der Bildschirm bleibt ohnehin an, sonst stoppen Kamera und Mikrofon).
     * Nur für dieses Fenster, die Systemhelligkeit bleibt unverändert.
     */
    private fun setStation(on: Boolean) {
        station = on
        val lp = window.attributes
        lp.screenBrightness = if (on) 0.04f else android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
    }

    override fun onDestroy() {
        if (isFinishing) WebShare.stop()
        super.onDestroy()
    }

    private fun showWebDialog() {
        val b = AlertDialog.Builder(this).setTitle("Web-Ansicht")
        if (!WebShare.running) {
            b.setMessage(
                "Zeigt die Messwerte live im Browser eines Computers im selben WLAN, mit Speichern als CSV oder JSON.\n" +
                "Nur lesend, mit Zugangscode, keine Koordinaten.\n\n" +
                "Achtung, unverschlüsselt (HTTP): Wer im selben WLAN mitliest, kann Zugangscode, Messwerte und ein freigegebenes Kamerabild sehen. " +
                "Nur im eigenen WLAN nutzen, nie in fremden oder öffentlichen, und danach ausschalten."
            ).setPositiveButton("Einschalten") { _, _ ->
                val error = WebShare.start()
                if (error == null) showWebDialog() else Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            }.setNegativeButton("Abbrechen", null)
        } else {
            val url = WebShare.url()
            val land = resources.displayMetrics.let { it.widthPixels > it.heightPixels }
            val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            left.addView(TextView(this).apply {
                textSize = 14f
                text = if (url != null) "Im Browser des Computers öffnen (selbes WLAN) oder QR-Code abfotografieren:\n$url"
                else "Gerade kein WLAN. Handy mit dem WLAN verbinden, einige Sekunden warten, dann hier erneut öffnen."
                setTextIsSelectable(true)
            })
            if (url != null) left.addView(android.widget.Button(this).apply {
                text = "Adresse kopieren"
                setOnClickListener {
                    val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Web-Ansicht", url))
                    Toast.makeText(this@MainActivity, "Adresse kopiert", Toast.LENGTH_SHORT).show()
                }
            })
            fun toggle(name: String, get: () -> Boolean, set: (Boolean) -> Unit, note: String?) = android.widget.Button(this).apply {
                fun label() = if (get()) "✓ $name freigegeben" else "$name gesperrt"
                isAllCaps = false
                textSize = 13f
                text = label()
                setOnClickListener {
                    set(!get())
                    if (get() && note != null) Toast.makeText(this@MainActivity, note, Toast.LENGTH_LONG).show()
                    text = label()
                }
            }
            left.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(toggle("Netz", { Live.shareNet }, { Live.shareNet = it; if (!it) Live.setNet(emptyList()) }, null), LinearLayout.LayoutParams(0, -2, 1f))
                addView(toggle("Kamerabild", { Live.shareCam }, { Live.shareCam = it; if (!it) Live.clearCam() },
                    "Das Bild der IR-Kamera-Ansicht geht unverschlüsselt ins WLAN. Es wird nichts gespeichert."), LinearLayout.LayoutParams(0, -2, 1f))
            })
            left.addView(TextView(this).apply {
                textSize = 13f
                setPadding(0, dp(8), 0, 0)
                text = "Tippen = freigeben/sperren. Es misst nur der offene Tab."
            })
            val root = LinearLayout(this).apply {
                orientation = if (land) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                setPadding(dp(20), dp(8), dp(20), dp(4))
            }
            val qr = url?.let { QrCode.encode(it) }
            val qrView = qr?.let { m ->
                val bmp = qrBitmap(m, dp(if (land) 170 else 190))
                android.widget.ImageView(this).apply { setImageBitmap(bmp); setPadding(dp(6), dp(6), dp(6), dp(6)) } to (bmp.width + dp(12))
            }
            if (land) {
                root.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
                qrView?.let { (v, size) -> root.addView(v, LinearLayout.LayoutParams(size, size).apply { leftMargin = dp(16) }) }
            } else {
                root.addView(left, LinearLayout.LayoutParams(-1, -2))
                qrView?.let { (v, size) -> root.addView(v, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(8) }) }
            }
            b.setView(android.widget.ScrollView(this).apply { addView(root) })
                .setPositiveButton("Ausschalten") { _, _ -> WebShare.stop(); Toast.makeText(this, "Web-Ansicht aus", Toast.LENGTH_SHORT).show() }
                .setNegativeButton("Schließen", null)
        }
        b.show()
    }

    private fun runExport() {
        val msg = try { Exporter.export(this) } catch (e: Exception) { "Export fehlgeschlagen: ${e.message}" }
        AlertDialog.Builder(this).setTitle("Export").setMessage(msg).setPositiveButton("OK", null).show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        1 -> {
            if (Exporter.revealsPlace()) AlertDialog.Builder(this).setTitle("Export enthält Standorte")
                .setMessage(
                    "Die Dateien verraten, wo das Handy war: genaue GPS-Koordinaten, soweit vorhanden, sowie WLAN- und Zell-Kennungen, " +
                    "die sich einem Ort zuordnen lassen.\n\n" +
                    "Sie liegen meist im Ordner Download, den auch andere Apps mit Speicher-Berechtigung lesen können. " +
                    "Nicht unbedacht weitergeben und nach dem Kopieren löschen."
                )
                .setPositiveButton("Exportieren") { _, _ -> runExport() }
                .setNegativeButton("Abbrechen", null).show()
            else runExport()
            true
        }
        2 -> {
            LogStore.clear()
            tabs.filterIsInstance<NfcTab>().forEach { it.clearHistory() }
            tabs.filterIsInstance<NetTab>().forEach { it.clearLog() }
            Toast.makeText(this, "Logs gelöscht", Toast.LENGTH_SHORT).show()
            true
        }
        4 -> { showWebDialog(); true }
        5 -> { Pal.save(this, !Pal.dark); recreate(); true }
        6 -> {
            setStation(!station)
            item.title = if (station) "Station-Modus beenden" else "Station-Modus"
            Toast.makeText(
                this,
                if (station) "Station-Modus an: Bildschirm gedimmt (bleibt an). Handy hinlegen, am Strom lassen." else "Station-Modus aus",
                Toast.LENGTH_LONG
            ).show()
            true
        }
        3 -> {
            AlertDialog.Builder(this)
                .setTitle("reFunkZero")
                .setMessage(
                    "Altes Handy, neues Leben: Funk-Werkzeug für ausgediente Smartphones.\n\n" +
                    "Kategorie: Werkzeug und Wiederverwenden. Zeigt, was mit Hardware möglich ist, die sonst im Schrank liegt: " +
                    "WLAN, Bluetooth, NFC, Mobilfunk, GPS, Infrarot, Magnetfeld, Barometer und Schall.\n\n" +
                    "Die App misst und zeigt nur an. Sie nimmt keinen Ton auf, speichert keine Kamerabilder und greift nicht in fremde Netze oder Geräte ein.\n\n" +
                    "von bagueDev"
                )
                .setPositiveButton("OK", null)
                .show()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }
}
