package io.github.isramorantebalrog.qrreader

import io.github.isramorantebalrog.qrreader.QrContent.AppLink
import io.github.isramorantebalrog.qrreader.QrContent.Contact
import io.github.isramorantebalrog.qrreader.QrContent.Email
import io.github.isramorantebalrog.qrreader.QrContent.Event
import io.github.isramorantebalrog.qrreader.QrContent.Link
import io.github.isramorantebalrog.qrreader.QrContent.Location
import io.github.isramorantebalrog.qrreader.QrContent.Phone
import io.github.isramorantebalrog.qrreader.QrContent.Product
import io.github.isramorantebalrog.qrreader.QrContent.Sms
import io.github.isramorantebalrog.qrreader.QrContent.Text
import io.github.isramorantebalrog.qrreader.QrContent.Wifi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrContentTest {
    private fun parse(text: String) = QrContent.parse(text)

    @Test
    fun links() {
        assertEquals(Link("https://example.com/a?b=c#d"), parse("https://example.com/a?b=c#d"))
        assertEquals(Link("https://EXAMPLE.COM/Menu"), parse("HTTPS://EXAMPLE.COM/Menu"))
        assertEquals(Link("https://www.example.com"), parse("www.example.com"))
        assertEquals(Link("https://insanoclothing.com"), parse("insanoclothing.com"))
        assertEquals(Link("https://example.com"), parse("URL:https://example.com"))
        assertEquals(Link("https://example.com"), parse("  https://example.com\n"))
    }

    @Test
    fun linkShowsTheRealHost() {
        fun host(url: String) = (parse(url) as Link).host
        assertEquals("evil.com", host("https://mibanco.com@evil.com/login"))
        assertEquals("evil.com", host("https://evil.com\\@mibanco.com"))
        assertEquals("example.com", host("https://Example.com:8443/x"))
        assertEquals("[::1]", host("http://[::1]:80/"))
        assertTrue((parse("https://mibanco.com@evil.com") as Link).isDisguised)
        assertTrue((parse("https://xn--pple-43d.com") as Link).isDisguised)
        assertTrue((parse("https://\u0430pple.com") as Link).isDisguised)
        assertFalse((parse("https://example.com/@usuario") as Link).isDisguised)
        assertTrue((parse("http://example.com") as Link).isUnencrypted)
        assertFalse((parse("https://example.com") as Link).isUnencrypted)
    }

    @Test
    fun textThatLooksLikeSomethingElse() {
        for (text in listOf("Hola mundo", "Nota: comprar discos", "archivo.txt", "http://", "https:// roto", "WIFI:", "geo:abc", "12:30", "", ":", "tel:")) {
            assertEquals(Text(text), parse(text))
        }
    }

    @Test
    fun dangerousSchemesAreNeverOpenable() {
        for (text in listOf("javascript:alert(1)", "javascript://x/%0aalert(1)", "file:///data/x", "content://sms", "intent://x#Intent;end", "data:text/html,x")) {
            assertEquals(Text(text), parse(text))
        }
    }

    @Test
    fun appLinks() {
        assertEquals(AppLink("otpauth://totp/x?secret=ABC"), parse("otpauth://totp/x?secret=ABC"))
        assertEquals(AppLink("bitcoin:1A1zP1?amount=1"), parse("bitcoin:1A1zP1?amount=1"))
        assertEquals(AppLink("whatsapp://send?phone=52"), parse("whatsapp://send?phone=52"))
    }

    @Test
    fun wifi() {
        assertEquals(Wifi("Gym", "pesado123", "WPA", false), parse("WIFI:T:WPA;S:Gym;P:pesado123;;"))
        assertEquals(Wifi("a;b:c", "p\\q\"r,", "WPA", true), parse("""WIFI:S:a\;b\:c;P:p\\q\"r\,;T:WPA;H:true;;"""))
        assertEquals(Wifi("Libre", "", "", false), parse("WIFI:T:nopass;S:Libre;;"))
        assertEquals(Wifi("Casa", "clave:con:puntos", "WPA", false), parse("wifi:s:Casa;p:clave:con:puntos;;"))
        assertEquals(Wifi("Red", "\\nada", "SAE", false), parse("""WIFI:T:SAE;S:Red;P:\\nada;;"""))
    }

    @Test
    fun vCard() {
        val card = "BEGIN:VCARD\r\nVERSION:3.0\r\nN:López;Ana;;;\r\nFN:Ana López\r\nORG:Gym\\, S.A.;Ventas\r\nTITLE:Coach\r\n" +
            "TEL;TYPE=CELL:+52 55 1234\r\nitem1.TEL:555\r\nEMAIL:ana@example.com\r\nADR;TYPE=WORK:;;Calle 1;CDMX;;01000;México\r\n" +
            "URL:https://example.com\r\nNOTE:Línea lar\r\n ga\\nOtra\r\nEND:VCARD"
        assertEquals(
            Contact(
                "Ana López", listOf("+52 55 1234", "555"), listOf("ana@example.com"), "Gym, S.A., Ventas", "Coach",
                "Calle 1, CDMX, 01000, México", "https://example.com", "Línea larga\nOtra",
            ),
            parse(card),
        )
    }

    @Test
    fun oldContactFormats() {
        assertEquals(
            Contact("José Núñez", listOf("555")),
            parse("BEGIN:VCARD\nVERSION:2.1\nN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:N=C3=BA=C3=B1ez;Jos=\n=C3=A9;;;\nTEL;CELL:555\nEND:VCARD"),
        )
        assertEquals(
            Contact("Ana López", listOf("555", "556"), listOf("a@b.com")),
            parse("MECARD:N:López,Ana;TEL:555;TEL:556;EMAIL:a@b.com;;"),
        )
    }

    @Test
    fun messages() {
        assertEquals(Email("a@b.com", "Hola tú", "1+1"), parse("mailto:a@b.com?subject=Hola%20t%C3%BA&body=1+1"))
        assertEquals(Email("a@b.com"), parse("a@b.com"))
        assertEquals(Email("a@b.com", "S", "B;x"), parse("MATMSG:TO:a@b.com;SUB:S;BODY:B\\;x;;"))
        assertEquals(Phone("+525512345678"), parse("tel:+525512345678"))
        assertEquals(Sms("+5255", "Hola: ya voy"), parse("SMSTO:+5255:Hola: ya voy"))
        assertEquals(Sms("+5255", "Hola"), parse("sms:+5255?body=Hola"))
        assertEquals(Email("a@b.com", "100%"), parse("mailto:a@b.com?subject=100%"))
    }

    @Test
    fun locations() {
        assertEquals(Location("geo:19.43,-99.13?q=19.43,-99.13", "19.43,-99.13"), parse("geo:19.43,-99.13"))
        assertEquals(Location("geo:0,0?q=Zocalo%20CDMX", "Zocalo CDMX"), parse("geo:0,0?q=Zocalo%20CDMX"))
        assertEquals(Text("geo:190,0"), parse("geo:190,0"))
    }

    @Test
    fun events() {
        fun event(vararg lines: String) =
            parse("BEGIN:VCALENDAR\nBEGIN:VTIMEZONE\nDTSTART:19700101T000000\nEND:VTIMEZONE\nBEGIN:VEVENT\n${lines.joinToString("\n")}\nEND:VEVENT\nEND:VCALENDAR")
        assertEquals(
            Event("Competencia", 1767261600000, 1767268800000, false, "Gym"),
            event("SUMMARY:Competencia", "DTSTART:20260101T100000Z", "DTEND:20260101T120000Z", "LOCATION:Gym"),
        )
        assertEquals(1767283200000, (event("DTSTART;TZID=America/Mexico_City:20260101T100000") as Event).start)
        assertEquals(Event("Día", 1767225600000, null, true), event("SUMMARY:Día", "DTSTART;VALUE=DATE:20260101"))
        assertEquals(null, (event("DTSTART:basura") as Event).start)
    }

    @Test
    fun products() {
        assertEquals(Product("7501031311309"), QrContent.parse("7501031311309", isProduct = true))
        assertEquals(Product("7501031311309"), Scan("7501031311309", "EAN_13").content)
        assertEquals(Text("7501031311309"), Scan("7501031311309", "QR_CODE").content)
    }
}
