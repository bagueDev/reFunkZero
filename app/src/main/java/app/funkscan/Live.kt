package app.funkscan

import java.util.Locale

/**
 * Aktueller Stand für die Web-Ansicht. Die Tabs schreiben nur, solange der Server läuft ([on]).
 * Jeder Abschnitt ist ein fertiger JSON-Text mit Zeitstempel "at", damit die Seite Veraltetes erkennt.
 * Standortkoordinaten werden bewusst nicht ausgegeben.
 */
object Live {
    @Volatile var on = false
    /** Verbindungsliste (Netz-Tab) nur nach ausdrücklicher Freigabe im Dialog. */
    @Volatile var shareNet = false
    /** Live-Kamerabild (IR-Kamera-Ansicht) nur nach ausdrücklicher Freigabe im Dialog. Es wird nichts gespeichert. */
    @Volatile var shareCam = false
    @Volatile var camJpeg: ByteArray? = null
        private set
    @Volatile private var cam = "null"
    @Volatile private var alt = "null"
    private var lastAlt = 0L
    private var lastCam = 0L

    @Volatile private var wifi = "null"
    @Volatile private var gps = "null"
    @Volatile private var mag = "null"
    @Volatile private var sound = "null"
    @Volatile private var net = "null"
    @Volatile private var ble = "null"
    @Volatile private var cell = "null"
    @Volatile private var nfc = "null"
    @Volatile private var device = "null"
    @Volatile private var tuner = "null"
    @Volatile private var motion = "null"
    private var lastMag = 0L

    fun q(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c < ' ' -> sb.append(' ')
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }

    private fun f(v: Float, d: Int = 1) = if (v.isNaN() || v.isInfinite()) "0" else String.format(Locale.US, "%.${d}f", v)

    private fun now() = System.currentTimeMillis()

    fun clearAll() { camJpeg = null; cam = "null"; alt = "null"; wifi = "null"; gps = "null"; mag = "null"; sound = "null"; net = "null"; ble = "null"; cell = "null"; nfc = "null"; device = "null"; tuner = "null"; motion = "null" }

    /** Netze: SSID, Frequenz (MHz), Pegel (dBm), Kanal. MAC-Adressen werden nicht ausgegeben. */
    fun setWifi(nets: List<ChannelGraphView.Net>, channelOf: (Int) -> Int) {
        if (!on) return
        val items = nets.joinToString(",") { "{\"s\":${q(it.ssid)},\"f\":${it.freq},\"l\":${it.level},\"c\":${channelOf(it.freq)}}" }
        wifi = "{\"at\":${now()},\"nets\":[$items]}"
    }

    fun setGps(inView: Int, used: Int, accuracy: Float?, speedKmh: Float?, fixAgeS: Long?, sats: List<SkySat>) {
        if (!on) return
        val items = sats.joinToString(",") { "{\"p\":${it.prn},\"n\":${f(it.snr)},\"e\":${f(it.elev, 0)},\"a\":${f(it.azim, 0)},\"u\":${it.used}}" }
        gps = "{\"at\":${now()},\"view\":$inView,\"used\":$used,\"acc\":${accuracy?.let { f(it) } ?: "null"}," +
            "\"kmh\":${speedKmh?.let { f(it) } ?: "null"},\"age\":${fixAgeS ?: "null"},\"sats\":[$items]}"
    }

    fun setMag(uT: Float, hist: List<Float?>, level: String) {
        if (!on) return
        val t = now()
        if (t - lastMag < 300) return
        lastMag = t
        mag = "{\"at\":$t,\"v\":${f(uT)},\"level\":${q(level)},\"hist\":[${hist.takeLast(240).joinToString(",") { f(it ?: 0f) }}]}"
    }

    fun setSound(db: Float, hist: List<Float?>, spectrumDb: FloatArray, peakHz: Float, level: String, calibrated: Boolean) {
        if (!on) return
        // Spektrum auf höchstens 96 Werte (Maximum je Gruppe) verkleinern
        val n = spectrumDb.size
        val bins = minOf(96, n)
        val sb = StringBuilder()
        for (i in 0 until bins) {
            var m = -200f
            for (j in (i * n / bins) until ((i + 1) * n / bins)) if (spectrumDb[j] > m) m = spectrumDb[j]
            if (i > 0) sb.append(',')
            sb.append(f(m, 0))
        }
        sound = "{\"at\":${now()},\"db\":${f(db)},\"level\":${q(level)},\"cal\":$calibrated,\"peak\":${f(peakHz, 0)}," +
            "\"hist\":[${hist.takeLast(240).joinToString(",") { f(it ?: 0f) }}],\"spec\":[$sb]}"
    }

