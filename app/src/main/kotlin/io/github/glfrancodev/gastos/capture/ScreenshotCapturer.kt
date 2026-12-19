package io.github.glfrancodev.gastos.capture

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.util.Log
import android.view.Display
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Por qué falló una captura, en las categorías que interesan para decidir el plan por banca. */
enum class ScreenshotError {
    /** La pantalla tiene una ventana segura (`FLAG_SECURE`). Android 14+ lo informa así. */
    SECURE_WINDOW,

    /** Se pidió otra captura antes del intervalo mínimo del sistema. */
    INTERVAL_TOO_SHORT,

    /** Cualquier otro error (código del sistema o imagen que no se pudo leer). */
    OTHER;

    companion object {
        // Son constantes que el compilador copia: en Android < 14 el código de ventana segura
        // simplemente nunca llega (ahí la ventana segura sale negra en la captura).
        @SuppressLint("InlinedApi")
        fun fromCode(code: Int): ScreenshotError = when (code) {
            AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW -> SECURE_WINDOW
            AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> INTERVAL_TOO_SHORT
            else -> OTHER
        }
    }
}

/** Resultado de una captura, ya procesada por quien la pidió. */
sealed interface ScreenshotOutcome<out T> {
    data class Success<T>(val value: T) : ScreenshotOutcome<T>

    /** @property code código del sistema, o `null` si el error es nuestro (imagen ilegible). */
    data class Failure(val error: ScreenshotError, val code: Int?) : ScreenshotOutcome<Nothing>
}

/**
 * Saca capturas de la pantalla con `takeScreenshot` (API 30+, sin diálogo).
 *
 * La imagen del sistema llega en un buffer de GPU: se copia a un [Bitmap] común en un hilo propio
 * y ahí se le pasa a `process` (en el spike arma la miniatura; en F2 la guarda en un archivo).
 * El bitmap se libera al terminar `process`, así que `process` no lo tiene que guardar.
 *
 * No aplica antirrebote: eso lo hace quien llama, con [TapDebouncer].
 */
class ScreenshotCapturer(private val service: AccessibilityService) {
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()

    /**
     * Pide una captura de la pantalla principal.
     *
     * @param process corre en el hilo propio con la captura completa.
     * @param onTaken corre en el hilo principal apenas el sistema entrega la captura, antes de
     *   procesarla: desde ahí ya se puede tapar la pantalla (por ejemplo, abrir la grabación).
     * @param onResult corre en el hilo principal. No se llama si antes se llamó a [close].
     */
    // Se atrapa cualquier error del sistema al pedir la captura: el gesto no se puede trabar.
    @Suppress("TooGenericExceptionCaught")
    fun <T> capture(process: (Bitmap) -> T, onTaken: () -> Unit = {}, onResult: (ScreenshotOutcome<T>) -> Unit) {
        val callback =
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    if (worker.isShutdown) {
                        // Se llamó a close() mientras se sacaba la captura: se descarta.
                        result.hardwareBuffer.close()
                        return
                    }
                    onTaken()
                    try {
                        worker.execute {
                            val outcome = convertSafely(result, process)
                            service.mainExecutor.execute { if (!worker.isShutdown) onResult(outcome) }
                        }
                    } catch (e: RejectedExecutionException) {
                        // Se llamó a close() mientras se sacaba la captura: se descarta.
                        Log.w(TAG, "Captura descartada: el servicio se cerró", e)
                        result.hardwareBuffer.close()
                    }
                }

                override fun onFailure(errorCode: Int) {
                    if (!worker.isShutdown) {
                        onResult(ScreenshotOutcome.Failure(ScreenshotError.fromCode(errorCode), errorCode))
                    }
                }
            }
        try {
            service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor, callback)
        } catch (e: RuntimeException) {
            // Por ejemplo, sin canTakeScreenshot en la configuración. Se informa como un error más
            // para que el toque siga su curso: el gesto no se puede trabar (plan, principio 1).
            Log.w(TAG, "takeScreenshot rechazado", e)
            onResult(ScreenshotOutcome.Failure(ScreenshotError.OTHER, code = null))
        }
    }

    /** Como [capture], pero suspende hasta el resultado. Si se cancela, el resultado se descarta. */
    suspend fun <T> awaitCapture(onTaken: () -> Unit = {}, process: (Bitmap) -> T): ScreenshotOutcome<T> =
        suspendCancellableCoroutine { continuation ->
            capture(process, onTaken) { outcome -> if (continuation.isActive) continuation.resume(outcome) }
        }

    /** Libera el hilo propio. Las capturas pendientes se descartan. */
    fun close() {
        worker.shutdown()
    }

    /**
     * Como [convert], pero cualquier error (buffer ilegible, falta de memoria al copiar, o un
     * `process` que falla, como un disco lleno en F2) vuelve como [ScreenshotError.OTHER]: una
     * excepción en el hilo propio mataría el proceso y dejaría el servicio en error.
     */
    @Suppress("TooGenericExceptionCaught")
    private fun <T> convertSafely(
        result: AccessibilityService.ScreenshotResult,
        process: (Bitmap) -> T
    ): ScreenshotOutcome<T> = try {
        convert(result, process)
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo procesar la captura", e)
        ScreenshotOutcome.Failure(ScreenshotError.OTHER, code = null)
    }

    private fun <T> convert(
        result: AccessibilityService.ScreenshotResult,
        process: (Bitmap) -> T
    ): ScreenshotOutcome<T> {
        val buffer = result.hardwareBuffer
        var hardware: Bitmap? = null
        val bitmap =
            try {
                hardware = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                hardware?.copy(Bitmap.Config.ARGB_8888, false)
            } finally {
                hardware?.recycle()
                buffer.close()
            }
        if (bitmap == null) return ScreenshotOutcome.Failure(ScreenshotError.OTHER, code = null)
        return try {
            ScreenshotOutcome.Success(process(bitmap))
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val TAG = "ScreenshotCapturer"
    }
}
