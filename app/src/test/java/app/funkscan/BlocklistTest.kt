package app.funkscan

import org.junit.Assert.*
import org.junit.Test

class BlocklistTest {
    private val set = setOf("doubleclick.net", "ads.example.org")

    @Test fun matchesNameAndSubdomains() {
        assertTrue(Blocklist.hit("doubleclick.net", set))
        assertTrue(Blocklist.hit("stats.g.doubleclick.net", set))
        assertTrue(Blocklist.hit("ads.example.org", set))
    }

    @Test fun doesNotMatchSimilarOrParent() {
        assertFalse(Blocklist.hit("notdoubleclick.net", set))
        assertFalse(Blocklist.hit("example.org", set))
        assertFalse(Blocklist.hit("net", set))
        assertFalse(Blocklist.hit("", set))
    }

    @Test fun defaultsAreLowercaseDomains() {
        for (d in Blocklist.DEFAULTS) {
            assertEquals(d, d.lowercase()); assertTrue(d.contains('.')); assertFalse(d.startsWith("."))
        }
    }
}