    /** Barometer: Luftdruck, Höhe relativ zum Start, Höhe nach Normaldruck und Verlauf. */
    fun setAlt(hPa: Float, relM: Float, normM: Float, hist: List<Float?>) {
        if (!on) return
        val t = now()
        if (t - lastAlt < 500) return
        lastAlt = t
        val h = if (hist.size > 240) hist.subList(hist.size - 240, hist.size) else hist
        alt = "{\"at\":$t,\"hpa\":${f(hPa, 2)},\"rel\":${f(relM)},\"norm\":${f(normM, 0)},\"hist\":[${h.joinToString(",") { f(it ?: 0f) }}]}"
    }

    /** Wird die nächste Kamerabild-Übertragung fällig (höchstens etwa 3 Bilder pro Sekunde)? */
    fun camDue(): Boolean = on && shareCam && now() - lastCam >= 330

    /** Kamerabild als JPEG für die Browser-Ansicht (nur im Speicher, nur der letzte Stand). */
    fun setCam(jpeg: ByteArray, w: Int, h: Int, rot: Int, front: Boolean, max: Int, mean: Int, spot: Boolean) {
        if (!on || !shareCam) return
        val t = now()
        lastCam = t
        camJpeg = jpeg
        cam = "{\"at\":$t,\"w\":$w,\"h\":$h,\"rot\":$rot,\"front\":$front,\"max\":$max,\"mean\":$mean,\"spot\":$spot}"
    }

    fun clearCam() { camJpeg = null; cam = "null" }

    /** DNS-Fragen nach Namen zusammengefasst (ohne App-Zuordnung), nur bei Netz-Freigabe. */
    private fun dnsJson(): String {
        class A { var n = 0; var b = 0; var last = 0L; var nm: String? = null }
        val by = LinkedHashMap<String, A>()
        for (o in DnsLog.snapshot()) {
            val a = by.getOrPut(o.name) { A() }
            a.n++; if (o.blocked) a.b++; a.last = o.time
            if (o.names.isNotEmpty()) a.nm = o.names[0]
        }
        val t = now()
        val rows = by.entries.sortedByDescending { it.value.last }.take(150).joinToString(",") {
            "{\"d\":${q(DnsPacket.reverseIp(it.key)?.let { ip -> "Wer ist $ip?" + (by[it.key]?.nm?.let { n -> " → $n" } ?: "") } ?: it.key)},\"c\":${it.value.n},\"b\":${it.value.b},\"age\":${(t - it.value.last) / 1000}}"
        }
        return "{\"at\":$t,\"run\":${DnsVpnService.running},\"rows\":[$rows]}"
    }

    class BleRow(val name: String, val rssi: Int, val tracker: String?, val ageS: Long)

    /** BLE-Geräte ohne Adressen: Name, Signal, Tracker-Treffer, Alter der letzten Sichtung. */
    fun setBle(rows: List<BleRow>, dots: List<RadarDot> = emptyList()) {
        if (!on) return
        val items = rows.take(60).joinToString(",") {
            "{\"n\":${q(it.name)},\"r\":${it.rssi},\"t\":${it.tracker?.let { t -> q(t) } ?: "null"},\"age\":${it.ageS}}"
        }
        // Radar-Punkte wie in der App: gemittelter Pegel, fester Winkel (keine Adresse), Tracker, veraltet
        val d = dots.take(80).joinToString(",") {
            "{\"l\":${q(it.label)},\"r\":${f(it.rssi)},\"a\":${f(it.angle, 0)},\"t\":${it.tracker},\"s\":${it.stale}}"
        }
        ble = "{\"at\":${now()},\"devs\":[$items],\"dots\":[$d]}"
    }

    class CellRow(val tech: String, val registered: Boolean, val dbm: Int?, val level: Int)

    /** Mobilfunk: nur Technik und Signal, keine Zell-Kennungen (die verraten den Standort). */
    fun setCell(operator: String, netType: String, dbm: Int?, level: Int, hist: List<Int?>, cells: List<CellRow>) {
        if (!on) return
        val items = cells.take(30).joinToString(",") {
            "{\"t\":${q(it.tech)},\"reg\":${it.registered},\"dbm\":${it.dbm ?: "null"},\"lv\":${it.level}}"
        }
        cell = "{\"at\":${now()},\"op\":${q(operator)},\"nt\":${q(netType)},\"dbm\":${dbm ?: "null"},\"level\":$level," +
            "\"hist\":[${hist.takeLast(90).joinToString(",") { it?.toString() ?: "null" }}],\"cells\":[$items]}"
    }

