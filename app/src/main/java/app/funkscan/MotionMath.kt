package app.funkscan

import kotlin.math.abs

/**
 * Bewegungszähler: vergleicht grobe Helligkeitsraster. Es werden nur Zahlen und Zeitpunkte gehalten,
 * nie Bilder. Reine Rechenlogik ohne Android-Klassen.
 */
class MotionCounter(
    /** Mindeständerung eines Rasterpunkts (0..255), ab der er als verändert gilt. */
    var pixelDelta: Int = 28,
    /** Anteil veränderter Punkte (0..1), ab dem eine Bewegung zählt (Mindestgröße). */
    var minArea: Float = 0.02f,
    /** Pause nach einem Ereignis in ms, damit ein Vorgang nicht mehrfach zählt. */
    var pauseMs: Long = 3000
) {
    var count = 0
        private set
    val events = ArrayList<Long>()
    var lastFraction = 0f
        private set
    /** true, solange gerade Bewegung im Bild ist. */
    var moving = false
        private set
    private var bg: FloatArray? = null
    private var frames = 0
    private var lastEvent = -1L

    fun reset() { count = 0; events.clear(); bg = null; frames = 0; lastEvent = -1L; moving = false; lastFraction = 0f }

    /** Neuer Vergleichshintergrund (z. B. nach Kamerawechsel); Zähler bleibt. */
    fun rebase() { bg = null; frames = 0; moving = false }

    /** Verarbeitet ein Raster; gibt true zurück, wenn dieses Bild ein neues Ereignis auslöst. */
    fun onFrame(grid: IntArray, nowMs: Long): Boolean {
        val b = bg
        if (b == null || b.size != grid.size) {
            bg = FloatArray(grid.size) { grid[it].toFloat() }
            frames = 1
            return false
        }
        var changed = 0
        for (i in grid.indices) if (abs(grid[i] - b[i]) > pixelDelta) changed++
        val f = changed.toFloat() / grid.size
        lastFraction = f
        frames++
        // Hintergrund langsam nachziehen (Licht, Schatten); bei Bewegung langsamer
        val alpha = if (f > minArea) 0.01f else 0.08f
        for (i in grid.indices) b[i] += (grid[i] - b[i]) * alpha
        if (frames < 30) return false // Einschwingen der Kamera (Belichtung)
        // Fast das ganze Bild verändert: Licht an/aus oder Kamera bewegt, keine Bewegung im Bild
        if (f > 0.6f) {
            for (i in grid.indices) b[i] = grid[i].toFloat()
            moving = false
            return false
        }
        val now = f >= minArea
        val fired = now && !moving && (lastEvent < 0 || nowMs - lastEvent >= pauseMs)
        moving = now
        if (fired) {
            count++
            lastEvent = nowMs
            events.add(nowMs)
            if (events.size > 5000) events.removeAt(0)
        }
        return fired
    }

    companion object {
        /** Verkleinert ein NV21-Bild (nur Helligkeit) auf ein Raster mit Schrittweite [step]. */
        fun grid(data: ByteArray, w: Int, h: Int, step: Int = 8): IntArray {
            val gw = w / step
            val gh = h / step
            val g = IntArray(gw * gh)
            for (y in 0 until gh) for (x in 0 until gw) {
                var s = 0
                for (dy in 0 until step step 2) for (dx in 0 until step step 2) s += data[(y * step + dy) * w + x * step + dx].toInt() and 0xFF
                g[y * gw + x] = s / ((step / 2) * (step / 2))
            }
            return g
        }

        /** Ereignisse je Stunde der letzten [hours] Stunden; Index 0 = älteste, letzter Wert = laufende Stunde. */
        fun perHour(events: List<Long>, nowMs: Long, hours: Int = 24): IntArray {
            val out = IntArray(hours)
            val hour = 3_600_000L
            for (t in events) {
                val back = ((nowMs - t) / hour).toInt()
                if (t <= nowMs && back in 0 until hours) out[hours - 1 - back]++
            }
            return out
        }
    }
}
