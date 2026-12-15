package app.funkscan

import android.bluetooth.le.ScanRecord

data class TrackerMatch(val name: String, val note: String)

/**
 * Heuristische Erkennung bekannter Tracker anhand der BLE-Werbedaten.
 * Erkennt Hersteller-/Service-Kennungen, kann aber nicht beweisen, dass ein Gerät ein Tracker ist
 * (und AirTag nicht sicher von anderem Find-My-Zubehör unterscheiden).
 */
object TrackerDetector {
    private const val APPLE = 0x004C

    fun shortUuid(u: android.os.ParcelUuid): Int? {
        val s = u.uuid.toString().lowercase()
        return if (s.startsWith("0000") && s.endsWith("-0000-1000-8000-00805f9b34fb")) s.substring(4, 8).toInt(16) else null
    }

    fun classify(rec: ScanRecord?): TrackerMatch? {
        if (rec == null) return null

        val shorts = HashSet<Int>()
        rec.serviceUuids?.forEach { u -> shortUuid(u)?.let { shorts += it } }
        rec.serviceData?.keys?.forEach { u -> shortUuid(u)?.let { shorts += it } }

        // Apple Find My / Offline Finding: Hersteller-ID 0x004C, Typ 0x12
        val apple = rec.getManufacturerSpecificData(APPLE)
        if (apple != null && apple.isNotEmpty() && (apple[0].toInt() and 0xFF) == 0x12) {
            return TrackerMatch("Apple Find My (AirTag oder Zubehör)", "Offline-Finding-Paket, Typ 0x12")
        }
        // Google Find Hub / Find My Device Network: Service-Daten FEAA mit Frametyp 0x40/0x41
        val feaa = rec.serviceData?.entries?.firstOrNull { shortUuid(it.key) == 0xFEAA }?.value
        if (feaa != null && feaa.isNotEmpty()) {
            val ft = feaa[0].toInt() and 0xFF
            if (ft == 0x40 || ft == 0x41) {
                return TrackerMatch("Google Find Hub Tracker", "Frametyp 0x" + String.format("%02X", ft))
            }
        }
        if (0xFEED in shorts || 0xFEEC in shorts || 0xFD84 in shorts) {
            return TrackerMatch("Tile", "Service-UUID " + listOf(0xFEED, 0xFEEC, 0xFD84).filter { it in shorts }.joinToString { "%04X".format(it) })
        }
        if (0xFD5A in shorts) return TrackerMatch("Samsung SmartTag", "Service-UUID FD5A")
        if (0xFE33 in shorts || 0xFE65 in shorts) return TrackerMatch("Chipolo", "Service-UUID " + listOf(0xFE33, 0xFE65).filter { it in shorts }.joinToString { "%04X".format(it) })
        return null
    }

    /** Grobe Zusatzinfo für Nicht-Tracker (nur zur Anzeige). */
    fun describeOther(rec: ScanRecord?): String? {
        if (rec == null) return null
        val apple = rec.getManufacturerSpecificData(APPLE)
        if (apple != null && apple.isNotEmpty()) {
            return when (apple[0].toInt() and 0xFF) {
                0x02 -> "iBeacon"
                0x07 -> "Apple Proximity (z. B. AirPods)"
                0x0C -> "Apple Handoff"
                0x10 -> "Apple Nearby Info"
                else -> "Apple-Gerät"
            }
        }
        val shorts = HashSet<Int>()
        rec.serviceUuids?.forEach { u -> shortUuid(u)?.let { shorts += it } }
        rec.serviceData?.keys?.forEach { u -> shortUuid(u)?.let { shorts += it } }
        if (0xFEAA in shorts) return "Eddystone"
        if (0xFE2C in shorts) return "Google Fast Pair"
        if (0x180D in shorts) return "Herzfrequenz-Sensor"
        return null
    }
}
