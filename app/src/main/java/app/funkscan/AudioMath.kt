package app.funkscan

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Reine Audio-Auswertung ohne Android-Abhängigkeit (FFT, A-Bewertung, Tonhöhe, Ultraschall). */
object AudioMath {
    class Frame(
        val rmsDb: Float,          // Pegel im Zeitbereich in dBFS (Vollaussteuerung = 0)
        val dbA: Float,            // A-bewerteter Pegel in dBFS(A)
        val spectrumDb: FloatArray, // Betragsspektrum in dB, 0 dB = Sinus mit Vollaussteuerung
        val peakHz: Float,
        val peakDb: Float,
        val ultrasound: Boolean,
        val ultraHz: Float
    )

    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                val half = len / 2
                for (k in 0 until half) {
                    val ur = re[i + k]
                    val ui = im[i + k]
                    val vr = re[i + k + half] * cr - im[i + k + half] * ci
                    val vi = re[i + k + half] * ci + im[i + k + half] * cr
                    re[i + k] = ur + vr
                    im[i + k] = ui + vi
                    re[i + k + half] = ur - vr
                    im[i + k + half] = ui - vi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** A-Bewertung nach IEC 61672 in dB. */
    fun aWeightingDb(f: Double): Double {
        if (f <= 0.0) return -200.0
        val f2 = f * f
        val ra = (12194.0 * 12194.0 * f2 * f2) /
            ((f2 + 20.6 * 20.6) * sqrt((f2 + 107.7 * 107.7) * (f2 + 737.9 * 737.9)) * (f2 + 12194.0 * 12194.0))
        return 20.0 * log10(ra) + 2.0
    }

    private val windows = HashMap<Int, DoubleArray>()

    fun analyze(samples: ShortArray, n: Int, sampleRate: Int): Frame {
        val w = windows.getOrPut(n) { DoubleArray(n) { 0.5 - 0.5 * cos(2.0 * PI * it / (n - 1)) } }
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        var sumSq = 0.0
        for (i in 0 until n) {
            val x = samples[i] / 32768.0
            sumSq += x * x
            re[i] = x * w[i]
        }
        val rmsDb = (20.0 * log10(max(sqrt(sumSq / n), 1e-9))).toFloat()
        fft(re, im)

        val half = n / 2
        val spec = FloatArray(half)
        var msA = 0.0
        val binHz = sampleRate.toDouble() / n
        for (k in 1 until half) {
            val p = re[k] * re[k] + im[k] * im[k]
            spec[k] = (10.0 * log10(p / (n.toDouble() * n / 16.0) + 1e-12)).toFloat()
            val ms = 2.0 * p / (n.toDouble() * n) / 0.375
            msA += ms * 10.0.pow(aWeightingDb(k * binHz) / 10.0)
        }
        spec[0] = spec[1]
        val dbA = (10.0 * log10(max(msA, 1e-12))).toFloat()

        // Spitzenfrequenz mit parabolischer Interpolation (ohne die tiefsten Bins)
        var pk = 2
        for (k in 2 until half - 1) if (spec[k] > spec[pk]) pk = k
        val y0 = spec[pk - 1]; val y1 = spec[pk]; val y2 = spec[pk + 1]
        val den = y0 - 2f * y1 + y2
        val delta = if (den != 0f) (0.5f * (y0 - y2) / den).coerceIn(-0.5f, 0.5f) else 0f
        val peakHz = ((pk + delta) * binHz).toFloat()

        // Ultraschall: deutlicher Spitzenwert über 17 kHz
        val kU = ceil(17000.0 / binHz).toInt()
        var up = -1000f
        var uk = kU
        var sum = 0.0
        var cnt = 0
        for (k in kU until half) {
            if (spec[k] > up) { up = spec[k]; uk = k }
            sum += spec[k]; cnt++
        }
        val meanU = if (cnt > 0) sum / cnt else 0.0
        val ultra = cnt > 0 && up - meanU > 20.0 && up > -70f
        return Frame(rmsDb, dbA, spec, peakHz, y1, ultra, (uk * binHz).toFloat())
    }

    private val NOTES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Notenname mit Oktave und Abweichung in Cent, Kammerton A4 = 440 Hz. */
    fun noteName(hz: Double): Pair<String, Int> {
        val m = 69.0 + 12.0 * ln(hz / 440.0) / ln(2.0)
        val midi = m.roundToInt()
        val cents = ((m - midi) * 100.0).roundToInt()
        return (NOTES[((midi % 12) + 12) % 12] + (Math.floorDiv(midi, 12) - 1)) to cents
    }
}

object Calibration {
    /** Versatz, der den gemessenen dBFS(A)-Wert auf den Referenzwert hebt. Null bei unsinnigen Eingaben. */
    fun offset(refDb: Float, measuredDbfsA: Float): Float? {
        if (refDb.isNaN() || refDb < 20f || refDb > 130f) return null
        if (measuredDbfsA.isNaN() || measuredDbfsA < -110f || measuredDbfsA > 3f) return null
        val o = refDb - measuredDbfsA
        return if (o in 40f..160f) o else null
    }
}

data class SoundLevel(val rank: Int, val name: String)

object SoundLevels {
    fun of(db: Float): SoundLevel = when {
        db < 40f -> SoundLevel(0, "Ruhig (Flüstern, Bibliothek)")
        db < 60f -> SoundLevel(1, "Normal (Wohnung, leises Gespräch)")
        db < 75f -> SoundLevel(2, "Laut (Gespräch, Straße)")
        db < 85f -> SoundLevel(3, "Sehr laut (Staubsauger, Hauptstraße)")
        db < 100f -> SoundLevel(4, "Gehörschädigend bei Dauer (Rasenmäher)")
        else -> SoundLevel(5, "Gefährlich (Konzert, Presslufthammer)")
    }
}
