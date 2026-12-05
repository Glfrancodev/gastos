package io.github.glfrancodev.gastos.capture

import android.graphics.Bitmap
import androidx.core.graphics.scale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Lo que quedó de la captura de un intento: la miniatura o el error. */
sealed interface ScreenshotSummary {
    /**
     * @property width ancho de la captura completa, en píxeles.
     * @property height alto de la captura completa, en píxeles.
     * @property blackRatio proporción de píxeles casi negros de la miniatura (0–1). Una ventana
     *   segura sale negra en Android < 14, sin error.
     */
    class Captured(val thumbnail: Bitmap, val width: Int, val height: Int, val blackRatio: Float) : ScreenshotSummary

    data class Failed(val error: ScreenshotError, val code: Int?) : ScreenshotSummary

    companion object {
        /** Ancho de la miniatura que se guarda en memoria. */
        const val THUMBNAIL_WIDTH_PX = 240

        /** Arma el resumen de una captura completa. Corre fuera del hilo principal. */
        fun of(screenshot: Bitmap): Captured {
            val width = THUMBNAIL_WIDTH_PX.coerceAtMost(screenshot.width)
            val height = (screenshot.height * width.toFloat() / screenshot.width).roundToInt().coerceAtLeast(1)
            // Si no hace falta achicarla, scale() devuelve la misma captura, que el capturador
            // libera al terminar: en ese caso se copia.
            val scaled = screenshot.scale(width, height)
            val thumbnail = if (scaled === screenshot) screenshot.copy(Bitmap.Config.ARGB_8888, false) else scaled
            val pixels = IntArray(width * height)
            thumbnail.getPixels(pixels, 0, width, 0, 0, width, height)
            return Captured(thumbnail, screenshot.width, screenshot.height, blackPixelRatio(pixels))
        }
    }
}

/**
 * Un toque en el botón, con lo que se pudo medir.
 *
 * @property foregroundPackage paquete de la app en pantalla, o `null` si no se encontró.
 * @property screenText texto leído de la ventana, o `null` si no se encontró la app.
 */
data class CaptureAttempt(
    val id: Long,
    val atMillis: Long,
    val foregroundPackage: String?,
    val screenshot: ScreenshotSummary,
    val screenText: String?,
    val textReadMs: Long,
    val screenshotMs: Long
)

/**
 * Registro **en memoria** de los últimos intentos del spike de captura (F1). Se pierde al cerrarse
 * el proceso: no hay guardado permanente. Se escribe desde el hilo principal.
 */
object CaptureDiagnostics {
    const val MAX_ATTEMPTS = 10

    private val mutableAttempts = MutableStateFlow<List<CaptureAttempt>>(emptyList())
    private val mutableServiceConnected = MutableStateFlow(false)
    private var lastId = 0L

    /** Los últimos intentos, del más nuevo al más viejo. */
    val attempts: StateFlow<List<CaptureAttempt>> = mutableAttempts.asStateFlow()

    /** Si el servicio de accesibilidad está conectado en este proceso. */
    val serviceConnected: StateFlow<Boolean> = mutableServiceConnected.asStateFlow()

    fun nextId(): Long = ++lastId

    fun record(attempt: CaptureAttempt) {
        mutableAttempts.update { prependCapped(it, attempt, MAX_ATTEMPTS) }
    }

    fun clear() {
        mutableAttempts.value = emptyList()
    }

    fun setServiceConnected(connected: Boolean) {
        mutableServiceConnected.value = connected
    }
}

/** Agrega [item] al principio y descarta lo que pase de [max]. */
internal fun <T> prependCapped(list: List<T>, item: T, max: Int): List<T> = (listOf(item) + list).take(max)

/** Proporción (0–1) de píxeles casi negros en una lista de colores ARGB. */
internal fun blackPixelRatio(pixels: IntArray): Float {
    if (pixels.isEmpty()) return 0f
    val black = pixels.count { isNearBlack(it) }
    return black.toFloat() / pixels.size
}

private const val NEAR_BLACK_MAX_CHANNEL = 16

private const val CHANNEL_MASK = 0xFF
private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8

// Con corrimientos de bits y no con android.graphics.Color, para testearlo sin Android.
private fun isNearBlack(argb: Int): Boolean = (argb shr RED_SHIFT and CHANNEL_MASK) <= NEAR_BLACK_MAX_CHANNEL &&
    (argb shr GREEN_SHIFT and CHANNEL_MASK) <= NEAR_BLACK_MAX_CHANNEL &&
    (argb and CHANNEL_MASK) <= NEAR_BLACK_MAX_CHANNEL
