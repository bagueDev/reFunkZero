package app.funkscan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchLogicTest {
    private val wpa2 = "[WPA2-PSK-CCMP][ESS]"
    private val cfg = WatchConfig("Zuhause", setOf("aa:aa:aa:aa:aa:01"), 3)

    private fun net(ssid: String, bssid: String, caps: String = wpa2) = WatchNet(ssid, bssid, 2412, -50, caps)

    @Test
    fun ranks() {
        assertEquals(0, WatchLogic.rank("[ESS]"))
        assertEquals(1, WatchLogic.rank("[WEP][ESS]"))
        assertEquals(2, WatchLogic.rank("[WPA-PSK-TKIP][ESS]"))
        assertEquals(2, WatchLogic.rank("[WPA-PSK-TKIP][WPA2-PSK-CCMP][ESS]"))
        assertEquals(3, WatchLogic.rank(wpa2))
        assertEquals(3, WatchLogic.rank("[RSN-PSK-CCMP+SAE-CCMP][ESS]"))
        assertEquals(4, WatchLogic.rank("[RSN-SAE-CCMP][ESS]"))
    }

    @Test
    fun trustedNetIsInconspicuous() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Zuhause", "AA:AA:AA:AA:AA:01")))
        assertEquals(Sev.OK, WatchLogic.worst(f))
    }

    @Test
    fun unknownBssidWarns() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Zuhause", "AA:AA:AA:AA:AA:01"), net("Zuhause", "BB:BB:BB:BB:BB:02")))
        assertEquals(Sev.WARN, WatchLogic.worst(f))
        assertTrue(f.any { it.sev == Sev.WARN && it.bssid == "BB:BB:BB:BB:BB:02" })
    }

    @Test
    fun trustingRepeaterClearsWarning() {
        val c = cfg.copy(trusted = cfg.trusted + "bb:bb:bb:bb:bb:02")
        val f = WatchLogic.evaluate(c, listOf(net("Zuhause", "AA:AA:AA:AA:AA:01"), net("Zuhause", "BB:BB:BB:BB:BB:02")))
        assertEquals(Sev.OK, WatchLogic.worst(f))
    }

    @Test
    fun downgradeWarns() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Zuhause", "AA:AA:AA:AA:AA:01", "[WEP][ESS]")))
        assertEquals(Sev.WARN, WatchLogic.worst(f))
    }

    @Test
    fun openTwinWarns() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Zuhause", "CC:CC:CC:CC:CC:03", "[ESS]")))
        assertEquals(Sev.WARN, WatchLogic.worst(f))
    }

    @Test
    fun wpsIsOnlyInfo() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Zuhause", "AA:AA:AA:AA:AA:01", "[WPA2-PSK-CCMP][WPS][ESS]")))
        assertEquals(Sev.INFO, WatchLogic.worst(f))
    }

    @Test
    fun lookalikeNameWarns() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Zuhause", "AA:AA:AA:AA:AA:01"), net("zuhause ", "DD:DD:DD:DD:DD:04")))
        assertTrue(f.any { it.sev == Sev.WARN && it.bssid == "DD:DD:DD:DD:DD:04" })
    }

    @Test
    fun foreignNeighborIsIgnored() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Zuhause", "AA:AA:AA:AA:AA:01"), net("Nachbar", "EE:EE:EE:EE:EE:05")))
        assertEquals(Sev.OK, WatchLogic.worst(f))
    }

    @Test
    fun notVisibleIsInfo() {
        val f = WatchLogic.evaluate(cfg, listOf(net("Nachbar", "EE:EE:EE:EE:EE:05")))
        assertEquals(Sev.INFO, WatchLogic.worst(f))
    }
}
