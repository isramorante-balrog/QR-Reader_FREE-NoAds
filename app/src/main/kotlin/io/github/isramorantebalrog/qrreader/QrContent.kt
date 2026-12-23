package io.github.isramorantebalrog.qrreader

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Lo que significa el texto de un código. Sin dependencias de Android para poder probarlo en la JVM. */
sealed interface QrContent {
    data class Link(val url: String) : QrContent {
        val host: String = hostOf(url)
        val isUnencrypted: Boolean = url.startsWith("http://", ignoreCase = true)

        /** Trucos comunes: "https://banco.com@otro.com" o letras de otro alfabeto que parecen latinas. */
        val isDisguised: Boolean =
            '@' in authorityOf(url) || host.split('.').any { it.startsWith("xn--") } || host.any { it.code > 127 }
    }

    data class AppLink(val uri: String) : QrContent
    data class Wifi(val ssid: String, val password: String, val security: String, val hidden: Boolean) : QrContent
    data class Contact(
        val name: String,
        val phones: List<String> = emptyList(),
        val emails: List<String> = emptyList(),
        val organization: String = "",
        val jobTitle: String = "",
        val address: String = "",
        val website: String = "",
        val note: String = "",
    ) : QrContent

    data class Email(val to: String, val subject: String = "", val body: String = "") : QrContent
    data class Phone(val number: String) : QrContent
    data class Sms(val number: String, val body: String = "") : QrContent
    data class Location(val uri: String, val label: String) : QrContent
    data class Event(
        val title: String,
        val start: Long?,
        val end: Long?,
        val allDay: Boolean,
        val location: String = "",
        val description: String = "",
    ) : QrContent

    data class Product(val code: String) : QrContent
    data class Text(val text: String) : QrContent

    companion object {
        private val SPACE = Regex("\\s")
        private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}")
        private val BARE_DOMAIN = Regex(
            "(www\\.[a-z0-9-]+(\\.[a-z0-9-]+)+|[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(com|net|org|edu|gov|gob|info|io|app|dev|me|mx|es|ar|cl|co|pe|us))" +
                "(:\\d+)?([/?#]\\S*)?",
            RegexOption.IGNORE_CASE,
        )
        private val APP_SCHEME = Regex("[a-z][a-z0-9+.-]*://\\S+", RegexOption.IGNORE_CASE)
        private val APP_SCHEMES_WITHOUT_SLASHES =
            setOf("bitcoin", "ethereum", "lightning", "litecoin", "upi", "spotify", "magnet", "facetime", "sip")

        /** Esquemas que tocan archivos o ejecutan cosas: se muestran como texto y nunca se abren. */
        private val BLOCKED_SCHEMES = setOf("file", "content", "javascript", "data", "intent", "android-app")

        fun parse(raw: String, isProduct: Boolean = false): QrContent {
            val text = raw.trim().removePrefix("\uFEFF")
            if (isProduct) return Product(text)
            val scheme = text.substringBefore(':', "").lowercase(Locale.ROOT)
            val rest = text.substringAfter(':', "")
            val parsed = when (scheme) {
                "http", "https" -> link(text)
                "url", "urlto" -> link(rest.trim())
                "wifi" -> wifi(rest)
                "mecard" -> meCard(rest)
                "begin" -> when {
                    rest.startsWith("VCARD", ignoreCase = true) -> vCard(text)
                    text.contains("BEGIN:VEVENT", ignoreCase = true) -> event(text)
                    else -> null
                }
                "mailto" -> mailto(rest)
                "matmsg" -> matMsg(rest)
                "tel" -> decode(rest).trim().ifEmpty { null }?.let(::Phone)
                "sms", "smsto", "mms", "mmsto" -> sms(rest)
                "geo" -> location(rest)
                else -> null
            }
            return parsed ?: when {
                EMAIL.matches(text) -> Email(text)
                BARE_DOMAIN.matches(text) -> Link("https://$text")
                isAppLink(text, scheme) -> AppLink(text)
                else -> Text(raw)
            }
        }

        private fun isAppLink(text: String, scheme: String): Boolean =
            scheme !in BLOCKED_SCHEMES && scheme != "http" && scheme != "https" && !SPACE.containsMatchIn(text) &&
                (APP_SCHEME.matches(text) || scheme in APP_SCHEMES_WITHOUT_SLASHES && text.length > scheme.length + 1)

        private fun link(text: String): QrContent? = when {
            SPACE.containsMatchIn(text) -> null
            text.startsWith("http://", true) || text.startsWith("https://", true) ->
                // Android distingue mayúsculas en el esquema: "HTTPS://" no abre ningún navegador.
                Link(text.substringBefore("://").lowercase(Locale.ROOT) + "://" + text.substringAfter("://"))
                    .takeIf { it.host.isNotEmpty() }
            BARE_DOMAIN.matches(text) -> Link("https://$text")
            else -> null
        }

