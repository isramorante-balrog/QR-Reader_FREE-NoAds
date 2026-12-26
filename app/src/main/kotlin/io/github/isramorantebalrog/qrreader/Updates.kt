package io.github.isramorantebalrog.qrreader

import android.content.Context
import androidx.core.content.edit
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Avisa si hay una versión nueva en GitHub. Es lo único para lo que la app usa internet:
 * pregunta a qué versión lleva releases/latest y no manda ningún dato del usuario.
 */
class Updates(private val context: Context) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    val installed: String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    var automatic: Boolean
        get() = prefs.getBoolean("automatic", true)
        set(value) = prefs.edit { putBoolean("automatic", value) }

    /** La versión nueva que falta por avisar, o null. */
    val pending: String?
        get() = prefs.getString("latest", null)
            ?.takeIf { isNewer(it, installed) && it != prefs.getString("dismissed", null) }

    fun dismiss(version: String) = prefs.edit { putString("dismissed", version) }

    /** Revisa si ya pasó un día. Sin conexión no dice nada y lo intenta al volver a abrir la app. */
    fun checkDaily(onChecked: () -> Unit) {
        val elapsed = System.currentTimeMillis() - prefs.getLong("checked", 0)
        if (automatic && elapsed !in 0 until DAY_MILLIS) check { if (it != null) onChecked() }
    }

    /** Pregunta ahora, en su propio hilo para no frenar la lectura. Entrega null si no se pudo. */
    fun check(onResult: (String?) -> Unit) {
        thread(name = "updates") {
            val latest = try {
                fetchLatest()
            } catch (_: IOException) {
                null
            }
            if (latest != null) {
                prefs.edit {
                    putString("latest", latest)
                    putLong("checked", System.currentTimeMillis())
                }
            }
            onResult(latest)
        }
    }

    companion object {
        /** El primer nombre del repositorio. GitHub lleva al actual, así que sirve antes y después de renombrarlo. */
        const val PAGE = "https://github.com/isramorante-balrog/QR-Reader_FREE-NoAds/releases/latest"
        private const val SITE = "https://github.com/"
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        private const val TIMEOUT_MILLIS = 10_000
        private val TAG = Regex("/releases/tag/v?(\\d{1,6}(?:\\.\\d{1,6}){0,3})$")

        @Throws(IOException::class)
        fun fetchLatest(): String? {
            var page = PAGE
            // Si el repositorio cambió de nombre, la primera respuesta lleva al nuevo y la segunda a la versión.
            repeat(3) {
                val location = redirectOf(page) ?: return null
                versionIn(location)?.let { return it }
                if (!location.startsWith(SITE)) return null
                page = location
            }
            return null
        }

        private fun redirectOf(page: String): String? {
            val connection = URL(page).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "HEAD"
                connection.instanceFollowRedirects = false
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                // El valor por defecto incluye el modelo del teléfono.
                connection.setRequestProperty("User-Agent", "QR-Reader")
                return connection.getHeaderField("Location")
            } finally {
                connection.disconnect()
            }
        }

        fun versionIn(location: String?): String? = location?.let { TAG.find(it)?.groupValues?.get(1) }

        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(version: String) = version.split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
                if (difference != 0) return difference > 0
            }
            return false
        }
    }
}
