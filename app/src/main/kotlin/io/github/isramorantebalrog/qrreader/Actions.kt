package io.github.isramorantebalrog.qrreader

import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.PersistableBundle
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import androidx.core.net.toUri
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone

/** Cómo se muestra un código y qué hace su botón principal. */
class Presentation(
    val type: Int,
    val title: String,
    val detail: String = "",
    val warning: Int? = null,
    val actionLabel: Int,
    val copyLabel: Int = R.string.copy,
    val copyText: String,
    val isSecret: Boolean = false,
    val action: (Activity) -> Unit,
)

fun Scan.present(context: Context): Presentation = when (val c = content) {
    is QrContent.Link -> Presentation(
        R.string.type_link, c.host, c.url,
        warning = when {
            c.isDisguised -> R.string.warn_disguised
            c.isUnencrypted -> R.string.warn_http
            else -> null
        },
        actionLabel = R.string.action_open, copyText = c.url,
    ) { it.launch(Intent(Intent.ACTION_VIEW, c.url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }

    is QrContent.AppLink -> Presentation(
        R.string.type_app, c.uri, actionLabel = R.string.action_open, copyText = c.uri,
    ) { it.launch(Intent(Intent.ACTION_VIEW, c.uri.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }

    is QrContent.Wifi -> {
        val intent = wifiIntent(c)
        Presentation(
            R.string.type_wifi, c.ssid,
            detail = if (c.security.isEmpty()) context.getString(R.string.wifi_open)
            else context.getString(R.string.wifi_password, c.password),
            actionLabel = if (intent != null) R.string.action_connect else R.string.action_wifi_settings,
            copyLabel = if (c.password.isEmpty()) R.string.copy else R.string.copy_password,
            copyText = c.password.ifEmpty { c.ssid },
            isSecret = c.password.isNotEmpty(),
        ) {
            if (intent == null || !it.tryLaunch(intent)) {
                if (c.password.isNotEmpty()) it.copy(c.password, secret = true)
                it.launch(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        }
    }

    is QrContent.Contact -> Presentation(
        R.string.type_contact, c.name.ifEmpty { c.organization },
        detail = (listOf(c.jobTitle, c.organization) + c.phones + c.emails + listOf(c.address, c.website, c.note))
            .filter(String::isNotEmpty).joinToString("\n"),
        actionLabel = R.string.action_add_contact, copyText = text,
    ) { it.launch(contactIntent(c)) }

    is QrContent.Email -> Presentation(
        R.string.type_email, c.to, listOf(c.subject, c.body).filter(String::isNotEmpty).joinToString("\n\n"),
        actionLabel = R.string.action_email, copyText = c.to,
    ) {
        val uri = "mailto:${Uri.encode(c.to, "@,")}?subject=${Uri.encode(c.subject)}&body=${Uri.encode(c.body)}"
        it.launch(Intent(Intent.ACTION_SENDTO, uri.toUri()))
    }

    is QrContent.Phone -> Presentation(
        R.string.type_phone, c.number, actionLabel = R.string.action_call, copyText = c.number,
    ) { it.launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", c.number, null))) }

    is QrContent.Sms -> Presentation(
        R.string.type_sms, c.number, c.body, actionLabel = R.string.action_sms, copyText = c.body.ifEmpty { c.number },
    ) { it.launch(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", c.number, null)).putExtra("sms_body", c.body)) }

    is QrContent.Location -> Presentation(
        R.string.type_location, c.label, actionLabel = R.string.action_map, copyText = c.label,
    ) { it.launch(Intent(Intent.ACTION_VIEW, c.uri.toUri())) }

    is QrContent.Event -> Presentation(
        R.string.type_event, c.title.ifEmpty { context.getString(R.string.type_event) },
        detail = listOf(eventTime(c), c.location, c.description).filter(String::isNotEmpty).joinToString("\n"),
        actionLabel = R.string.action_event, copyText = text,
    ) { it.launch(eventIntent(c)) }

    is QrContent.Product -> Presentation(
        R.string.type_product, c.code, actionLabel = R.string.action_search, copyText = c.code,
    ) { it.search(c.code) }

    is QrContent.Text -> Presentation(
        R.string.type_text, "", c.text, actionLabel = R.string.action_search, copyText = c.text,
    ) { it.search(c.text) }
}

private fun wifiIntent(wifi: QrContent.Wifi): Intent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    return try {
        val network = WifiNetworkSuggestion.Builder().setSsid(wifi.ssid).setIsHiddenSsid(wifi.hidden)
        when {
            wifi.security.isEmpty() -> Unit
            wifi.security == "SAE" || wifi.security == "WPA3" -> network.setWpa3Passphrase(wifi.password)
            wifi.security.startsWith("WPA") && "EAP" !in wifi.security -> network.setWpa2Passphrase(wifi.password)
            else -> return null // WEP y redes empresariales: Android no deja agregarlas así.
        }
        Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
            .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(network.build()))
    } catch (_: IllegalArgumentException) {
        null // Contraseña con un largo o caracteres que WPA no admite.
    } catch (_: IllegalStateException) {
        null
    }
}

private fun contactIntent(c: QrContent.Contact) =
    Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).apply {
        putExtra(ContactsContract.Intents.Insert.NAME, c.name)
        putExtra(ContactsContract.Intents.Insert.COMPANY, c.organization)
        putExtra(ContactsContract.Intents.Insert.JOB_TITLE, c.jobTitle)
        putExtra(ContactsContract.Intents.Insert.POSTAL, c.address)
        putExtra(
            ContactsContract.Intents.Insert.NOTES,
            listOf(c.website, c.note).filter(String::isNotEmpty).joinToString("\n"),
        )
        val phoneKeys = listOf(
            ContactsContract.Intents.Insert.PHONE,
            ContactsContract.Intents.Insert.SECONDARY_PHONE,
            ContactsContract.Intents.Insert.TERTIARY_PHONE,
        )
        val emailKeys = listOf(
            ContactsContract.Intents.Insert.EMAIL,
            ContactsContract.Intents.Insert.SECONDARY_EMAIL,
            ContactsContract.Intents.Insert.TERTIARY_EMAIL,
        )
        phoneKeys.zip(c.phones).forEach { (key, value) -> putExtra(key, value) }
        emailKeys.zip(c.emails).forEach { (key, value) -> putExtra(key, value) }
    }

private fun eventIntent(e: QrContent.Event) =
    Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
        putExtra(CalendarContract.Events.TITLE, e.title)
        putExtra(CalendarContract.Events.EVENT_LOCATION, e.location)
        putExtra(CalendarContract.Events.DESCRIPTION, e.description)
        putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, e.allDay)
        e.start?.let { putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
        e.end?.let { putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
    }

private fun eventTime(e: QrContent.Event): String {
    val start = e.start ?: return ""
    val format = if (e.allDay) {
        DateFormat.getDateInstance(DateFormat.FULL).apply { timeZone = TimeZone.getTimeZone("UTC") }
    } else {
        DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT)
    }
    return format.format(Date(start))
}

private fun Activity.search(query: String) {
    launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query))
}

private fun Activity.tryLaunch(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false // Un enlace puede apuntar a una pantalla privada de otra app.
}

fun Activity.launch(intent: Intent) {
    if (!tryLaunch(intent)) Toast.makeText(this, R.string.no_app, Toast.LENGTH_LONG).show()
}

fun Context.copy(text: String, secret: Boolean = false) {
    val clip = ClipData.newPlainText(getString(R.string.app_name), text)
    if (secret && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    // Desde Android 13 el sistema ya avisa que se copió.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }
}