        private fun authorityOf(url: String): String =
            url.substringAfter("://").takeWhile { it !in "/?#\\" }

        private fun hostOf(url: String): String {
            val authority = authorityOf(url).substringAfterLast('@')
            val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
            return host.lowercase(Locale.ROOT)
        }

        private fun wifi(body: String): QrContent? {
            val fields = fields(body)
            val ssid = fields["S"]?.firstOrNull().orEmpty()
            if (ssid.isEmpty()) return null
            val password = fields["P"]?.firstOrNull().orEmpty()
            val type = fields["T"]?.firstOrNull().orEmpty().uppercase(Locale.ROOT)
            val security = when {
                password.isEmpty() || type == "NOPASS" -> ""
                type.isEmpty() -> "WPA"
                else -> type
            }
            return Wifi(ssid, password, security, fields["H"]?.firstOrNull().equals("true", ignoreCase = true))
        }

        private fun meCard(body: String): QrContent? {
            val f = fields(body)
            fun first(key: String) = f[key]?.firstOrNull().orEmpty()
            // MECARD guarda "Apellido,Nombre".
            val name = first("N").split(',').map(String::trim).filter(String::isNotEmpty).reversed().joinToString(" ")
            return contactOrNull(
                Contact(
                    name, f["TEL"].orEmpty(), f["EMAIL"].orEmpty(), first("ORG"), first("TITLE"),
                    first("ADR"), first("URL"), first("NOTE"),
                ),
            )
        }

        private fun contactOrNull(c: Contact): Contact? =
            c.takeIf { it.name.isNotEmpty() || it.phones.isNotEmpty() || it.emails.isNotEmpty() || it.organization.isNotEmpty() }

        private fun matMsg(body: String): QrContent? {
            val f = fields(body)
            val to = f["TO"]?.firstOrNull() ?: return null
            return Email(to, f["SUB"]?.firstOrNull().orEmpty(), f["BODY"]?.firstOrNull().orEmpty())
        }

        private fun mailto(rest: String): QrContent? {
            val query = query(rest.substringAfter('?', ""))
            val to = decode(rest.substringBefore('?')).trim().ifEmpty { query["to"].orEmpty() }
            if (to.isEmpty()) return null
            return Email(to, query["subject"].orEmpty(), query["body"].orEmpty())
        }

        private fun sms(rest: String): QrContent? {
            val target = rest.removePrefix("//").substringBefore('?')
            val number = decode(target.substringBefore(':')).trim()
            if (number.isEmpty()) return null
            val body = target.substringAfter(':', "").ifEmpty { query(rest.substringAfter('?', ""))["body"].orEmpty() }
            return Sms(number, body)
        }

        private fun location(rest: String): QrContent? {
            val point = rest.substringBefore('?').substringBefore(';').split(',').map(String::trim)
            val lat = point.getOrNull(0)?.toDoubleOrNull() ?: return null
            val lon = point.getOrNull(1)?.toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            val place = query(rest.substringAfter('?', ""))["q"].orEmpty()
            val coordinates = "${point[0]},${point[1]}"
            // Con q= los mapas ponen un pin; sin él solo centran la vista.
            val uri = if (place.isEmpty()) "geo:$coordinates?q=$coordinates" else "geo:$rest"
            return Location(uri, place.ifEmpty { coordinates })
        }

        // --- vCard e iCalendar ---

        private class Line(val name: String, val params: List<String>, val value: String)

        private fun lines(text: String): List<Line> {
            val unfolded = text.replace("\r\n", "\n").replace('\r', '\n').replace(Regex("\n[ \t]"), "")
            val result = mutableListOf<Line>()
            val source = unfolded.split('\n').iterator()
            while (source.hasNext()) {
                val line = source.next()
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val head = line.substring(0, colon).split(';')
                var value = line.substring(colon + 1)
                if (head.any { it.contains("QUOTED-PRINTABLE", ignoreCase = true) }) {
                    while (value.endsWith("=") && source.hasNext()) value = value.dropLast(1) + source.next()
                    value = quotedPrintable(value)
                }
                // "item1.TEL" (iPhone) es un TEL con grupo.
                result += Line(head[0].substringAfterLast('.').uppercase(Locale.ROOT), head.drop(1), value.trim())
            }
            return result
        }

