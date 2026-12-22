package app.funkscan

/** Bewertung für den Sicherheits-Check im Tab "Gerät". Nur Rechnen und Texte, keine Android-Klassen. */
object SecurityCheck {
    enum class Level(val label: String) { OK("Gut"), WARN("Achtung"), RISK("Risiko"), UNKNOWN("Unbekannt") }
    class Result(val level: Level, val title: String, val text: String)

    private val date = Regex("(\\d{4})-(\\d{2})-(\\d{2})")

    /** Volle Monate zwischen Patchstand ("2017-08-01") und heute, null wenn unlesbar oder die Uhr des Handys nicht stimmen kann. */
    fun patchAgeMonths(patch: String?, year: Int, month: Int): Int? {
        val m = date.matchEntire(patch?.trim() ?: "") ?: return null
        val pm = m.groupValues[2].toInt()
        if (pm !in 1..12) return null
        val age = (year - m.groupValues[1].toInt()) * 12 + (month - pm)
        return if (age < -2) null else maxOf(age, 0) // Patches erscheinen manchmal kurz vor ihrem Datum
    }

    fun fmtAge(months: Int): String = when {
        months < 1 -> "aktuell"
        months == 1 -> "1 Monat alt"
        months < 24 -> "$months Monate alt"
        else -> "${months / 12} Jahre alt"
    }

    fun patch(patch: String?, year: Int, month: Int): Result {
        val age = patchAgeMonths(patch, year, month)
            ?: return Result(Level.UNKNOWN, "Patchstand", "Nicht lesbar, oder Datum des Handys falsch.")
        val t = "$patch (${fmtAge(age)}). "
        return when {
            age <= 6 -> Result(Level.OK, "Patchstand", t + "Updates weiter einspielen.")
            age <= 24 -> Result(Level.WARN, "Patchstand", t + "Nach einem Update suchen.")
            else -> Result(Level.RISK, "Patchstand", t + "Bekannte Lücken sind wahrscheinlich offen: kein Banking, keine wichtigen Konten, am besten ins Gäste-WLAN. " +
                "Meldet Android „auf dem neuesten Stand“, heißt das nur: Es kommt kein Update mehr.")
        }
    }

    fun bluetooth(on: Boolean?, patch: String?, year: Int, month: Int): Result {
        val age = patchAgeMonths(patch, year, month)
        return when {
            on == null -> Result(Level.UNKNOWN, "Bluetooth", "Kein Bluetooth oder nicht lesbar.")
            !on -> Result(Level.OK, "Bluetooth", "Aus. Von außen nicht angreifbar.")
            // ISO-Datum lässt sich als Text vergleichen; BlueBorne wurde mit dem Patchstand September 2017 behoben
            age != null && patch!!.trim() < "2017-09-01" ->
                Result(Level.RISK, "Bluetooth", "An. Nach dem Patchstand könnte die Lücke BlueBorne offen sein: nur bei Bedarf einschalten.")
            age == null || age > 24 -> Result(Level.WARN, "Bluetooth", "An. Bei altem System nur bei Bedarf einschalten.")
            else -> Result(Level.OK, "Bluetooth", "An. Bei aktuellem Patchstand in Ordnung.")
        }
    }

    fun usbDebugging(on: Boolean?): Result = when (on) {
        null -> Result(Level.UNKNOWN, "USB-Debugging", "Nicht lesbar.")
        true -> Result(Level.WARN, "USB-Debugging", "An. Ein freigegebener Computer hat vollen Zugriff: nach Gebrauch ausschalten.")
        false -> Result(Level.OK, "USB-Debugging", "Aus.")
    }

    /** [status] = DevicePolicyManager.getStorageEncryptionStatus() */
    fun encryption(status: Int): Result = when (status) {
        3, 5 -> Result(Level.OK, "Verschlüsselung", "Der Speicher ist verschlüsselt.")
        4 -> Result(Level.WARN, "Verschlüsselung", "Verschlüsselt, aber ohne eigenes Passwort beim Start.")
        2 -> Result(Level.WARN, "Verschlüsselung", "Wird gerade eingerichtet. Handy am Strom lassen.")
        1 -> Result(Level.RISK, "Verschlüsselung", "Aus. Wer das Handy hat, kann eventuell alles auslesen. Vor dem Einschalten Daten sichern, Akku laden und am Strom lassen.")
        0 -> Result(Level.RISK, "Verschlüsselung", "Vom Gerät nicht unterstützt. Keine privaten Daten darauf lassen.")
        else -> Result(Level.UNKNOWN, "Verschlüsselung", "Nicht lesbar.")
    }

    fun summary(r: List<Result>): String {
        val risk = r.count { it.level == Level.RISK }
        val warn = r.count { it.level == Level.WARN }
        val unknown = r.count { it.level == Level.UNKNOWN }
        val parts = ArrayList<String>()
        if (risk > 0) parts += "$risk × Risiko"
        if (warn > 0) parts += "$warn × Achtung"
        if (unknown > 0) parts += "$unknown × Unbekannt"
        return if (parts.isEmpty()) "Alles gut" else parts.joinToString(", ")
    }
}
