package io.github.glfrancodev.gastos.processing

import android.database.sqlite.SQLiteConstraintException
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.processing.extraction.MalformedExtractionException
import io.github.glfrancodev.gastos.processing.ocr.OcrEngine
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.settings.AiSettings
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Lo que el procesamiento lee de los ajustes antes de cada corrida. */
interface ProcessingSettings {
    /** `true` si hay una API key cargada (y se puede descifrar). */
    suspend fun hasApiKey(): Boolean

    /** `true` si la usuaria ya eligió sus categorías (la IA clasifica solo entre esas, D6). */
    suspend fun categoriesChosen(): Boolean

    suspend fun aiSettings(): AiSettings
}

/** Resultado de una corrida de [CaptureProcessor.processPending]. */
sealed interface BatchResult {
    /**
     * No se procesó nada (o se cortó) por algo que se arregla desde la app: falta la key, faltan las
     * categorías, la key es rechazada, la cuenta no tiene cuota u OpenAI rechazó el pedido (por ejemplo,
     * un modelo mal escrito). Las capturas siguen en `PENDING`, sin gastar intentos salvo el pedido
     * rechazado (que cuenta uno); las procesa el próximo disparador (guardar la key o los modelos, abrir
     * la app, el diario).
     */
    data class Blocked(val code: String) : BatchResult

    /**
     * Corrida terminada. [retry]: alguna captura quedó para reintentar (con backoff). [settling]: hay
     * capturas recién hechas que esperan [CaptureProcessor.SETTLE_MS] por si llega su audio tarde.
     */
    data class Ran(val completed: Int, val failed: Int, val retry: Boolean, val settling: Boolean) : BatchResult
}

/**
 * Procesa las capturas en `PENDING` de a una, en orden de llegada (plan, sección 3, "Procesamiento").
 * Lo corre [ProcessingWorker]; no depende de WorkManager, así se prueba con fakes.
 *
 * Política de errores (los intentos los cuenta `PENDING → PROCESSING`; con [MAX_ATTEMPTS] la captura
 * pasa a `FAILED` y queda para reintentar a mano desde Capturas):
 * - **De la cuenta** (falta la key, key con formato inválido o rechazada, sin cuota): la captura vuelve
 *   a `PENDING` **devolviendo** el intento y se corta la corrida ([BatchResult.Blocked]).
 * - **Límite de velocidad, red, timeout o caída del servidor**: igual, devolviendo el intento, y se
 *   reintenta con backoff (un corte largo no manda capturas sanas a `FAILED`).
 * - **Pedido rechazado** (HTTP 4xx, casi siempre un modelo mal escrito o un esfuerzo no aceptado): cuenta
 *   el intento y frena la corrida sin reintento automático hasta el próximo disparador.
 * - **Propios de la captura y pasajeros** (JSON inválido, respuesta fallida, salida sin `items`, OCR
 *   sin memoria): cuenta el intento y se sigue con la siguiente.
 * - **Propios de la captura y definitivos** (negativa del modelo, respuesta incompleta o inesperada,
 *   imagen o audio ilegibles sin otra fuente): `FAILED` y se sigue.
 * - Si el trabajo se cancela (WorkManager lo frena), la captura en curso vuelve a `PENDING` devolviendo
 *   el intento. Si el proceso muere, la recupera la próxima corrida.
 */
