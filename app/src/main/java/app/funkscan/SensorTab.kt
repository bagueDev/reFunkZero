package app.funkscan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.hardware.Camera
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

@Suppress("DEPRECATION")
class SensorTab(private val act: Activity) : Tab {
    override val title = "Sensor"

    private val sm = act.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val handler = Handler(Looper.getMainLooper())
    private var mode = 0
    private var active = false

    // ---- Oberfläche ----
    private val modeButtons = ArrayList<TextView>()
    private val modeBar = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        listOf("Magnetfeld", "Höhe", "IR-Kamera", "Schall").forEachIndexed { i, t ->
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
    private val status = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.MONOSPACE
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(4))
    }
    private val levelView = TextView(act).apply {
        textSize = 16f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(act.dp(12), act.dp(8), act.dp(12), act.dp(8))
        visibility = View.GONE
    }

    private fun levelColor(rank: Int) = when (rank) {
        0 -> Color.rgb(0x60, 0x7D, 0x8B)
        1 -> Color.rgb(0x2E, 0x7D, 0x32)
        2 -> Color.rgb(0x9E, 0x9D, 0x24)
        3 -> Color.rgb(0xEF, 0x8F, 0x00)
        4 -> Color.rgb(0xC6, 0x28, 0x28)
        else -> Color.rgb(0x6A, 0x1B, 0x9A)
    }

    private val zeroBtn = Button(act).apply { text = "Nullen"; setOnClickListener { zero() } }
    private val soundBtn = Button(act).apply { text = "Ton: aus"; setOnClickListener { toggleSound() } }
    private val camBtn = Button(act).apply {
        text = "Kamera: vorn"
        setOnClickListener {
            useFront = !useFront
            text = if (useFront) "Kamera: vorn" else "Kamera: hinten"
            stopCamera()
            update()
        }
    }
    private val buttons = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(zeroBtn, LinearLayout.LayoutParams(0, -2, 1f))
        addView(soundBtn, LinearLayout.LayoutParams(0, -2, 1f))
        addView(camBtn, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private val graph = SeriesGraphView(act).apply { autoRange = true }

    // ---- Schall ----
    private val soundGraph = SeriesGraphView(act).apply { yMin = 10f; yMax = 100f; emptyText = "Warte auf Mikrofon …" }
    private val spec = SpectrogramView(act)
    private val soundBox = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(soundGraph, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(spec, LinearLayout.LayoutParams(-1, 0, 1f))
    }
    private val soundResetBtn = Button(act).apply { text = "Reset"; setOnClickListener { resetSound() } }
    private val calBtn = Button(act).apply { text = "Eichen"; setOnClickListener { calibrateDialog() } }
    private val mapBtn = Button(act).apply { text = "Karte: aus"; setOnClickListener { toggleMap() } }
    private val soundButtons = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        for (b in listOf(soundResetBtn, calBtn, mapBtn)) addView(b, LinearLayout.LayoutParams(0, -2, 1f))
    }
    private val tex = TextureView(act)
    private val camBox = FrameLayout(act).apply { addView(tex, FrameLayout.LayoutParams(-1, -1)) }

    /** Bedienelemente: im Querformat links in einer scrollbaren Spalte (Finger und Stift), im Hochformat oben. */
    private val controls = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(modeBar)
        addView(levelView)
        addView(status)
        addView(buttons)
        addView(soundButtons)
    }
    private val controlsScroll = ScrollView(act).apply { addView(controls); isFillViewport = false }
    private val content = FrameLayout(act).apply {
        addView(graph, FrameLayout.LayoutParams(-1, -1))
        addView(camBox, FrameLayout.LayoutParams(-1, -1))
        addView(soundBox, FrameLayout.LayoutParams(-1, -1))
    }

    /** Wechselt beim Drehen zwischen Hoch- (untereinander) und Querformat (nebeneinander). */
    private inner class Adaptive : LinearLayout(act) {
        private var land: Boolean? = null
        init {
            addView(controlsScroll)
            addView(content)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            val l = resources.displayMetrics.let { it.widthPixels > it.heightPixels }
            if (l == land) return
            land = l
            if (l) {
                orientation = HORIZONTAL
                controlsScroll.layoutParams = LayoutParams(0, -1, 0.46f)
                content.layoutParams = LayoutParams(0, -1, 0.54f)
            } else {
                orientation = VERTICAL
                controlsScroll.layoutParams = LayoutParams(-1, -2)
                content.layoutParams = LayoutParams(-1, 0, 1f)
            }
            requestLayout()
        }
    }

    override val view: View = Adaptive()

    init {
        tex.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) { texReady = true; update() }
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean { texReady = false; stopCamera(); return true }
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
        }
        setMode(0)
    }

    private fun setMode(m: Int) {
        mode = m
        modeButtons.forEachIndexed { i, b ->
            b.setBackgroundColor(if (i == m) Color.rgb(0x00, 0x69, 0x5C) else Color.rgb(0xDD, 0xDD, 0xDD))
            b.setTextColor(if (i == m) Color.WHITE else Color.DKGRAY)
        }
        graph.visibility = if (m == 0 || m == 1) View.VISIBLE else View.GONE
        levelView.visibility = if (m == 0 || m == 3) View.VISIBLE else View.GONE
        camBox.visibility = if (m == 2) View.VISIBLE else View.GONE
        soundBox.visibility = if (m == 3) View.VISIBLE else View.GONE
        soundButtons.visibility = if (m == 3) View.VISIBLE else View.GONE
        buttons.visibility = if (m == 3) View.GONE else View.VISIBLE
        zeroBtn.visibility = if (m == 2) View.GONE else View.VISIBLE
        soundBtn.visibility = if (m == 0) View.VISIBLE else View.GONE
        camBtn.visibility = if (m == 2) View.VISIBLE else View.GONE
        status.text = ""
        update()
    }

    override fun setActive(resumed: Boolean, selected: Boolean) {
        active = resumed && selected
        update()
    }

    /** Startet genau das, was im aktuellen Modus gebraucht wird, und stoppt den Rest. */
    private fun update() {
        sm.unregisterListener(sensorListener)
        if (!active) {
            stopCamera(); stopGeiger(); stopAudio()
            return
        }
        if (mode != 3) stopAudio()
        when (mode) {
            0 -> {
                stopCamera()
                val s = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
                if (s == null) status.text = "Kein Magnetfeldsensor vorhanden."
                else sm.registerListener(sensorListener, s, SensorManager.SENSOR_DELAY_UI)
                if (soundOn) startGeiger() else stopGeiger()
            }
            1 -> {
                stopCamera(); stopGeiger()
                val s = sm.getDefaultSensor(Sensor.TYPE_PRESSURE)
                if (s == null) status.text = "Kein Drucksensor (Barometer) vorhanden."
                else sm.registerListener(sensorListener, s, SensorManager.SENSOR_DELAY_UI)
            }
            2 -> {
                stopGeiger()
                startCamera()
            }
            else -> {
                stopCamera(); stopGeiger()
                startAudio()
            }
        }
    }

    // ---- Magnetfeld ----
    private val magHist = ArrayList<Float?>()
    private var magSmooth: Float? = null
    private var magBase: Float? = null
    private var delta = 0f
    private var soundOn = false
    private var tone: ToneGenerator? = null
    private var nextTick = 0L

    // ---- Barometer ----
    private val altHist = ArrayList<Float?>()
    private var presSmooth: Float? = null
    private var p0: Float? = null
    private var lastAltSample = 0L

    private val sensorListener = object : SensorEventListener {
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        override fun onSensorChanged(e: SensorEvent) {
            when (e.sensor.type) {
                Sensor.TYPE_MAGNETIC_FIELD -> onMag(SensorMath.magnitude(e.values[0], e.values[1], e.values[2]))
                Sensor.TYPE_PRESSURE -> onPressure(e.values[0])
            }
        }
    }

    private fun onMag(b: Float) {
        val s = magSmooth?.let { it * 0.7f + b * 0.3f } ?: b
        magSmooth = s
        if (magBase == null) magBase = s
        delta = s - magBase!!
        magHist.add(s)
        if (magHist.size > 300) magHist.removeAt(0)
        val lvl = MagLevels.of(s)
        val col = levelColor(lvl.rank)
        graph.series = listOf(SeriesGraphView.Series("Feldstärke in µT (Erdfeld normal: 25 bis 65)", col, ArrayList(magHist)))
        levelView.text = lvl.name
        levelView.setBackgroundColor(col)
        Live.setMag(s, magHist, lvl.name)
        status.text = String.format(
            java.util.Locale.US,
            "Feld: %.1f µT\nZum Nullpunkt: %+.1f µT\n%s",
            s, delta,
            if (abs(delta) >= 10f) "Starke Änderung!"
            else "Bewege das Handy langsam, Metall und Magnete lenken das Feld ab."
        )
    }

    private fun onPressure(p: Float) {
        val s = presSmooth?.let { it * 0.85f + p * 0.15f } ?: p
        presSmooth = s
        if (p0 == null) p0 = s
        val rel = SensorMath.altitude(p0!!, s)
        val now = System.currentTimeMillis()
        if (now - lastAltSample >= 1000) {
            lastAltSample = now
            altHist.add(rel)
            if (altHist.size > 600) altHist.removeAt(0)
        }
        graph.series = listOf(SeriesGraphView.Series("Höhe relativ zum Start in m (letzte 10 min)", Color.rgb(0x43, 0xA0, 0x47), ArrayList(altHist)))
        status.text = String.format(
            java.util.Locale.US,
            "Luftdruck: %.2f hPa\nHöhe relativ zum Start: %+.1f m\nNach Normaldruck: %.0f m (ungenau, wetterabhängig)",
            s, rel, SensorMath.altitude(1013.25f, s)
        )
        if (Live.on) Live.setAlt(s, rel, SensorMath.altitude(1013.25f, s), altHist)
    }

    private fun zero() {
        when (mode) {
            0 -> { magBase = magSmooth; magHist.clear() }
            1 -> { p0 = presSmooth; altHist.clear() }
        }
    }

    private fun toggleSound() {
        soundOn = !soundOn
        soundBtn.text = if (soundOn) "Ton: an" else "Ton: aus"
        update()
    }

    private val geiger = object : Runnable {
        override fun run() {
            if (!active || mode != 0 || !soundOn) return
            val iv = SensorMath.tickIntervalMs(delta)
            val now = System.currentTimeMillis()
            if (iv != null && now >= nextTick) {
                try { tone?.startTone(ToneGenerator.TONE_DTMF_1, 15) } catch (_: Exception) {}
                nextTick = now + iv
            }
            handler.postDelayed(this, 25)
        }
    }

    private fun startGeiger() {
        if (tone == null) tone = try { ToneGenerator(AudioManager.STREAM_MUSIC, 70) } catch (_: Exception) { null }
        handler.removeCallbacks(geiger)
        handler.post(geiger)
    }

    private fun stopGeiger() {
        handler.removeCallbacks(geiger)
        tone?.release()
        tone = null
    }

    // ---- Schall (Mikrofon wird nur ausgewertet, nichts aufgenommen oder gespeichert) ----
    private val prefs = act.getSharedPreferences("sound", Context.MODE_PRIVATE)
    private var cal = prefs.getFloat("cal2", 90f) // dBFS(A) + cal = geschätzte dB(A)
    private var rawSmooth: Float? = null // dBFS(A) ohne Eichwert, geglättet
    private var audio: AudioAnalyzer? = null
    private var askedMic = false
    private var mapOn = false
    private val soundHist = ArrayList<Float?>()
    private var lastSoundSample = 0L
    private var lastNoiseLog = 0L
    private var smoothDb: Float? = null
    private var audioStart = 0L
    private var soundMin = Float.MAX_VALUE
    private var soundMax = -Float.MAX_VALUE
    private var energySum = 0.0
    private var energyN = 0L

    private fun startAudio() {
        if (audio != null) return
        if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Mikrofon-Berechtigung nötig. Es wird nur der Pegel berechnet, nichts aufgenommen oder gespeichert."
            if (!askedMic) { askedMic = true; act.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3) }
            return
        }
        val a = AudioAnalyzer(
            onFrame = { f -> handler.post { if (active && mode == 3) onSound(f) } },
            onError = { m -> handler.post { status.text = m; audio = null } }
        )
        audio = a
        audioStart = System.currentTimeMillis()
        smoothDb = null
        rawSmooth = null
        levelView.text = "Schall: Messung startet …"
        levelView.setBackgroundColor(levelColor(0))
        a.start()
    }

    private fun stopAudio() {
        audio?.stop()
        audio = null
    }

    private fun resetSound() {
        soundMin = Float.MAX_VALUE; soundMax = -Float.MAX_VALUE; energySum = 0.0; energyN = 0
        soundHist.clear(); spec.clear()
    }

    private fun calibrateDialog() {
        val raw = rawSmooth
        if (raw == null) {
            Toast.makeText(act, "Noch kein Messwert, bitte kurz warten.", Toast.LENGTH_SHORT).show()
            return
        }
        val input = android.widget.EditText(act).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = "z. B. 62"
            setSingleLine()
        }
        val box = LinearLayout(act).apply { setPadding(act.dp(20), act.dp(8), act.dp(20), 0); addView(input, LinearLayout.LayoutParams(-1, -2)) }
        android.app.AlertDialog.Builder(act)
            .setTitle("Auf Referenzwert eichen")
            .setMessage("Halte das Handy direkt neben das Referenzgerät, bei gleichmäßigem Geräusch von 50 bis 80 dB (Sprechen oder Musik). Gib den dort angezeigten Wert in dB ein. Aktuell: ${String.format(java.util.Locale.US, "%.0f", raw + cal)} dB(A)")
            .setView(box)
            .setPositiveButton("Eichen") { _, _ ->
                val ref = input.text.toString().replace(',', '.').toFloatOrNull()
                val off = if (ref == null) null else Calibration.offset(ref, rawSmooth ?: raw)
                if (off == null) {
                    Toast.makeText(act, "Ungültiger Wert (erlaubt: 20 bis 130 dB) oder Messwert zu leise.", Toast.LENGTH_LONG).show()
                } else {
                    cal = off
                    prefs.edit().putFloat("cal2", cal).apply()
                    smoothDb = null
                    resetSound()
                    Toast.makeText(act, String.format(java.util.Locale.US, "Geeicht: Versatz %.1f dB", cal), Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton("Standard") { _, _ ->
                cal = 90f
                prefs.edit().putFloat("cal2", cal).apply()
                smoothDb = null
                resetSound()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun toggleMap() {
        mapOn = !mapOn
        mapBtn.text = if (mapOn) "Karte: an" else "Karte: aus"
        if (mapOn) Toast.makeText(act, "Pegel werden mit GPS-Position im Export gespeichert (keine Tonaufnahme)", Toast.LENGTH_LONG).show()
    }

    private fun onSound(f: AudioMath.Frame) {
        if (System.currentTimeMillis() - audioStart < 1000) return // Einschwingen des Mikrofons ignorieren
        rawSmooth = rawSmooth?.let { it * 0.8f + f.dbA * 0.2f } ?: f.dbA
        val db = (f.dbA + cal).coerceIn(0f, 140f)
        val s = smoothDb?.let { it * 0.8f + db * 0.2f } ?: db
        smoothDb = s
        spec.addFrame(f.spectrumDb)
        val now = System.currentTimeMillis()
        if (now - lastSoundSample >= 250) {
            lastSoundSample = now
            soundHist.add(s)
            if (soundHist.size > 240) soundHist.removeAt(0)
            if (s < soundMin) soundMin = s
            if (s > soundMax) soundMax = s
            energySum += Math.pow(10.0, s / 10.0)
            energyN++
            val lvl = SoundLevels.of(s)
            val col = levelColor(lvl.rank)
            Live.setSound(s, soundHist, f.spectrumDb, f.peakHz, lvl.name, prefs.contains("cal2"))
            soundGraph.series = listOf(SeriesGraphView.Series("Pegel in dB(A), geschätzt (letzte Minute)", col, ArrayList(soundHist)))
            levelView.text = String.format(java.util.Locale.US, "%.0f dB(A)  %s", s, lvl.name)
            levelView.setBackgroundColor(col)
            val leq = if (energyN > 0) (10.0 * Math.log10(energySum / energyN)).toFloat() else s
            val tone = if (f.peakDb > -60f && f.peakHz > 40f) {
                val (n, c) = AudioMath.noteName(f.peakHz.toDouble())
                String.format(java.util.Locale.US, "Stärkster Ton: %.0f Hz (%s, %+d Cent)", f.peakHz, n, c)
            } else "Stärkster Ton: kein klarer Ton"
            status.text = String.format(
                java.util.Locale.US,
                "Min %.0f  Mittel %.0f  Max %.0f dB(A)\n%s\n%s\n%s Mikrofone dämpfen Ultraschall oft.",
                soundMin, leq, soundMax, tone,
                if (f.ultrasound) String.format(java.util.Locale.US, "ULTRASCHALL erkannt bei ca. %.1f kHz", f.ultraHz / 1000f) else "Kein Ultraschall (ab 17 kHz)",
                if (prefs.contains("cal2")) String.format(java.util.Locale.US, "Geeicht (Versatz %.1f dB).", cal) else "Ungeeicht (±5 bis 10 dB)."
            )
        }
        if (mapOn && now - lastNoiseLog >= 2000) {
            lastNoiseLog = now
            LogStore.addNoise(NoiseObs(now, s, LogStore.currentPos()))
        }
    }

    // ---- IR-Kamera (Vorschau nur auf dem Bildschirm, es wird nichts gespeichert) ----
    private var camera: Camera? = null
    private var useFront = true
    private var texReady = false
    private var askedCam = false
    private var prevMax = 0
    private var camRot = 0
    private val risesAt = ArrayList<Long>()

    private fun startCamera() {
        if (camera != null) return
        if (act.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Kamera-Berechtigung nötig. Die Vorschau wird nur angezeigt, nichts wird gespeichert."
            if (!askedCam) { askedCam = true; act.requestPermissions(arrayOf(Manifest.permission.CAMERA), 2) }
            return
        }
        if (!texReady) return
        val facing = if (useFront) Camera.CameraInfo.CAMERA_FACING_FRONT else Camera.CameraInfo.CAMERA_FACING_BACK
        val info = Camera.CameraInfo()
        var id = -1
        for (i in 0 until Camera.getNumberOfCameras()) {
            Camera.getCameraInfo(i, info)
            if (info.facing == facing) { id = i; break }
        }
        if (id < 0) { status.text = "Diese Kamera ist nicht vorhanden."; return }
        var cam: Camera? = null
        try {
            cam = Camera.open(id)
            val p = cam.parameters
            val size = p.supportedPreviewSizes.minByOrNull { abs(it.width * it.height - 640 * 480) }!!
            p.setPreviewSize(size.width, size.height)
            cam.parameters = p
            val rot = displayOrientation(info)
            camRot = rot
            cam.setDisplayOrientation(rot)
            cam.setPreviewTexture(tex.surfaceTexture)
            cam.setPreviewCallback { data, _ -> analyze(data, size.width, size.height) }
            cam.startPreview()
            camera = cam
            layoutTexture(if (rot % 180 == 90) size.height else size.width, if (rot % 180 == 90) size.width else size.height)
            status.text = "Kamera ${if (useFront) "vorn" else "hinten"}, ${size.width}x${size.height}"
        } catch (e: Exception) {
            try { cam?.release() } catch (_: Exception) {}
            camera = null
            status.text = "Kamera nicht verfügbar: ${e.message}"
        }
    }

    private fun displayOrientation(info: Camera.CameraInfo): Int {
        val degrees = when (act.windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) (360 - (info.orientation + degrees) % 360) % 360
        else (info.orientation - degrees + 360) % 360
    }

    private fun layoutTexture(dispW: Int, dispH: Int) {
        camBox.post {
            val bw = camBox.width
            val bh = camBox.height
            if (bw <= 0 || bh <= 0) return@post
            var w = bw
            var h = bw * dispH / dispW
            if (h > bh) { h = bh; w = bh * dispW / dispH }
            tex.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER)
        }
    }

    private fun analyze(data: ByteArray, w: Int, h: Int) {
        var max = 0
        var sum = 0L
        var n = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val v = data[y * w + x].toInt() and 0xFF
                if (v > max) max = v
                sum += v
                n++
                x += 4
            }
            y += 4
        }
        val mean = if (n > 0) (sum / n).toInt() else 0
        val now = System.currentTimeMillis()
        if (max - prevMax > 60) risesAt.add(now)
        prevMax = max
        risesAt.removeAll { now - it > 2000 }
        val spot = max >= 200 && max - mean > 90
        if (Live.camDue()) {
            try {
                val bo = java.io.ByteArrayOutputStream()
                android.graphics.YuvImage(data, android.graphics.ImageFormat.NV21, w, h, null)
                    .compressToJpeg(android.graphics.Rect(0, 0, w, h), 55, bo)
                Live.setCam(bo.toByteArray(), w, h, camRot, useFront, max, mean, spot)
            } catch (_: Exception) {
            }
        }
        status.text = "Kamera ${if (useFront) "vorn" else "hinten"}\n" +
            "Spitze $max/255, Mittel $mean\n" +
            (if (spot) "Heller Punkt erkannt (IR-LED, Lampe oder Reflex)" else "Kein heller Punkt") +
            "\nHelligkeitssprünge in 2 s: ${risesAt.size}"
    }

    private fun stopCamera() {
        try {
            camera?.setPreviewCallback(null)
            camera?.stopPreview()
            camera?.release()
        } catch (_: Exception) {
        }
        camera = null
        Live.clearCam()
    }
}