        private fun vCard(text: String): QrContent? {
            val lines = lines(text)
            fun all(name: String) = lines.filter { it.name == name }.map { unescape(it.value) }.filter(String::isNotEmpty)
            fun first(name: String) = all(name).firstOrNull().orEmpty()
            fun parts(name: String) = lines.firstOrNull { it.name == name }
                ?.let { splitEscaped(it.value, ';').map { p -> unescape(p).trim() } }.orEmpty()

            val structured = parts("N")
            // N es Apellido;Nombre;Segundo nombre;Prefijo;Sufijo.
            val name = first("FN").ifEmpty {
                listOf(3, 1, 2, 0, 4).mapNotNull(structured::getOrNull).filter(String::isNotEmpty).joinToString(" ")
            }
            return contactOrNull(
                Contact(
                    name = name,
                    phones = all("TEL").map { it.removePrefix("tel:") },
                    emails = all("EMAIL"),
                    organization = parts("ORG").filter(String::isNotEmpty).joinToString(", "),
                    jobTitle = first("TITLE"),
                    address = parts("ADR").filter(String::isNotEmpty).joinToString(", "),
                    website = first("URL"),
                    note = first("NOTE"),
                ),
            )
        }

        private fun event(text: String): QrContent {
            val lines = lines(text).dropWhile { !(it.name == "BEGIN" && it.value.equals("VEVENT", true)) }
            fun line(name: String) = lines.firstOrNull { it.name == name }
            fun value(name: String) = line(name)?.let { unescape(it.value) }.orEmpty()
            val start = line("DTSTART")
            return Event(
                title = value("SUMMARY"),
                start = start?.let(::time),
                end = line("DTEND")?.let(::time),
                allDay = start != null && 'T' !in start.value,
                location = value("LOCATION"),
                description = value("DESCRIPTION"),
            )
        }

        private fun time(line: Line): Long? {
            val value = line.value
            val zoneId = line.params.firstOrNull { it.startsWith("TZID=", true) }?.substringAfter('=')?.trim('"')
            val (pattern, zone) = when {
                // El calendario de Android espera los eventos de todo el día en UTC.
                'T' !in value -> "yyyyMMdd" to TimeZone.getTimeZone("UTC")
                value.endsWith("Z") -> "yyyyMMdd'T'HHmmss'Z'" to TimeZone.getTimeZone("UTC")
                zoneId != null && zoneId in TimeZone.getAvailableIDs() -> "yyyyMMdd'T'HHmmss" to TimeZone.getTimeZone(zoneId)
                else -> "yyyyMMdd'T'HHmmss" to TimeZone.getDefault()
            }
            return try {
                SimpleDateFormat(pattern, Locale.ROOT).apply {
                    timeZone = zone
                    isLenient = false
                }.parse(value)?.time
            } catch (_: ParseException) {
                null
            }
        }

        // --- Texto ---

        /** Campos "CLAVE:valor;" con escapes de barra invertida (WIFI, MECARD, MATMSG). */
        private fun fields(body: String): Map<String, List<String>> =
            splitEscaped(body, ';')
                .filter { ':' in it }
                .groupBy({ it.substringBefore(':').trim().uppercase(Locale.ROOT) }, { unescape(it.substringAfter(':'), newlines = false) })

        private fun splitEscaped(text: String, separator: Char): List<String> {
            val parts = mutableListOf<String>()
            val current = StringBuilder()
            var i = 0
            while (i < text.length) {
                val c = text[i]
                when {
                    c == '\\' && i + 1 < text.length -> current.append(c).append(text[++i])
                    c == separator -> {
                        parts += current.toString()
                        current.clear()
                    }
                    else -> current.append(c)
                }
                i++
            }
            parts += current.toString()
            return parts
        }

        private fun unescape(text: String, newlines: Boolean = true): String {
            if ('\\' !in text) return text
            val out = StringBuilder()
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (c == '\\' && i + 1 < text.length) {
                    val next = text[++i]
                    out.append(if (newlines && (next == 'n' || next == 'N')) '\n' else next)
                } else {
                    out.append(c)
                }
                i++
            }
            return out.toString()
        }

        private fun query(text: String): Map<String, String> =
            text.split('&').filter { '=' in it }
                .associate { it.substringBefore('=').lowercase(Locale.ROOT) to decode(it.substringAfter('=')) }

        private fun decode(text: String): String = try {
            // En estos URI el "+" es literal (lada internacional), no un espacio.
            URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            text
        }

        private fun quotedPrintable(text: String): String {
            val out = ByteArrayOutputStream()
            var i = 0
            while (i < text.length) {
                val byte = if (text[i] == '=' && i + 2 < text.length) text.substring(i + 1, i + 3).toIntOrNull(16) else null
                if (byte != null) {
                    out.write(byte)
                    i += 3
                } else {
                    val end = if (text[i].isHighSurrogate() && i + 1 < text.length) i + 2 else i + 1
                    out.write(text.substring(i, end).toByteArray())
                    i = end
                }
            }
            return String(out.toByteArray(), Charsets.UTF_8)
        }
    }
}
