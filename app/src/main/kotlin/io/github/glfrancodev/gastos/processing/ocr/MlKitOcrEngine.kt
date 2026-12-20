package io.github.glfrancodev.gastos.processing.ocr

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val DirectExecutor = Executor(Runnable::run)

/** Adaptador interno sobre el reconocedor de texto para poder testear el ciclo de vida en Robolectric. */
internal interface BitmapTextRecognizer : Closeable {
    /**
     * Reconoce el texto de [bitmap] y llama a [onComplete] al terminar. Recién en [onComplete] es
     * seguro reciclar [bitmap] y liberar el turno de reconocimiento.
     */
    fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit)
}

/** Implementación real con ML Kit Text Recognition v2 (modelo latino empaquetado, sin red). */
internal class MlKitBitmapTextRecognizer internal constructor(
    private val processBitmap: (Bitmap) -> Task<Text>,
    private val onClose: () -> Unit
) : BitmapTextRecognizer {
    override fun recognize(bitmap: Bitmap, onComplete: (Result<String>) -> Unit) {
        processBitmap(bitmap).addOnCompleteListener(DirectExecutor) { task ->
            onComplete(mapMlKitTask(task))
        }
    }

    override fun close() {
        onClose()
    }

    companion object {
        fun create(): MlKitBitmapTextRecognizer {
            val client: TextRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            return MlKitBitmapTextRecognizer(
                processBitmap = { bitmap -> client.process(InputImage.fromBitmap(bitmap, 0)) },
                onClose = client::close
            )
        }
    }
}

/** Traduce un [Task] de ML Kit a [Result] sin saltar al hilo principal. */
internal fun mapMlKitTask(task: Task<Text>): Result<String> = when {
    task.isSuccessful -> Result.success(task.result.text)
    task.isCanceled -> Result.failure(CancellationException("ML Kit task cancelled"))
    else -> Result.failure(task.exception ?: IllegalStateException("ML Kit OCR failed"))
}

/**
 * Implementación de [OcrEngine] con ML Kit empaquetado (alfabeto latino, sin conexión).
 *
 * - Decodifica la imagen y despacha el trabajo en [ioDispatcher] (ML Kit corre la inferencia en su
 *   propio pool nativo, sin saltar a otro dispatcher innecesario).
 * - Un [Mutex] serializa todos los reconocimientos y permanece tomado hasta que el callback nativo
 *   termina, incluso tras una cancelación: evita dos reconocimientos solapados (pico de memoria) y
 *   garantiza que [release] no cierre el reconocedor mientras sigue leyendo un bitmap.
 * - Recicla el [Bitmap] exactamente una vez cuando el motor terminó de usarlo.
 * - Crea el cliente de ML Kit recién al primer uso; [release] lo cierra al terminar cada lote para
 *   no dejar el pipeline nativo residente en memoria mientras vive el servicio de accesibilidad.
 */
class MlKitOcrEngine internal constructor(
    private val ioDispatcher: CoroutineDispatcher,
    private val maxDimensionPx: Int,
    private val maxPixels: Int,
    private val recognizerFactory: () -> BitmapTextRecognizer
) : OcrEngine,
    Closeable {
    constructor(
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        maxDimensionPx: Int = OcrBitmapDecoder.DEFAULT_MAX_DIMENSION_PX,
        maxPixels: Int = OcrBitmapDecoder.DEFAULT_MAX_PIXELS
    ) : this(
        ioDispatcher = ioDispatcher,
        maxDimensionPx = maxDimensionPx,
        maxPixels = maxPixels,
        recognizerFactory = MlKitBitmapTextRecognizer::create
    )

    private val recognitionMutex = Mutex()
    private val recognizerLock = Any()
    private var recognizer: BitmapTextRecognizer? = null
    private var closed = false

    override suspend fun recognize(imageFile: File): OcrResult {
        recognitionMutex.lock()
        val unlocked = AtomicBoolean(false)
        val unlockOnce = {
            if (unlocked.compareAndSet(false, true)) recognitionMutex.unlock()
        }

        var bitmap: Bitmap? = null
        var handedOff = false
        return try {
            when (val decoded = decodeOnIo(imageFile)) {
                is BitmapDecodeResult.Failed -> OcrResult.Failure(decoded.error)

                is BitmapDecodeResult.Decoded -> {
                    bitmap = decoded.bitmap
                    recognizeLocked(decoded.bitmap, onHandedOff = { handedOff = true }, onDone = unlockOnce)
                }
            }
        } finally {
            if (!handedOff) {
                recycleIfAlive(bitmap)
                unlockOnce()
            }
        }
    }

    private suspend fun decodeOnIo(imageFile: File): BitmapDecodeResult = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        OcrBitmapDecoder.decode(imageFile, maxDimensionPx, maxPixels)
    }

    private fun recycleIfAlive(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) bitmap.recycle()
    }

    override suspend fun release() {
        withContext(NonCancellable) {
            recognitionMutex.withLock {
                closeActiveRecognizer(markClosed = false)
            }
        }
    }

    override fun close() {
        closeActiveRecognizer(markClosed = true)
    }

    // ML Kit y las capas de Android pueden fallar con distintas excepciones en tiempo de ejecución;
    // se traducen a un error tipado sin romper el worker, reciclando el bitmap y liberando el mutex.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun recognizeLocked(bitmap: Bitmap, onHandedOff: () -> Unit, onDone: () -> Unit): OcrResult {
        val recycled = AtomicBoolean(false)
        fun finishNative() {
            if (recycled.compareAndSet(false, true) && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            onDone()
        }

        currentCoroutineContext().ensureActive()
        return suspendCancellableCoroutine { continuation ->
            val resumed = AtomicBoolean(false)
            fun resumeOnce(result: OcrResult) {
                if (resumed.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(result)
                }
            }
            try {
                val activeRecognizer = getRecognizer()
                onHandedOff()
                activeRecognizer.recognize(bitmap) { result ->
                    finishNative()
                    resumeOnce(mapResult(result))
                }
            } catch (cancelled: CancellationException) {
                finishNative()
                throw cancelled
            } catch (_: OutOfMemoryError) {
                finishNative()
                resumeOnce(OcrResult.Failure(OcrError.OutOfMemory))
            } catch (error: Exception) {
                finishNative()
                resumeOnce(OcrResult.Failure(mapThrowable(error)))
            }
        }
    }

    private fun getRecognizer(): BitmapTextRecognizer = synchronized(recognizerLock) {
        check(!closed) { "MlKitOcrEngine is closed" }
        recognizer ?: recognizerFactory().also { recognizer = it }
    }

    private fun closeActiveRecognizer(markClosed: Boolean) {
        val toClose =
            synchronized(recognizerLock) {
                if (markClosed) closed = true
                recognizer.also { recognizer = null }
            }
        toClose?.close()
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