    class NfcRow(val time: Long, val type: String, val uid: String, val techs: String, val ndef: String)

    /** NFC-Tags der Sitzung: Typ, Technik, NDEF-Größe. Die UID nur gekürzt, der NDEF-Inhalt nie. */
    fun setNfc(rows: List<NfcRow>) {
        if (!on) return
        val items = rows.take(20).joinToString(",") {
            "{\"t\":${it.time},\"ty\":${q(it.type)},\"u\":${q(it.uid)},\"te\":${q(it.techs)},\"nd\":${q(it.ndef)}}"
        }
        nfc = "{\"at\":${now()},\"tags\":[$items]}"
    }

    /** Gerät: Akku, Ladestrom, Speicher, Takt. Keine Kennungen (keine Seriennummer, keine Adressen). */
    fun setDevice(pct: Int, status: String, plug: String, ma: Int?, watts: Float?, tempC: Float?, ramFreeMb: Long, ramTotalMb: Long,
                  intFreeMb: Long, intTotalMb: Long, cpuMhz: List<Int>, hist: List<Float?>) {
        if (!on) return
        device = "{\"at\":${now()},\"pct\":$pct,\"st\":${q(status)},\"plug\":${q(plug)},\"ma\":${ma ?: "null"},\"w\":${watts?.let { f(it, 2) } ?: "null"}," +
            "\"t\":${tempC?.let { f(it) } ?: "null"},\"ramFree\":$ramFreeMb,\"ramTotal\":$ramTotalMb,\"intFree\":$intFreeMb,\"intTotal\":$intTotalMb," +
            "\"cpu\":[${cpuMhz.joinToString(",")}],\"hist\":[${hist.takeLast(90).joinToString(",") { f(it ?: 0f) }}]}"
    }

    /** Stimmgerät: erkannter Ton (hz = 0 heißt: kein klarer Ton), Note, Abweichung in Cent, Verlauf der Abweichung. */
    fun setTuner(hz: Float, note: String, cents: Int, targetHz: Float, a4: Int, hist: List<Float?>) {
        if (!on) return
        tuner = "{\"at\":${now()},\"hz\":${f(hz, 2)},\"note\":${q(note)},\"cents\":$cents,\"target\":${f(targetHz, 2)},\"a4\":$a4," +
            "\"hist\":[${hist.takeLast(120).joinToString(",") { f(it ?: 0f) }}]}"
    }

    /** Bewegungszähler: nur Zahlen und Zeitpunkte, nie ein Bild. [perHour] 24 Werte, letzter = laufende Stunde. */
    fun setMotion(count: Int, moving: Boolean, fractionPct: Float, sens: String, since: Long, recent: List<Long>, perHour: IntArray) {
        if (!on) return
        motion = "{\"at\":${now()},\"n\":$count,\"mv\":$moving,\"chg\":${f(fractionPct)},\"sens\":${q(sens)},\"since\":$since," +
            "\"recent\":[${recent.takeLast(30).joinToString(",")}],\"hours\":[${perHour.joinToString(",")}]}"
    }

    class NetRow(val app: String, val ip: String, val port: Int, val proto: String, val state: String)

    fun setNet(rows: List<NetRow>) {
        if (!on || !shareNet) { net = "null"; return }
        val items = rows.take(200).joinToString(",") {
            "{\"a\":${q(it.app)},\"ip\":${q(it.ip)},\"p\":${it.port},\"pr\":${q(it.proto)},\"st\":${q(it.state)}}"
        }
        net = "{\"at\":${now()},\"rows\":[$items]}"
    }

    fun json(): String =
        "{\"now\":${now()},\"wifi\":$wifi,\"gps\":$gps,\"mag\":$mag,\"sound\":$sound,\"ble\":$ble,\"cell\":$cell,\"nfc\":$nfc,\"device\":$device,\"tuner\":$tuner,\"motion\":$motion,\"net\":${if (shareNet) net else "null"},\"alt\":$alt," +
            "\"cam\":${if (shareCam) cam else "null"},\"dns\":${if (shareNet) dnsJson() else "null"},\"netShare\":$shareNet,\"camShare\":$shareCam}"
}
