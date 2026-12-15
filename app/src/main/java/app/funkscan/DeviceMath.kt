package app.funkscan

import java.util.Locale
import kotlin.math.abs

/** Reine Rechen- und Textfunktionen für den Tab "Gerät" (ohne Android-Klassen, damit sie testbar sind). */
object DeviceMath {
    // Werte von BatteryManager, hier als Zahlen, damit der Unit-Test ohne Android läuft.
    const val PLUGGED_AC = 1
    const val PLUGGED_USB = 2
    const val PLUGGED_WIRELESS = 4

    /** Rohwert des Akkustroms in mA (Betrag). Android meldet µA, manche Geräte (Samsung) melden mA. */
    fun currentMa(raw: Long): Int {
        val a = abs(raw)
        return if (a >= 20000) (a / 1000).toInt() else a.toInt()
    }

    fun fmtBytes(b: Long): String {
        if (b < 0) return "?"
        val gb = b / 1073741824.0
        val mb = b / 1048576.0
        return when {
            gb >= 1.0 -> String.format(Locale.GERMANY, "%.1f GB", gb)
            else -> String.format(Locale.GERMANY, "%.0f MB", mb)
        }
    }

    fun fmtUptime(ms: Long): String {
        val min = ms / 60000
        val d = min / 1440
        val h = (min % 1440) / 60
        val m = min % 60
        return when {
            d > 0 -> "$d T $h h $m min"
            h > 0 -> "$h h $m min"
            else -> "$m min"
        }
    }

    fun plugText(plugged: Int): String = when {
        plugged and PLUGGED_WIRELESS != 0 -> "kabellos"
        plugged and PLUGGED_AC != 0 -> "Netzteil"
        plugged and PLUGGED_USB != 0 -> "USB (z. B. PC-Anschluss)"
        else -> "nicht angeschlossen"
    }

    fun statusText(status: Int): String = when (status) {
        2 -> "lädt"
        3 -> "entlädt"
        4 -> "lädt nicht"
        5 -> "voll"
        else -> "unbekannt"
    }

    fun healthText(h: Int): String = when (h) {
        2 -> "gut"
        3 -> "überhitzt"
        4 -> "defekt"
        5 -> "Überspannung"
        6 -> "Fehler"
        7 -> "kalt"
        else -> "unbekannt"
    }

    /** Einordnung der Ladegeschwindigkeit; nur sinnvoll, wenn gerade geladen wird. */
    fun chargeSpeed(ma: Int): String = when {
        ma < 300 -> "sehr langsam"
        ma <= 700 -> "langsam (typisch für USB am PC)"
        ma <= 1300 -> "normal"
        else -> "schnell"
    }

    /** Leistung in Watt aus mA und mV. */
    fun watts(ma: Int, mv: Int): Double = ma / 1000.0 * mv / 1000.0

    fun fmtMHz(khz: Long): String = if (khz <= 0) "?" else String.format(Locale.GERMANY, "%d MHz", khz / 1000)
}
