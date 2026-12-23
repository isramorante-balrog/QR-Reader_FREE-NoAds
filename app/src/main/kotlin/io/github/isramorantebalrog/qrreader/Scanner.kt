package io.github.isramorantebalrog.qrreader

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import androidx.camera.core.ImageProxy
import androidx.core.graphics.createBitmap
import zxingcpp.BarcodeReader
import zxingcpp.BarcodeReader.Format
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.max

data class Scan(val text: String, val format: String) {
    val content: QrContent get() = QrContent.parse(text, format in PRODUCT_FORMATS)

    private companion object {
        val PRODUCT_FORMATS = setOf("EAN_13", "EAN_8", "UPC_A", "UPC_E", "ISBN", "EAN_UPC")
    }
}

/** Único hilo de fondo de la app: cámara, imágenes e historial van en orden y sin pisarse. */
val worker: ExecutorService = Executors.newSingleThreadExecutor()

/** Se crea y se usa solo desde [worker]. Cargar el lector nativo toma unos milisegundos. */
val scanner by lazy(::Scanner)

/** Lee códigos de la cámara y de imágenes. */
class Scanner {
    private val reader = BarcodeReader()
    private var frame = 0
    private var lastLinear: Scan? = null

    /** El código más cercano al centro de la vista, o null. */
    fun read(image: ImageProxy): Scan? {
        // Casi todos los códigos salen con el pase rápido; el completo (invertidos y de lado) va uno de cada tres.
        reader.options = if (frame++ % 3 == 2) THOROUGH else FAST
        val quarterTurn = image.imageInfo.rotationDegrees % 180 != 0
        val crop = image.cropRect
        val centerX = (if (quarterTurn) crop.height() else crop.width()) / 2f
        val centerY = (if (quarterTurn) crop.width() else crop.height()) / 2f
        val nearest = reader.read(image)
            .filter { it.error == null && !it.text.isNullOrEmpty() }
            .minByOrNull {
                val p = it.position
                val x = (p.topLeft.x + p.topRight.x + p.bottomLeft.x + p.bottomRight.x) / 4f
                val y = (p.topLeft.y + p.topRight.y + p.bottomLeft.y + p.bottomRight.y) / 4f
                hypot(x - centerX, y - centerY)
            } ?: return null
        val scan = Scan(nearest.text!!, nearest.format.name)
        if (nearest.format.name !in LINEAR_NAMES) return scan
        // Los códigos de barras casi no traen corrección de errores: se aceptan al leer dos veces lo mismo.
        val confirmed = scan == lastLinear
        lastLinear = scan
        return scan.takeIf { confirmed }
    }

    /** Todos los códigos distintos de una imagen. */
    @Throws(IOException::class)
    fun read(resolver: ContentResolver, uri: Uri): List<Scan> = read(load(resolver, uri))

    fun read(bitmap: Bitmap): List<Scan> {
        reader.options = STILL
        for (scale in floatArrayOf(1f, 0.5f, 2f)) {
            if (scale > 1f && max(bitmap.width, bitmap.height) > MAX_SIDE / 2) continue
            val found = reader.read(onWhite(bitmap, scale))
                .filter { it.error == null && !it.text.isNullOrEmpty() }
                .map { Scan(it.text!!, it.format.name) }
                .distinct()
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    /** Margen blanco para capturas recortadas al ras y fondo para PNG transparentes. */
    private fun onWhite(source: Bitmap, scale: Float): Bitmap {
        val width = max(1, (source.width * scale).toInt())
        val height = max(1, (source.height * scale).toInt())
        val margin = max(16, max(width, height) / 12)
        val result = createBitmap(width + 2 * margin, height + 2 * margin)
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, null, Rect(margin, margin, margin + width, margin + height), SMOOTH)
        }
        return result
    }

    private fun load(resolver: ContentResolver, uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(resolver, uri) { BitmapFactory.decodeStream(it, null, bounds) }
        val side = max(bounds.outWidth, bounds.outHeight)
        if (side <= 0) throw IOException("Not an image")
        var sample = 1
        while (side / sample > MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return open(resolver, uri) { BitmapFactory.decodeStream(it, null, options) } ?: throw IOException("Not an image")
    }

    private fun <T> open(resolver: ContentResolver, uri: Uri, block: (java.io.InputStream) -> T): T =
        (resolver.openInputStream(uri) ?: throw IOException("Cannot open image")).use(block)

    private companion object {
        const val MAX_SIDE = 4096
        val SMOOTH = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        val LINEAR = setOf(
            Format.EAN_UPC, Format.CODE_128, Format.CODE_39, Format.CODE_93,
            Format.ITF, Format.CODABAR, Format.DATA_BAR,
        )
        val MATRIX = setOf(
            Format.QR_CODE, Format.MICRO_QR_CODE, Format.RMQR_CODE,
            Format.DATA_MATRIX, Format.AZTEC, Format.PDF_417,
        )
        val MATRIX_PREFIXES = listOf("QR_CODE", "MICRO_QR", "RMQR", "DATA_MATRIX", "AZTEC", "PDF_417", "COMPACT_PDF", "MICRO_PDF")
        val LINEAR_NAMES = Format.entries.map { it.name }.filter { n -> MATRIX_PREFIXES.none(n::startsWith) }.toSet()

        val FAST = BarcodeReader.Options(formats = MATRIX + LINEAR, tryHarder = true, tryDownscale = true)
        val THOROUGH = FAST.copy(tryRotate = true, tryInvert = true)
        val STILL = THOROUGH.copy(tryDenoise = true)
    }
}
