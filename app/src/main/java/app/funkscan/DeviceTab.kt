package app.funkscan

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.Calendar
import java.util.Locale

/** Tab "Gerät": Akku (Ladestrom), Arbeitsspeicher, Speicher, Prozessor, Sicherheits-Check und System. Misst nur, solange er offen ist. */
class DeviceTab(private val act: Activity) : Tab {
    override val title = "Gerät"

    /** Einfacher Balken (Anteil 0..1), passt sich dem hellen/dunklen Design an. */
    private class Bar(ctx: Context) : View(ctx) {
        var frac = 0f
        var color = Color.rgb(0x00, 0x69, 0x5C)
            set(v) { field = v; invalidate() }
        private val p = Paint()
        fun set(f: Float, c: Int) { frac = f.coerceIn(0f, 1f); color = c; invalidate() }
        override fun onDraw(c: Canvas) {
            p.color = Pal.grid
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
            p.color = color
            c.drawRect(0f, 0f, width * frac, height.toFloat(), p)
        }
    }

    private fun head(text: String) = TextView(act).apply {
        this.text = text
        textSize = 16f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Pal.text)
        setPadding(act.dp(12), act.dp(14), act.dp(12), act.dp(2))
    }
    private fun body() = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setTextColor(Pal.sub)
        setPadding(act.dp(12), act.dp(2), act.dp(12), act.dp(4))
    }
    private fun bar() = Bar(act)

    private val battBig = TextView(act).apply { textSize = 26f; setTextColor(Pal.text); setPadding(act.dp(12), act.dp(2), act.dp(12), act.dp(2)) }
    private val battBar = bar()
    private val battInfo = body()
    private val battGraph = SeriesGraphView(act).apply { autoRange = true; emptyText = "Warte auf Messwerte …" }
    private val ramBig = TextView(act).apply { textSize = 20f; setTextColor(Pal.text); setPadding(act.dp(12), act.dp(2), act.dp(12), act.dp(2)) }
    private val ramBar = bar()
    private val ramInfo = body()
    private val storInfo = body()
    private val storBar = bar()
    private val cpuInfo = body()
    private val sysInfo = body()

    /** Zeile im Sicherheits-Check: Ampelfarbe plus Wort, Erklärung und Knopf zur passenden Android-Einstellung. */
    private inner class CheckRow(vararg actions: String) {
        private val name = TextView(act).apply { textSize = 15f; setTypeface(null, Typeface.BOLD) }
        private val info = TextView(act).apply { textSize = 13f; setTextColor(Pal.sub) }
        val view = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(act.dp(12), act.dp(4), act.dp(8), act.dp(4))
            addView(LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; addView(name); addView(info) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Button(act).apply {
                text = "Öffnen"
                isAllCaps = false
                textSize = 13f
                setOnClickListener { openSettings(*actions) }
            }, LinearLayout.LayoutParams(-2, -2))
        }
        fun set(r: SecurityCheck.Result) {
            val t = "● ${r.title}: ${r.level.label}"
            if (name.text.toString() != t) name.text = t
            if (info.text.toString() != r.text) info.text = r.text
            name.setTextColor(levelColor(r.level))
        }
    }

    private fun levelColor(l: SecurityCheck.Level) = when (l) {
        SecurityCheck.Level.OK -> if (Pal.dark) Color.rgb(0x66, 0xBB, 0x6A) else Color.rgb(0x2E, 0x7D, 0x32)
        SecurityCheck.Level.WARN -> if (Pal.dark) Color.rgb(0xFF, 0xB7, 0x4D) else Color.rgb(0xB2, 0x5E, 0x00)
        SecurityCheck.Level.RISK -> if (Pal.dark) Color.rgb(0xEF, 0x6C, 0x6C) else Color.rgb(0xC6, 0x28, 0x28)
        SecurityCheck.Level.UNKNOWN -> Pal.hint
    }

    /** Öffnet die erste Einstellungsseite, die es auf diesem Handy gibt. Die App ändert selbst nichts. */
    private fun openSettings(vararg actions: String) {
        for (a in actions.toList() + Settings.ACTION_SETTINGS) {
            try { act.startActivity(Intent(a)); return } catch (_: Exception) {}
        }
    }

    private val secSum = body()
    private val secPatch = CheckRow("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS)
    private val secBt = CheckRow(Settings.ACTION_BLUETOOTH_SETTINGS)
    private val secUsb = CheckRow(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
    private val secCrypt = CheckRow(Settings.ACTION_SECURITY_SETTINGS)

    override val view: View = ScrollView(act).apply {
        addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(-1, act.dp(10)).apply { setMargins(act.dp(12), act.dp(4), act.dp(12), act.dp(4)) }
            addView(head("Akku"))
            addView(battBig)
            addView(battBar, lp)
            addView(battInfo)
            addView(battGraph, LinearLayout.LayoutParams(-1, act.dp(150)))
            addView(head("Arbeitsspeicher"))
            addView(ramBig)
            addView(ramBar, LinearLayout.LayoutParams(lp))
            addView(ramInfo)
            addView(head("Speicher"))
            addView(storBar, LinearLayout.LayoutParams(lp))
            addView(storInfo)
            addView(head("Prozessor"))
            addView(cpuInfo)
            addView(head("Sicherheits-Check"))
            addView(secSum)
            for (r in listOf(secPatch, secBt, secUsb, secCrypt)) addView(r.view)
            addView(head("System"))
            addView(sysInfo)
            addView(View(act), LinearLayout.LayoutParams(-1, act.dp(24)))
        })
    }

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private val currentHist = ArrayList<Float?>()
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            update()
            handler.postDelayed(this, 2000)
        }
    }

    override fun setActive(resumed: Boolean, selected: Boolean) {
        val want = resumed && selected
        if (want == running) return
        running = want
        handler.removeCallbacks(tick)
        if (want) tick.run()
    }

    private fun readLong(path: String): Long? = try {
        File(path).readText().trim().toLongOrNull()
    } catch (e: Exception) { null }

    private fun fraction(used: Long, total: Long) = if (total > 0) used.toFloat() / total else 0f

    private var lPct = -1; private var lStatus = ""; private var lPlug = ""; private var lMa: Int? = null
    private var lW: Float? = null; private var lTemp: Float? = null
    private var lRamFree = 0L; private var lRamTot = 0L; private var lIntFree = 0L; private var lIntTot = 0L
    private var lCpu: List<Int> = emptyList()

    private fun update() {
        updateBattery()
        updateRam()
        updateStorage()
        updateCpu()
        updateSecurity()
        updateSystem()
        val mb = 1048576L
        Live.setDevice(lPct, lStatus, lPlug, lMa, lW, lTemp, lRamFree / mb, lRamTot / mb, lIntFree / mb, lIntTot / mb, lCpu, currentHist)
    }

    private fun updateBattery() {
        val i: Intent? = act.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, 1) ?: 1
        val plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val temp = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val mv = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val health = i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 1) ?: 1
        val tech = i?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "?"
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1

        val bm = act.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        var raw = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0L
        if (raw == 0L || raw == Long.MIN_VALUE) raw = readLong("/sys/class/power_supply/battery/current_now") ?: 0L
        val ma = DeviceMath.currentMa(raw)
        val charging = status == 2

        lPct = pct; lStatus = DeviceMath.statusText(status); lPlug = DeviceMath.plugText(plugged)
        lMa = if (raw != 0L) ma else null
        lW = if (raw != 0L && mv > 0) DeviceMath.watts(ma, mv).toFloat() else null
        lTemp = if (temp >= 0) temp / 10f else null
        battBig.text = (if (pct >= 0) "$pct %" else "? %") + "   " + DeviceMath.statusText(status)
        val col = when {
            pct in 0..15 -> Color.rgb(0xC6, 0x28, 0x28)
            pct in 16..30 -> Color.rgb(0xEF, 0x8F, 0x00)
            else -> Color.rgb(0x2E, 0x7D, 0x32)
        }
        battBar.set(if (pct >= 0) pct / 100f else 0f, col)
        val sb = StringBuilder()
        sb.append("Quelle:      ").append(DeviceMath.plugText(plugged)).append('\n')
        if (raw != 0L) {
            sb.append(if (charging) "Ladestrom:   " else "Stromfluss:  ").append(ma).append(" mA")
            if (mv > 0) sb.append("  (").append(String.format(Locale.GERMANY, "%.1f", DeviceMath.watts(ma, mv))).append(" W)")
            sb.append('\n')
            if (charging) sb.append("Tempo:       ").append(DeviceMath.chargeSpeed(ma)).append('\n')
        } else sb.append("Stromfluss:  vom Gerät nicht gemeldet\n")
        if (mv > 0) sb.append("Spannung:    ").append(String.format(Locale.GERMANY, "%.2f V", mv / 1000.0)).append('\n')
        if (temp >= 0) sb.append("Temperatur:  ").append(String.format(Locale.GERMANY, "%.1f °C", temp / 10.0)).append('\n')
        sb.append("Zustand:     ").append(DeviceMath.healthText(health)).append("   ").append(tech)
        battInfo.text = sb.toString()

        currentHist.add(if (raw != 0L) ma.toFloat() else null)
        while (currentHist.size > 90) currentHist.removeAt(0)
        battGraph.series = listOf(SeriesGraphView.Series(
            if (charging) "Ladestrom in mA (letzte 3 min)" else "Stromfluss in mA (letzte 3 min)",
            Color.rgb(0x1E, 0x88, 0xE5), ArrayList(currentHist)))
    }

    private fun updateRam() {
        val am = act.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val total = mi.totalMem
        val used = total - mi.availMem
        lRamFree = mi.availMem; lRamTot = total
        ramBig.text = DeviceMath.fmtBytes(mi.availMem) + " frei von " + DeviceMath.fmtBytes(total)
        val f = fraction(used, total)
        ramBar.set(f, if (mi.lowMemory || f > 0.9f) Color.rgb(0xC6, 0x28, 0x28) else if (f > 0.75f) Color.rgb(0xEF, 0x8F, 0x00) else Color.rgb(0x00, 0x69, 0x5C))
        val rt = Runtime.getRuntime()
        ramInfo.text = "Belegt:       ${DeviceMath.fmtBytes(used)} (${(f * 100).toInt()} %)\n" +
            "Wenig Platz:  ${if (mi.lowMemory) "JA, Android räumt auf" else "nein"}\n" +
            "Diese App:    ${DeviceMath.fmtBytes(rt.totalMemory() - rt.freeMemory())}"
    }

    private fun stat(path: String): Pair<Long, Long>? = try {
        val s = StatFs(path)
        Pair(s.totalBytes, s.availableBytes)
    } catch (e: Exception) { null }

    private fun updateStorage() {
        val sb = StringBuilder()
        val internal = stat(Environment.getDataDirectory().path)
        if (internal != null) {
            sb.append("Intern:  ${DeviceMath.fmtBytes(internal.second)} frei von ${DeviceMath.fmtBytes(internal.first)}")
            lIntFree = internal.second; lIntTot = internal.first
            storBar.set(fraction(internal.first - internal.second, internal.first), Color.rgb(0x00, 0x69, 0x5C))
        } else sb.append("Intern:  nicht lesbar")
        val dirs = try { act.getExternalFilesDirs(null) } catch (e: Exception) { null }
        if (dirs != null && dirs.size > 1 && dirs[1] != null) {
            val sd = stat(dirs[1]!!.path)
            if (sd != null) sb.append("\nSD-Karte: ${DeviceMath.fmtBytes(sd.second)} frei von ${DeviceMath.fmtBytes(sd.first)}")
        }
        storInfo.text = sb.toString()
    }

    private fun updateCpu() {
        val n = Runtime.getRuntime().availableProcessors()
        val sb = StringBuilder("Kerne:   $n   (${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"})\n")
        var any = false
        val mhz = ArrayList<Int>()
        for (c in 0 until n) {
            val cur = readLong("/sys/devices/system/cpu/cpu$c/cpufreq/scaling_cur_freq")
            val max = readLong("/sys/devices/system/cpu/cpu$c/cpufreq/cpuinfo_max_freq")
            if (cur != null) {
                any = true
                mhz += (cur / 1000).toInt()
                sb.append("Kern $c:  ${DeviceMath.fmtMHz(cur)}")
                if (max != null) sb.append(" von ${DeviceMath.fmtMHz(max)}")
                sb.append('\n')
            } else if (c == 0) {
                sb.append("Takt:    vom System nicht freigegeben\n")
                break
            }
        }
        lCpu = mhz
        sb.append("Chip:    ${Build.HARDWARE}")
        cpuInfo.text = sb.toString().trimEnd()
    }

    private fun updateSecurity() {
        val cal = Calendar.getInstance()
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val patch = Build.VERSION.SECURITY_PATCH
        val bt = try { (act.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled } catch (_: Exception) { null }
        val usb = try { Settings.Global.getInt(act.contentResolver, Settings.Global.ADB_ENABLED, 0) != 0 } catch (_: Exception) { null }
        val crypt = try { (act.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).storageEncryptionStatus } catch (_: Exception) { -1 }
        val all = listOf(
            secPatch to SecurityCheck.patch(patch, y, m),
            secBt to SecurityCheck.bluetooth(bt, patch, y, m),
            secUsb to SecurityCheck.usbDebugging(usb),
            secCrypt to SecurityCheck.encryption(crypt)
        )
        for ((row, r) in all) row.set(r)
        secSum.text = SecurityCheck.summary(all.map { it.second })
    }

    private fun updateSystem() {
        val dm = act.resources.displayMetrics
        val patch = if (Build.VERSION.SDK_INT >= 23) Build.VERSION.SECURITY_PATCH else "?"
        sysInfo.text = "Android:   ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Patchstand: $patch\n" +
            "Modell:    ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Display:   ${dm.widthPixels} x ${dm.heightPixels} px, ${dm.densityDpi} dpi\n" +
            "Laufzeit:  ${DeviceMath.fmtUptime(SystemClock.elapsedRealtime())} seit dem Start"
    }
}
