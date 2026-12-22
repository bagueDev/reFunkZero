package app.funkscan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object Exporter {
    private fun iso(ms: Long): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(ms))
    }

    private fun csv(s: String): String = Csv.field(s)

    private fun xml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun num(v: Double?, digits: Int = 6): String = if (v == null) "" else String.format(Locale.US, "%.${digits}f", v)
    private fun num(v: Float?, digits: Int = 1): String = if (v == null) "" else String.format(Locale.US, "%.${digits}f", v)

    private fun outDir(ctx: Context): File {
        val hasStorage = ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        if (hasStorage && Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
            val pub = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FunkScan")
            pub.mkdirs()
            // Auf manchen Geräten ist der öffentliche Ordner trotz Berechtigung nicht beschreibbar.
            if (pub.isDirectory && pub.canWrite()) return pub
        }
        val priv = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "export")
        priv.mkdirs()
        return priv
    }

    /** Ob der Export verrät, wo das Handy war: Koordinaten, oder WLAN-/Zell-Kennungen, die sich nachschlagen lassen. */
    fun revealsPlace(): Boolean = LogStore.gps.isNotEmpty() || LogStore.wifi.isNotEmpty() || LogStore.cell.isNotEmpty() || LogStore.noise.any { it.pos != null }

    /** Schreibt WLAN-CSV, GPS-CSV und eine KML-Datei. Gibt eine Statusmeldung zurück. */
    fun export(ctx: Context): String {
        val wifi = ArrayList(LogStore.wifi)
        val gps = ArrayList(LogStore.gps)
        val cells = ArrayList(LogStore.cell)
        val noise = ArrayList(LogStore.noise)
        val netLog = if (LogStore.netExport) ArrayList(LogStore.net) else ArrayList()
        val dnsLog = if (LogStore.netExport) DnsLog.snapshot() else emptyList()
        val motion = ArrayList(LogStore.motion)
        if (wifi.isEmpty() && gps.isEmpty() && cells.isEmpty() && noise.isEmpty() && netLog.isEmpty() && dnsLog.isEmpty() && motion.isEmpty()) return "Nichts zu exportieren: Logs sind leer."

        val dir = outDir(ctx)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val files = ArrayList<File>()

        if (wifi.isNotEmpty()) {
            val f = File(dir, "wlan_$stamp.csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("zeit_utc,ssid,bssid,frequenz_mhz,kanal,signal_dbm,verschluesselung,lat,lon,hoehe_m,genauigkeit_m,pos_quelle\n")
                for (o in wifi) {
                    val p = o.pos
                    w.write(listOf(
                        iso(o.time), csv(o.ssid), o.bssid, o.freq.toString(), o.channel.toString(), o.level.toString(),
                        csv(o.security), num(p?.lat), num(p?.lon), num(p?.alt, 1), num(p?.acc, 1), p?.source ?: ""
                    ).joinToString(",") + "\n")
                }
            }
            files += f
        }
        if (gps.isNotEmpty()) {
            val f = File(dir, "gps_$stamp.csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("zeit_utc,lat,lon,hoehe_m,genauigkeit_m,geschwindigkeit_ms,kurs_grad,satelliten_sichtbar,satelliten_im_fix\n")
                for (g in gps) {
                    w.write(listOf(
                        iso(g.time), num(g.lat), num(g.lon), num(g.alt, 1), num(g.acc, 1),
                        num(g.speed, 2), num(g.bearing, 0), g.satsInView.toString(), g.satsUsed.toString()
                    ).joinToString(",") + "\n")
                }
            }
            files += f
        }
        if (cells.isNotEmpty()) {
            val f = File(dir, "mobilfunk_$stamp.csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("zeit_utc,technik,mcc,mnc,lac_tac,zell_id,pci_psc,signal_dbm,level,lat,lon,genauigkeit_m,pos_quelle\n")
                for (o in cells) {
                    val p = o.pos
                    fun id(i: Int) = if (CellUtil.validId(i)) i.toString() else ""
                    w.write(listOf(
                        iso(o.time), csv(o.tech), id(o.mcc), id(o.mnc), id(o.area), id(o.cellId), id(o.pci),
                        o.dbm.toString(), o.level.toString(), num(p?.lat), num(p?.lon), num(p?.acc, 1), p?.source ?: ""
                    ).joinToString(",") + "\n")
                }
            }
            files += f
        }
        if (noise.isNotEmpty()) {
            val f = File(dir, "laerm_$stamp.csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("zeit_utc,pegel_dba_geschaetzt,lat,lon,genauigkeit_m,pos_quelle\n")
                for (o in noise) {
                    val p = o.pos
                    w.write(listOf(iso(o.time), num(o.dbA, 1), num(p?.lat), num(p?.lon), num(p?.acc, 1), p?.source ?: "").joinToString(",") + "\n")
                }
            }
            files += f
        }
        if (motion.isNotEmpty()) {
            val f = File(dir, "bewegung_$stamp.csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("zeit_utc\n")
                for (t in motion) w.write(iso(t) + "\n")
            }
            files += f
        }
        if (dnsLog.isNotEmpty()) {
            val f = File(dir, "dns_$stamp.csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("zeit_utc,name,typ,gesperrt,antwortcode,adressen\n")
                for (o in dnsLog) w.write(listOf(iso(o.time), csv(o.name), DnsPacket.typeName(o.type), if (o.blocked) "1" else "0", o.rcode.toString(), csv(o.ips.joinToString(" "))).joinToString(",") + "\n")
            }
            files += f
        }
        if (netLog.isNotEmpty()) {
            val f = File(dir, "netz_$stamp.csv")
            f.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("zeit_utc,app,protokoll,ziel_ip,ziel_port,ziel_name\n")
                for (o in netLog) w.write(listOf(iso(o.time), csv(o.app), o.proto, csv(o.ip), o.port.toString(), csv(o.host ?: "")).joinToString(",") + "\n")
            }
            files += f
        }
        files += writeKml(File(dir, "funkscan_$stamp.kml"), wifi, gps, cells, noise)

        MediaScannerConnection.scanFile(ctx, files.map { it.absolutePath }.toTypedArray(), null, null)
        return "${files.size} Dateien nach ${dir.absolutePath}:\n" + files.joinToString("\n") { it.name }
    }

    private fun writeKml(f: File, wifi: List<WifiObs>, gps: List<GpsPoint>, cells: List<CellObs>, noise: List<NoiseObs>): File {
        f.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            w.write("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n<Document>\n<name>FunkScan ${xml(iso(System.currentTimeMillis()))}</name>\n")
            w.write("<Style id=\"track\"><LineStyle><color>ff0000ff</color><width>3</width></LineStyle></Style>\n")
            w.write("<Style id=\"wifi\"><IconStyle><scale>0.8</scale><Icon><href>http://maps.google.com/mapfiles/kml/shapes/target.png</href></Icon></IconStyle></Style>\n")

            if (gps.isNotEmpty()) {
                w.write("<Folder><name>GPS-Track</name>\n<Placemark><name>Track (${gps.size} Punkte)</name><styleUrl>#track</styleUrl>\n")
                w.write("<LineString><tessellate>1</tessellate><altitudeMode>clampToGround</altitudeMode><coordinates>\n")
                for (g in gps) w.write("${num(g.lon)},${num(g.lat)},${num(g.alt ?: 0.0, 1)}\n")
                w.write("</coordinates></LineString></Placemark>\n")
                val first = gps.first(); val last = gps.last()
                w.write("<Placemark><name>Start</name><TimeStamp><when>${iso(first.time)}</when></TimeStamp><Point><coordinates>${num(first.lon)},${num(first.lat)},0</coordinates></Point></Placemark>\n")
                w.write("<Placemark><name>Ende</name><TimeStamp><when>${iso(last.time)}</when></TimeStamp><Point><coordinates>${num(last.lon)},${num(last.lat)},0</coordinates></Point></Placemark>\n")
                w.write("</Folder>\n")
            }

            // Pro BSSID die Messung mit dem stärksten Signal, die eine Position hat.
            // Das ist nur die Messposition, nicht der tatsächliche Standort des Access Points.
            val best = HashMap<String, WifiObs>()
            for (o in wifi) {
                if (o.pos == null) continue
                val cur = best[o.bssid]
                if (cur == null || o.level > cur.level) best[o.bssid] = o
            }
            if (best.isNotEmpty()) {
                w.write("<Folder><name>WLAN (Ort der stärksten Messung)</name>\n")
                for (o in best.values.sortedBy { it.ssid }) {
                    val p = o.pos!!
                    val name = if (o.ssid.isEmpty()) "<versteckt>" else o.ssid
                    w.write("<Placemark><name>${xml(name)}</name><styleUrl>#wifi</styleUrl>\n")
                    w.write("<description>BSSID ${xml(o.bssid)}\nKanal ${o.channel} (${o.freq} MHz)\n${o.level} dBm\n${xml(o.security)}\nZeit ${iso(o.time)}</description>\n")
                    w.write("<TimeStamp><when>${iso(o.time)}</when></TimeStamp>\n")
                    w.write("<Point><coordinates>${num(p.lon)},${num(p.lat)},0</coordinates></Point></Placemark>\n")
                }
                w.write("</Folder>\n")
            }
            // Funklochkarte: Messpunkte nach Pegel eingefärbt (KML-Farbe = aabbggrr)
            val withPos = cells.filter { it.pos != null }
            if (withPos.isNotEmpty()) {
                w.write("<Style id=\"c3\"><IconStyle><color>ff327d2e</color><scale>0.6</scale><Icon><href>http://maps.google.com/mapfiles/kml/shapes/shaded_dot.png</href></Icon></IconStyle></Style>\n")
                w.write("<Style id=\"c2\"><IconStyle><color>ff008fef</color><scale>0.6</scale><Icon><href>http://maps.google.com/mapfiles/kml/shapes/shaded_dot.png</href></Icon></IconStyle></Style>\n")
                w.write("<Style id=\"c1\"><IconStyle><color>ff2828c6</color><scale>0.6</scale><Icon><href>http://maps.google.com/mapfiles/kml/shapes/shaded_dot.png</href></Icon></IconStyle></Style>\n")
                w.write("<Folder><name>Mobilfunk-Empfang (grün gut, orange mittel, rot schwach)</name>\n")
                for (o in withPos) {
                    val p = o.pos!!
                    w.write("<Placemark><name>${o.dbm} dBm</name><styleUrl>#c${CellUtil.grade(o.dbm)}</styleUrl>")
                    w.write("<description>${xml(o.tech)}, Zelle ${if (CellUtil.validId(o.cellId)) o.cellId else "-"}</description>")
                    w.write("<TimeStamp><when>${iso(o.time)}</when></TimeStamp>")
                    w.write("<Point><coordinates>${num(p.lon)},${num(p.lat)},0</coordinates></Point></Placemark>\n")
                }
                w.write("</Folder>\n")
            }
            val nPos = noise.filter { it.pos != null }
            if (nPos.isNotEmpty()) {
                w.write("<Style id=\"n1\"><IconStyle><color>ff327d2e</color><scale>0.6</scale><Icon><href>http://maps.google.com/mapfiles/kml/shapes/shaded_dot.png</href></Icon></IconStyle></Style>\n")
                w.write("<Style id=\"n2\"><IconStyle><color>ff008fef</color><scale>0.6</scale><Icon><href>http://maps.google.com/mapfiles/kml/shapes/shaded_dot.png</href></Icon></IconStyle></Style>\n")
                w.write("<Style id=\"n3\"><IconStyle><color>ff2828c6</color><scale>0.6</scale><Icon><href>http://maps.google.com/mapfiles/kml/shapes/shaded_dot.png</href></Icon></IconStyle></Style>\n")
                w.write("<Folder><name>Laermkarte (grün leise, orange laut, rot sehr laut; ungeeichte Schätzwerte)</name>\n")
                for (o in nPos) {
                    val p = o.pos!!
                    val g = if (o.dbA < 60f) 1 else if (o.dbA < 85f) 2 else 3
                    w.write("<Placemark><name>${num(o.dbA, 0)} dB(A)</name><styleUrl>#n$g</styleUrl>")
                    w.write("<TimeStamp><when>${iso(o.time)}</when></TimeStamp>")
                    w.write("<Point><coordinates>${num(p.lon)},${num(p.lat)},0</coordinates></Point></Placemark>\n")
                }
                w.write("</Folder>\n")
            }
            w.write("</Document>\n</kml>\n")
        }
        return f
    }
}
