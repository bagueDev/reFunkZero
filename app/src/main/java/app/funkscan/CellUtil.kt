package app.funkscan

/** Reine Hilfsfunktionen für Mobilfunkdaten (ohne Android-Abhängigkeit, daher testbar). */
object CellUtil {
    fun networkTypeName(t: Int): String = when (t) {
        0 -> "unbekannt"
        1 -> "GPRS"
        2 -> "EDGE"
        3 -> "UMTS"
        8 -> "HSDPA"
        9 -> "HSUPA"
        10 -> "HSPA"
        13 -> "LTE"
        15 -> "HSPA+"
        else -> "Typ $t"
    }

    fun simStateName(s: Int): String = when (s) {
        1 -> "keine SIM"
        2 -> "PIN erforderlich"
        3 -> "PUK erforderlich"
        4 -> "Netzsperre"
        5 -> "bereit"
        else -> "unbekannt"
    }

    fun serviceStateName(s: Int): String = when (s) {
        0 -> "im Netz"
        1 -> "kein Netz"
        2 -> "nur Notrufe"
        3 -> "Funk aus (Flugmodus?)"
        else -> "unbekannt"
    }

    /** Android meldet nicht verfügbare Werte als Integer.MAX_VALUE (oder negativ). */
    fun validId(i: Int): Boolean = i != Int.MAX_VALUE && i >= 0

    fun validDbm(d: Int): Boolean = d in -140..-30

    fun idText(i: Int): String = if (validId(i)) i.toString() else "-"

    /** GSM-ASU (0..31, 99 = unbekannt) in dBm. */
    fun gsmAsuToDbm(asu: Int): Int? = if (asu in 0..31) -113 + 2 * asu else null

    /** Grobe Güteklasse für Mobilfunk-Pegel (LTE-RSRP-Bereich): 3 gut, 2 mittel, 1 schwach. */
    fun grade(dbm: Int): Int = when {
        dbm >= -90 -> 3
        dbm >= -105 -> 2
        else -> 1
    }
}
