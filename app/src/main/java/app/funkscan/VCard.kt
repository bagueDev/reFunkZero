package app.funkscan

/** Baut eine Visitenkarte als vCard 3.0 (für NFC-Tag und QR-Code). Leere Felder entfallen. */
object VCard {
    const val MIME = "text/vcard"

    fun build(name: String, phone: String, email: String, web: String, org: String): String {
        val n = name.trim()
        val cut = n.lastIndexOf(' ')
        val family = if (cut < 0) "" else n.substring(cut + 1)
        val given = if (cut < 0) n else n.substring(0, cut).trim()
        val sb = StringBuilder("BEGIN:VCARD\r\nVERSION:3.0\r\n")
        sb.append("N:").append(esc(family)).append(';').append(esc(given)).append("\r\n")
        sb.append("FN:").append(esc(n)).append("\r\n")
        fun line(key: String, v: String) { if (v.isNotBlank()) sb.append(key).append(':').append(v).append("\r\n") }
        line("ORG", esc(org.trim()))
        line("TEL", esc(phone.trim()))
        line("EMAIL", esc(email.trim()))
        if (web.isNotBlank()) line("URL", WriteUtil.normalizeUrl(web).replace("\r", "").replace("\n", ""))
        return sb.append("END:VCARD\r\n").toString()
    }

    /** Sonderzeichen nach RFC 2426 maskieren, damit eine Eingabe keine eigenen Zeilen einschleusen kann. */
    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\r", "").replace("\n", "\\n")
        .replace(";", "\\;").replace(",", "\\,")
}
