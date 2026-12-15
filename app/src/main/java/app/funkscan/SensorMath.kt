package app.funkscan

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/** Reine Rechenfunktionen für Sensor- und Radaranzeigen (ohne Android-Abhängigkeit, daher testbar). */
object SensorMath {
    fun magnitude(x: Float, y: Float, z: Float): Float = sqrt(x * x + y * y + z * z)

    /** Zeit bis zum nächsten Geiger-Tick bei Abweichung delta (µT). null = Stille (unter der Schwelle). */
    fun tickIntervalMs(deltaMicroTesla: Float): Long? {
        val d = abs(deltaMicroTesla)
        if (d < 2f) return null
        val perSecond = (d * 0.8f).coerceAtMost(30f)
        return (1000f / perSecond).toLong()
    }

    /** Höhenunterschied in Metern zwischen Referenzdruck p0 und aktuellem Druck p (beide hPa), Standardatmosphäre. */
    fun altitude(p0: Float, p: Float): Float = 44330f * (1f - (p / p0).toDouble().pow(1.0 / 5.255).toFloat())

    /** Schöner Rasterabstand (1, 2, 5 mal Zehnerpotenz) für den gewünschten Abstand. */
    fun niceStep(raw: Float): Float {
        if (raw <= 0f || raw.isNaN()) return 1f
        val exp = Math.floor(log10(raw.toDouble())).toInt()
        val base = 10.0.pow(exp)
        val f = raw / base
        val nice = when {
            f <= 1.0 -> 1.0
            f <= 2.0 -> 2.0
            f <= 5.0 -> 5.0
            else -> 10.0
        }
        return (nice * base).toFloat()
    }

    /** Anzahl Rasterlinien, nur zur Kontrolle in Tests. */
    fun gridCount(lo: Float, hi: Float, step: Float): Int = (Math.floor((hi / step).toDouble()) - ceil((lo / step).toDouble()) + 1).toInt()
}

/** Stufe der Gesamtfeldstärke. rank 0 = unter Erdfeld, 1 = normal, 2 = leicht erhöht, 3 = erhöht, 4 = starke Quelle, 5 = sehr starke Quelle. */
data class MagLevel(val rank: Int, val name: String)

object MagLevels {
    fun of(microTesla: Float): MagLevel = when {
        microTesla < 25f -> MagLevel(0, "Unter Erdfeld (Sensor oder Abschirmung prüfen)")
        microTesla <= 65f -> MagLevel(1, "Erdfeld normal")
        microTesla <= 100f -> MagLevel(2, "Leicht erhöht")
        microTesla <= 200f -> MagLevel(3, "Erhöht")
        microTesla <= 1000f -> MagLevel(4, "Starke Quelle")
        else -> MagLevel(5, "Sehr starke Quelle")
    }
}

object RadarMath {
    /** Fester Winkel (0..359 Grad) pro Gerät. Das Signal verrät nur die ungefähre Entfernung, nicht die Richtung. */
    fun angleDeg(address: String): Float = ((address.hashCode() and 0x7fffffff) % 360).toFloat()

    /** Radius 0.05..1.0 aus dem Signalpegel: -35 dBm ganz innen, -100 dBm ganz außen. */
    fun radius(rssi: Float): Float = ((-35f - rssi) / 65f).coerceIn(0.05f, 1f)
}
