package app.funkscan

import org.junit.Assert.*
import org.junit.Test

class VCardTest {
    @Test fun fullCard() {
        assertEquals(
            "BEGIN:VCARD\r\nVERSION:3.0\r\nN:Muster;Eva Maria\r\nFN:Eva Maria Muster\r\nORG:Löt\\, Funk\\; Co\r\n" +
                "TEL:+49 30 123456\r\nEMAIL:eva@example.org\r\nURL:https://example.org\r\nEND:VCARD\r\n",
            VCard.build(" Eva Maria Muster ", "+49 30 123456", "eva@example.org", "example.org", "Löt, Funk; Co")
        )
    }

    @Test fun linkForAllPhones() {
        assertEquals(
            VCard.PAGE + "#n=J%C3%B6rg%20M%C3%BCller&t=+49%2030%201&e=j@example.org&w=example.org/a%3Fb%3D1%26c&o=L%C3%B6t%2C%20Funk%3B%20Co",
            VCard.link(" Jörg Müller", "+49 30 1", "j@example.org", "example.org/a?b=1&c", "Löt, Funk; Co")
        )
        assertEquals(VCard.PAGE + "#n=Eva", VCard.link("Eva", "", " ", "", ""))
    }

    @Test fun emptyFieldsOmitted() {
        assertEquals("BEGIN:VCARD\r\nVERSION:3.0\r\nN:;Eva\r\nFN:Eva\r\nEND:VCARD\r\n", VCard.build("Eva", " ", "", "", ""))
    }

    @Test fun noLineInjection() {
        val c = VCard.build("Eva\r\nTEL:1", "", "", "x.de\r\nTEL:2", "a\\b")
        assertFalse(c.lines().any { it.startsWith("TEL") })
        assertTrue(c.contains("ORG:a\\\\b\r\n"))
    }

    @Test fun typicalCardFitsSmallTagAndQr() {
        val c = VCard.build("Eva Muster", "+4930123456", "eva@example.org", "", "")
        assertTrue(3 + VCard.MIME.length + c.toByteArray().size <= 137) // NDEF-Kopf (kurz) + Typ + Inhalt
        assertNotNull(QrCode.encode(c))
    }

    @Test fun longCardTooBigForQr() {
        assertNull(QrCode.encode(VCard.build("Eva Muster", "+4930123456", "e".repeat(60) + "@example.org", "example.org/" + "w".repeat(60), "Firma")))
    }
}