class CaptureProcessor(
    private val captureRepository: CaptureRepository,
    private val categoryRepository: CategoryRepository,
    private val stages: CaptureStages,
    private val ocrEngine: OcrEngine,
    private val settings: ProcessingSettings,
    private val clock: Clock = Clock.systemUTC()
) {
    /** Una sola corrida a la vez en el proceso, aunque WorkManager lance dos. */
    private val mutex = Mutex()

    suspend fun processPending(): BatchResult = mutex.withLock {
        // Bajo el mutex no hay otra corrida en el proceso (y la app tiene un solo proceso): toda captura en
        // PROCESSING quedó de un proceso muerto (HiOS, reinicio) y se recupera ya, sin esperar 10 minutos.
        captureRepository.recoverStuckProcessing(olderThanMs = 0)
        blockedReason()?.let { return@withLock BatchResult.Blocked(it) }
        val config = ProcessingConfig(settings.aiSettings(), categoryRepository.getEnabled())
        val now = clock.millis()
        val (ready, settling) =
            captureRepository.getByStatus(CaptureStatus.PENDING).partition { now - it.createdAt >= SETTLE_MS }
        try {
            when (val result = runBatch(ready, config)) {
                is BatchResult.Ran -> result.copy(settling = settling.isNotEmpty())
                is BatchResult.Blocked -> result
            }
        } finally {
            withContext(NonCancellable) { ocrEngine.release() }
        }
    }

    private suspend fun blockedReason(): String? = when {
        !settings.hasApiKey() -> MISSING_API_KEY
        !settings.categoriesChosen() -> CATEGORIES_NOT_CHOSEN
        else -> null
    }

    private suspend fun runBatch(captures: List<Capture>, config: ProcessingConfig): BatchResult {
        val tally = Tally()
        for (pending in captures) {
            val capture = captureRepository.tryStartProcessing(pending.id) ?: continue
            when (val outcome = processOne(capture, config)) {
                CaptureResult.Completed -> tally.completed++

                CaptureResult.Failed -> tally.failed++

                CaptureResult.Released -> tally.retry = true

                CaptureResult.Skipped -> Unit

                is CaptureResult.Stop -> return outcome.blockedCode?.let(BatchResult::Blocked)
                    ?: tally.toRan(retry = true)
            }
        }
        return tally.toRan(tally.retry)
    }

    private class Tally(var completed: Int = 0, var failed: Int = 0, var retry: Boolean = false) {
        fun toRan(retry: Boolean) = BatchResult.Ran(completed, failed, retry, settling = false)
    }

    private sealed interface CaptureResult {
        data object Completed : CaptureResult

        data object Failed : CaptureResult

        data object Released : CaptureResult

        data object Skipped : CaptureResult

        /**
         * Cortar la corrida: con [blockedCode] es un bloqueo (la cuenta o un pedido rechazado) que espera el
         * próximo disparador; sin él, reintentar con backoff.
         */
        data class Stop(val blockedCode: String?) : CaptureResult
    }

    // SQLiteConstraintException/IllegalArgumentException: un gasto que la base rechaza (no debería pasar)
    // marca la captura como fallida en vez de dejarla girando. Otros errores de SQLite (disco lleno, base
    // bloqueada) cortan la corrida: la captura se recupera en la próxima.
    private suspend fun processOne(capture: Capture, config: ProcessingConfig): CaptureResult = try {
        when (val outcome = stages.run(capture, config)) {
            StageOutcome.Completed -> CaptureResult.Completed
            StageOutcome.Gone -> CaptureResult.Skipped
            is StageOutcome.Failed -> retryOrFail(capture, outcome.code, outcome.retryable)
        }
    } catch (e: CancellationException) {
        release(capture, errorCode = null, refundAttempt = true)
        throw e
    } catch (e: OpenAiException) {
        handleOpenAiError(capture, e)
    } catch (_: MalformedExtractionException) {
        retryOrFail(capture, MALFORMED_OUTPUT, retryable = true)
    } catch (_: SQLiteConstraintException) {
        retryOrFail(capture, INTERNAL_ERROR, retryable = false)
    } catch (_: IllegalArgumentException) {
        retryOrFail(capture, INTERNAL_ERROR, retryable = false)
    }

    private suspend fun handleOpenAiError(capture: Capture, error: OpenAiException): CaptureResult = when (error) {
        is OpenAiException.MissingApiKey,
        is OpenAiException.InvalidApiKeyFormat,
        is OpenAiException.Unauthorized,
        is OpenAiException.QuotaExceeded -> {
            release(capture, error.code, refundAttempt = true)
            CaptureResult.Stop(blockedCode = error.code)
        }

        // Límite de velocidad, red, timeout o caída del servidor: no es culpa de la captura. Se devuelve
        // el intento (un corte largo no manda capturas sanas a FAILED) y se reintenta con backoff.
        is OpenAiException.RateLimited,
        is OpenAiException.Network,
        is OpenAiException.Timeout,
        is OpenAiException.Server -> {
            release(capture, error.code, refundAttempt = true)
            CaptureResult.Stop(blockedCode = null)
        }

        // Pedido rechazado (HTTP 4xx): casi siempre es la configuración (modelo mal escrito, esfuerzo que
        // el modelo no acepta). Cuenta el intento y frena la corrida hasta el próximo disparador (cambiar
        // los ajustes es uno), sin reintentos automáticos que quemen las demás. Si fuera de esta captura,
        // al quinto intento pasa a FAILED y la cola sigue.
        is OpenAiException.BadRequest ->
            when (retryOrFail(capture, error.code, retryable = true)) {
                CaptureResult.Failed -> CaptureResult.Failed
                else -> CaptureResult.Stop(blockedCode = error.code)
            }

        else -> retryOrFail(capture, error.code, error.retryable)
    }

    /** Vuelve a `PENDING` para otro intento, o `FAILED` si no conviene o ya no quedan intentos. */
    private suspend fun retryOrFail(capture: Capture, code: String, retryable: Boolean): CaptureResult =
        if (retryable && capture.attempts < MAX_ATTEMPTS) {
            release(capture, code, refundAttempt = false)
            CaptureResult.Released
        } else {
            withContext(NonCancellable) { captureRepository.fail(capture.id, code) }
            CaptureResult.Failed
        }

    /** Siempre termina, aunque el trabajo se esté cancelando: nunca deja la captura en `PROCESSING`. */
    private suspend fun release(capture: Capture, errorCode: String?, refundAttempt: Boolean) {
        withContext(NonCancellable) { captureRepository.releaseForRetry(capture.id, errorCode, refundAttempt) }
    }

    companion object {
        /** Intentos por captura antes de pasar a `FAILED`. */
        const val MAX_ATTEMPTS = 5

        /**
         * Una captura recién hecha espera 2 minutos: el audio puede llegar tarde (hasta 60 s después del
         * toque, ver `CaptureFlow.OUTCOME_TIMEOUT_MS`) y solo se le agrega mientras sigue en `PENDING`.
         */
        const val SETTLE_MS = 2 * 60 * 1000L

        const val MISSING_API_KEY = "missing_api_key"
        const val CATEGORIES_NOT_CHOSEN = "categories_not_chosen"
        const val MALFORMED_OUTPUT = "malformed_output"
        const val INTERNAL_ERROR = "internal_error"
    }
}
