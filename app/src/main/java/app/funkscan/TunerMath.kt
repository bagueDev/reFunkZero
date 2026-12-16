package app.funkscan

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Tonhöhenerkennung (YIN, vereinfacht) und Notenberechnung für das Stimmgerät. Reine Rechenlogik, nichts wird gespeichert. */
object TunerMath {
    class Note(val name: String, val cents: Int, val targetHz: Double, val midi: Int)

    private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Nächste Note zur Frequenz; Kammerton [a4] (Standard 440 Hz). Cent: negativ = zu tief, positiv = zu hoch. */
    fun note(hz: Double, a4: Double = 440.0): Note {
        val m = 69.0 + 12.0 * ln(hz / a4) / ln(2.0)
        val midi = m.roundToInt()
        val cents = ((m - midi) * 100.0).roundToInt()
        val name = NAMES[((midi % 12) + 12) % 12] + (Math.floorDiv(midi, 12) - 1)
        return Note(name, cents, a4 * 2.0.pow((midi - 69) / 12.0), midi)
    }

    /**
     * Grundfrequenz aus Rohsamples oder null (zu leise / kein klarer Ton).
     * Bereich etwa 50 bis 1200 Hz. Bei n = 2048 und 44,1 kHz reicht das Fenster für Töne ab etwa 60 Hz.
     */
    fun detectPitch(x: ShortArray, n: Int, sampleRate: Int, minRms: Double = 250.0): Double? {
        val w = n / 2
        if (w < 64) return null
        var e = 0.0
        for (i in 0 until n) e += x[i].toDouble() * x[i]
        if (sqrt(e / n) < minRms) return null
        val tauMin = maxOf(2, sampleRate / 1200)
        val tauMax = minOf(w - 1, sampleRate / 50)
        if (tauMax <= tauMin + 2) return null
        val d = DoubleArray(tauMax + 2)
        for (tau in 1..tauMax + 1) {
            if (tau + w > n) break
            var s = 0.0
            for (j in 0 until w) { val v = (x[j] - x[j + tau]).toDouble(); s += v * v }
            d[tau] = s
        }
        val cm = DoubleArray(tauMax + 2)
        var run = 0.0
        cm[0] = 1.0
        for (tau in 1..tauMax + 1) {
            run += d[tau]
            cm[tau] = if (run > 0) d[tau] * tau / run else 1.0
        }
        var best = -1
        var tau = tauMin
        while (tau <= tauMax) {
            if (cm[tau] < 0.15) {
                while (tau + 1 <= tauMax && cm[tau + 1] < cm[tau]) tau++
                best = tau
                break
            }
            tau++
        }
        if (best < 0) return null
        // parabolische Verfeinerung
        val a = cm[best - 1]; val b = cm[best]; val c = cm[best + 1]
        val den = a - 2 * b + c
        val shift = if (abs(den) > 1e-12) 0.5 * (a - c) / den else 0.0
        val t = best + shift.coerceIn(-1.0, 1.0)
        return sampleRate / t
    }

    /** Ruhige Anzeige: letzte Messwerte glätten (Median), damit die Nadel nicht zappelt. */
    class Smoother(private val size: Int = 5) {
        private val v = ArrayList<Double>()
        fun add(hz: Double): Double {
            v.add(hz); if (v.size > size) v.removeAt(0)
            return v.sorted()[v.size / 2]
        }
        fun clear() = v.clear()
    }
}
