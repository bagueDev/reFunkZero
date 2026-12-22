package app.funkscan

/**
 * CSV-Zelle aus fremdem Text (WLAN-Name, App-Name, Hostname). Tabellenprogramme führen Zellen aus, die mit = + - @ beginnen;
 * ein präparierter Funkname wäre sonst eine Formel. Ein vorangestelltes ' macht sie zu Text. Das gilt auch hinter
 * Trennzeichen im Text, weil Excel auf Deutsch am Semikolon trennt. Zahlen gehen nicht durch diese Funktion.
 */
object Csv {
    private val formula = Regex("(^|[;,\\t\\r\\n])([\\s\"]*)([=+\\-@])")

    fun neutral(s: String): String = formula.replace(s) { it.groupValues[1] + it.groupValues[2] + "'" + it.groupValues[3] }

    fun field(s: String): String {
        val t = neutral(s)
        return if (t.any { it == ',' || it == ';' || it == '"' || it == '\n' || it == '\r' || it == '\t' }) "\"" + t.replace("\"", "\"\"") + "\"" else t
    }
}
