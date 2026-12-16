package app.funkscan

import android.location.Location

data class Pos(
    val lat: Double,
    val lon: Double,
    val alt: Double?,
    val acc: Float?,
    val source: String,
    val time: Long
)

data class WifiObs(
    val time: Long,
    val ssid: String,
    val bssid: String,
    val freq: Int,
    val channel: Int,
    val level: Int,
    val security: String,
    val pos: Pos?
)

data class GpsPoint(
    val time: Long,
    val lat: Double,
    val lon: Double,
    val alt: Double?,
    val acc: Float?,
    val speed: Float?,
    val bearing: Float?,
    val satsInView: Int,
    val satsUsed: Int
)

data class CellObs(
    val time: Long,
    val tech: String,
    val mcc: Int,
    val mnc: Int,
    val area: Int,
    val cellId: Int,
    val pci: Int,
    val dbm: Int,
    val level: Int,
    val pos: Pos?
)

/** Lärmmesspunkt (nur Pegel und Ort, keine Aufnahme). dbA ist ein ungeeichter Schätzwert. */
data class NoiseObs(val time: Long, val dbA: Float, val pos: Pos?)

/** Netz-Log: neues Verbindungsziel einer App (nur Ziel-IP, Port und App, keine Inhalte). */
data class NetObs(val time: Long, val app: String, val proto: String, val ip: String, val port: Int, val host: String?)

/** Gemeinsamer Speicher für Logs und aktuelle Position. Zugriff nur vom Main-Thread. */
object LogStore {
    private const val MAX = 200_000
    val wifi = ArrayDeque<WifiObs>()
    val gps = ArrayDeque<GpsPoint>()
    val cell = ArrayDeque<CellObs>()
    val noise = ArrayDeque<NoiseObs>()
    val net = ArrayDeque<NetObs>()
    /** Zeitpunkte erkannter Bewegungen (Bewegungszähler), nur Zeiten, keine Bilder. */
    val motion = ArrayDeque<Long>()
    /** Netz-Log nur auf ausdrücklichen Wunsch in den Export aufnehmen (zeigt, was das Handy tut). */
    var netExport = false
    var gpsFix: Location? = null
    var netFix: Location? = null

    fun addWifi(o: WifiObs) {
        if (wifi.size >= MAX) wifi.removeFirst()
        wifi.addLast(o)
    }

    fun addGps(p: GpsPoint) {
        if (gps.size >= MAX) gps.removeFirst()
        gps.addLast(p)
    }

    fun addCell(o: CellObs) {
        if (cell.size >= MAX) cell.removeFirst()
        cell.addLast(o)
    }

    fun addNoise(o: NoiseObs) {
        if (noise.size >= MAX) noise.removeFirst()
        noise.addLast(o)
    }

    fun addNet(o: NetObs) {
        if (net.size >= MAX) net.removeFirst()
        net.addLast(o)
    }

    fun addMotion(t: Long) {
        if (motion.size >= MAX) motion.removeFirst()
        motion.addLast(t)
    }

    fun clear() {
        motion.clear()
        net.clear()
        noise.clear()
        cell.clear()
        wifi.clear()
        gps.clear()
    }

    private fun toPos(l: Location, src: String) = Pos(
        l.latitude, l.longitude,
        if (l.hasAltitude()) l.altitude else null,
        if (l.hasAccuracy()) l.accuracy else null,
        src, l.time
    )

    /** GPS-Fix (max. 60 s alt), sonst Netzwerk-Position (max. 120 s alt), sonst null. */
    fun currentPos(): Pos? {
        val now = System.currentTimeMillis()
        gpsFix?.let { if (now - it.time < 60_000) return toPos(it, "gps") }
        netFix?.let { if (now - it.time < 120_000) return toPos(it, "netz") }
        return null
    }
}
