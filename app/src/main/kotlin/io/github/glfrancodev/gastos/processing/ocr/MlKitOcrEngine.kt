package io.github.glfrancodev.gastos.processing.ocr

import android.graphics.Bitmap
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Adaptador interno sobre el reconocedor de texto para poder testear el ciclo de vida en Robolectric. */
internal interface BitmapTextRecognizer : Closeable {
    /**
     * Reconoce el texto de [bitmap] y llama a [onComplete] al terminar. Recién en [onComplete] es
     * seguro reciclar [bitmap].
     */
    fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit)
}

/** Implementación real con ML Kit Text Recognition v2 (modelo latino empaquetado, sin red). */
private class MlKitBitmapTextRecognizer : BitmapTextRecognizer {
    private val client: TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        client.process(image).addOnCompleteListener { task ->
            val result =
                when {
                    task.isSuccessful -> Result.success(task.result.text)
                    task.isCanceled -> Result.failure(CancellationException("ML Kit task cancelled"))
                    else -> Result.failure(task.exception ?: IllegalStateException("ML Kit OCR failed"))
                }
            onComplete(result)
        }
    }

    override fun close() {
        client.close()
    }
}

/**
 * Implementación de [OcrEngine] con ML Kit empaquetado (alfabeto latino, sin conexión).
 *
 * - Decodifica la imagen en [ioDispatcher] con tamaño acotado ([OcrBitmapDecoder]) para gama baja.
 * - Corre el reconocimiento en [defaultDispatcher] y es cancelable.
 * - Garantiza `bitmap.recycle()` una sola vez cuando el motor terminó de usar el bitmap (también
 *   si la corrutina se canceló en el medio, esperando a que termine la tarea subyacente para no
 *   reciclar memoria en uso).
 * - Crea el cliente de ML Kit recién al primer uso; no inicializa nada al construir la instancia.
 */
class MlKitOcrEngine internal constructor(
    private val ioDispatcher: CoroutineDispatcher,
    private val defaultDispatcher: CoroutineDispatcher,
    private val maxDimensionPx: Int,
    private val maxPixels: Int,
    private val recognizerFactory: () -> BitmapTextRecognizer
) : OcrEngine,
    Closeable {
    constructor(
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
        maxDimensionPx: Int = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
        maxPixels: Int = OcrBitmapDecoder.DEFAULT_MAX_PIXELS
    ) : this(
        ioDispatcher = ioDispatcher,
        defaultDispatcher = defaultDispatcher,
        maxDimensionPx = maxDimensionPx,
        maxPixels = maxPixels,
        recognizerFactory = ::MlKitBitmapTextRecognizer
    )

    private val recognizerLock = Any()
    private var recognizer: BitmapTextRecognizer? = null
    private var closed = false

    override suspend fun recognize(imageFile: File): OcrResult {
        val decoded =
            withContext(ioDispatcher) {
                currentCoroutineContext().ensureActive()
                OcrBitmapDecoder.decode(imageFile, maxDimensionPx, maxPixels)
            }
        val bitmap =
            when (decoded) {
                is BitmapDecodeResult.Decoded -> decoded.bitmap
                is BitmapDecodeResult.Failed -> return OcrResult.Failure(decoded.error)
            }
        return recognizeDecodedBitmap(bitmap)
    }

    override fun close() {
        val toClose =
            synchronized(recognizerLock) {
                closed = true
                recognizer.also { recognizer = null }
            }
        toClose?.close()
    }

    // ML Kit y las capas de Android pueden fallar con distintas excepciones en tiempo de ejecución;
    // se traducen a un error tipado sin romper el worker y reciclando el bitmap.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun recognizeDecodedBitmap(bitmap: Bitmap): OcrResult {
        val recycled = AtomicBoolean(false)
        fun recycleOnce() {
            if (recycled.compareAndSet(false, true) && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }

        var handedOff = false
        return try {
            withContext(defaultDispatcher) {
                currentCoroutineContext().ensureActive()
                suspendCancellableCoroutine { continuation ->
                    val resumed = AtomicBoolean(false)
                    try {
                        val activeRecognizer = getRecognizer()
                        handedOff = true
                        activeRecognizer.recognize(bitmap) { result ->
                            recycleOnce()
                            if (resumed.compareAndSet(false, true) && continuation.isActive) {
                                continuation.resume(mapResult(result))
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        recycleOnce()
                        throw cancelled
                    } catch (_: OutOfMemoryError) {
                        recycleOnce()
                        if (resumed.compareAndSet(false, true) && continuation.isActive) {
                            continuation.resume(OcrResult.Failure(OcrError.OutOfMemory))
                        }
                    } catch (error: Exception) {
                        recycleOnce()
                        if (resumed.compareAndSet(false, true) && continuation.isActive) {
                            continuation.resume(OcrResult.Failure(mapThrowable(error)))
                        }
                    }
                }
            }
        } finally {
            if (!handedOff) {
                recycleOnce()
            }
        }
    }

    private fun getRecognizer(): BitmapTextRecognizer = synchronized(recognizerLock) {
        check(!closed) { "MlKitOcrEngine is closed" }
        recognizer ?: recognizerFactory().also { recognizer = it }
    }

    private fun mapResult(result: Result<String>): OcrResult = result.fold(
        onSuccess = { OcrResult.Success(it) },
        onFailure = { OcrResult.Failure(mapThrowable(it)) }
    )

    private fun mapThrowable(error: Throwable): OcrError = when (error) {
        is OutOfMemoryError -> OcrError.OutOfMemory
        is IOException -> OcrError.IoFailure
        is MlKitException -> OcrError.EngineFailure(engineCode = error.errorCode)
        else -> OcrError.EngineFailure()
    }
}
