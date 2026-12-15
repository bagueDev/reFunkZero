package app.funkscan

/** Bewertet, ob ein Tag/eine Karte als Auslöser (feste UID) oder als Schreib-Tag taugt. */
object TagSuitability {
    /** ISO 14443-3: 4-Byte-UID mit erstem Byte 0x08 ist eine Zufalls-ID (wechselt bei jedem Anlegen). */
    fun isRandomUid(uid: ByteArray): Boolean = uid.size == 4 && (uid[0].toInt() and 0xFF) == 0x08

    /**
     * @param ndefWritable Ergebnis von Ndef.isWritable, null wenn der Tag kein NDEF-Tech hat
     * @param ndefMax Ndef.maxSize (0 ohne NDEF)
     * @param formatable Tag bietet NdefFormatable an (leer, noch nicht formatiert)
     * @param canFormat Formatieren ist erlaubt (nur NTAG/Ultralight, um andere Karten nicht zu zerstören)
     */
    fun evaluate(uid: ByteArray, ndefWritable: Boolean?, ndefMax: Int, formatable: Boolean, canFormat: Boolean): List<String> {
        val out = ArrayList<String>()
        if (isRandomUid(uid)) {
            out += "UID:         zufällig (Präfix 08), wechselt bei jedem Anlegen"
            out += "Als Auslöser: NEIN, die Karte ist nicht wiederzuerkennen"
        } else {
            out += "UID:         fest (${uid.size} Byte)"
            out += "Als Auslöser: JA, die UID kann Aktionen starten (kopierbar, nicht für Schlösser)"
        }
        val writeOk: Boolean
        when {
            ndefWritable == true -> {
                out += "Beschreibbar: ja (NDEF, bis $ndefMax Byte)"
                writeOk = true
            }
            ndefWritable == false -> {
                out += "Beschreibbar: nein (schreibgeschützt)"
                writeOk = false
            }
            formatable && canFormat -> {
                out += "Beschreibbar: ja, nach dem Formatieren (Tag ist leer)"
                writeOk = true
            }
            formatable -> {
                out += "Beschreibbar: nein (Formatieren gesperrt, würde Daten zerstören)"
                writeOk = false
            }
            else -> {
                out += "Beschreibbar: nein (kein NDEF)"
                writeOk = false
            }
        }
        out += "Als Schreib-Tag: " + if (writeOk) "JA" else "NEIN"
        return out
    }
}

object WriteUtil {
    /** Macht aus Eingaben wie "example.org/licht" einen absoluten Link. */
    fun normalizeUrl(input: String): String {
        val s = input.trim()
        val lower = s.lowercase()
        return if ("://" in s || lower.startsWith("tel:") || lower.startsWith("mailto:") ||
            lower.startsWith("sms:") || lower.startsWith("geo:")) s else "https://$s"
    }

    /** Text einer NFC-Postkarte: optional "Von:", Datum, Leerzeile, Nachricht. */
    fun postcardText(sender: String, message: String, date: String): String {
        val sb = StringBuilder()
        if (sender.isNotBlank()) sb.append("Von: ").append(sender.trim()).append('\n')
        sb.append("Datum: ").append(date).append("\n\n").append(message.trim())
        return sb.toString()
    }
}
