package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlePermsTest {
    @Test
    fun noRuntimeAskBeforeAndroid12() {
        assertTrue(BlePerms.needed(23).isEmpty())   // Note 4, Android 6.0.1
        assertTrue(BlePerms.needed(30).isEmpty())   // Android 11
    }

    @Test
    fun scanAndConnectFromAndroid12() {
        assertEquals(listOf("android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"), BlePerms.needed(31))
        assertEquals(2, BlePerms.needed(34).size)
    }
}
