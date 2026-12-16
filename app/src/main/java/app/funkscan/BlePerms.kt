package app.funkscan

/** Welche Bluetooth-Laufzeit-Berechtigungen ein Android-Stand verlangt (ohne Android-Klassen, damit testbar). */
object BlePerms {
    const val SCAN = "android.permission.BLUETOOTH_SCAN"
    const val CONNECT = "android.permission.BLUETOOTH_CONNECT"

    /** Ab API 31 (Android 12) SCAN und CONNECT, davor keine (BLUETOOTH/BLUETOOTH_ADMIN sind normale Berechtigungen). */
    fun needed(sdk: Int): List<String> = if (sdk >= 31) listOf(SCAN, CONNECT) else emptyList()
}
