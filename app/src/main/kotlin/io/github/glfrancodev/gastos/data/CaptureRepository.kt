package io.github.glfrancodev.gastos.data

import androidx.room.withTransaction
import java.io.IOException
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Punto de entrada a las capturas guardadas. Los cambios de estado son transacciones de Room
 * (plan, sección 3, "Concurrencia"): leen, aplican la máquina de [CaptureStatus] y escriben.
 */
class CaptureRepository(
    private val database: GastosDatabase,
    private val fileStore: FileStore,
    private val clock: Clock = Clock.systemUTC(),
    private val newId: () -> String = { UUID.randomUUID().toString() },
    /** Se llama después de guardar una captura nueva o completarla; encola el procesamiento (F4). */
    private val onCaptureSaved: () -> Unit = {}
) {
    private val dao = database.captureDao()

    /** Nombre de archivo de la imagen de una captura. */
    fun screenshotFileName(captureId: String): String = "$captureId.png"

    /** Nombre de archivo del audio de una captura. */
    fun audioFileName(captureId: String): String = "$captureId.m4a"

    /** Id para una captura nueva; sirve para nombrar los archivos antes de [create]. */
    fun newCaptureId(): String = newId()

    fun observeAll(): Flow<List<Capture>> = dao.observeAll()

    suspend fun get(id: String): Capture? = dao.get(id)

    suspend fun getByStatus(status: CaptureStatus): List<Capture> = dao.getByStatus(status)

    /**
     * Guarda una captura nueva en `PENDING`. `createdAt` es el del borrador (el momento del toque) o,
     * si no viene, el del reloj; el id, el del borrador o uno de [newCaptureId].
     */
    suspend fun create(draft: CaptureDraft): Capture {
        val capture = newCapture(draft)
        dao.insert(capture)
        onCaptureSaved()
        return capture
    }

    /**
     * Guarda la captura de un gesto (flujo de captura). Atómico frente a [attachAudioOrCreate]: si el
     * audio del mismo gesto llegó tarde y ya creó la fila (en `PENDING`, solo con audio), se le suman
     * los datos del gesto conservando ese audio. Si la fila ya tiene datos del gesto o se está
     * procesando, no se toca.
     * @return la captura que quedó guardada.
     */
    suspend fun createOrMerge(draft: CaptureDraft): Capture {
        val capture = newCapture(draft)
        var saved = true
        val result = database.withTransaction {
            val existing = dao.get(capture.id)
            when {
                existing == null -> capture.also { dao.insert(it) }

                existing.isAudioOnlyPending() ->
                    capture
                        .copy(
                            audioFile = existing.audioFile ?: capture.audioFile,
                            audioDurationMs = if (existing.audioFile !=
                                null
                            ) {
                                existing.audioDurationMs
                            } else {
                                capture.audioDurationMs
                            }
                        ).also { dao.update(it) }

                else -> existing.also { saved = false }
            }
        }
        if (saved) onCaptureSaved()
        return result
    }

    /** `PENDING → PROCESSING`. */
    suspend fun startProcessing(id: String): Capture = transition(id) { it.startProcessing(clock.millis()) }

    /** `PROCESSING → DONE`. */
    suspend fun complete(id: String): Capture = transition(id) { it.complete() }

    /**
     * `PROCESSING → FAILED`. [errorCode] no debe llevar datos personales.
     * @return la captura, o `null` si ya no existe o ya no está en `PROCESSING` (no lanza por eso).
     */
    suspend fun fail(id: String, errorCode: String): Capture? = transitionIfProcessing(id) { it.fail(errorCode) }

    /** Reproceso manual: `DONE`/`FAILED → PENDING`. */
    suspend fun requeue(id: String): Capture = transition(id) { it.requeue() }

    /**
     * Para el worker: `PROCESSING → PENDING` (reintento), guardando [errorCode] si viene. Ver
     * [Capture.releaseToPending] para [refundAttempt].
     * @return la captura, o `null` si ya no existe o ya no está en `PROCESSING` (no lanza por eso).
     */
    suspend fun releaseForRetry(id: String, errorCode: String? = null, refundAttempt: Boolean = false): Capture? =
        transitionIfProcessing(id) { it.releaseToPending(errorCode, refundAttempt) }

    /**
     * Para el worker: `PENDING → PROCESSING` (cuenta un intento), o `null` si la captura ya no existe
     * o ya no está en `PENDING` (otra corrida la tomó o la usuaria la borró). Nunca lanza por eso.
     */
    suspend fun tryStartProcessing(id: String): Capture? = database.withTransaction {
        dao.get(id)?.takeIf { it.status == CaptureStatus.PENDING }?.startProcessing(clock.millis())?.also {
            dao.update(it)
        }
    }

    /**
     * Guarda un audio que llegó tarde (el resultado de la grabación llegó después de que el flujo dejó
     * de esperarlo). Atómico frente a [createOrMerge]:
     * - si la captura existe, sigue en `PENDING` y no tiene audio, se lo agrega;
     * - si no existe, crea una captura solo con el audio (efectivo); si después llega el guardado del
     *   gesto, [createOrMerge] le suma la imagen y el texto.
     * @return la captura con el audio, o `null` si existía pero ya no se podía tocar (ya tenía audio o
     *   se está procesando).
     */
    suspend fun attachAudioOrCreate(id: String, audioFile: String, durationMs: Long): Capture? {
        val audioOnly = newCapture(CaptureDraft(id = id, audioFile = audioFile, audioDurationMs = durationMs))
        val saved = database.withTransaction {
            val current = dao.get(id)
            when {
                current == null -> audioOnly.also { dao.insert(it) }
                current.status != CaptureStatus.PENDING || current.audioFile != null -> null
                else -> current.copy(audioFile = audioFile, audioDurationMs = durationMs).also { dao.update(it) }
            }
        }
        if (saved != null) onCaptureSaved()
        return saved
    }

    /**
     * Guarda `ocrText` de forma atómica si la captura existe y sigue en `PROCESSING`, distinguiendo
     * borrado concurrente de cambio de estado (devolviendo la fila real releída). Cualquier error
     * real de la base (por ejemplo, base cerrada) se propaga.
     */
    suspend fun saveOcrTextWhileProcessing(id: String, text: String): SaveOcrWhileProcessingResult =
        database.withTransaction {
            val current = dao.get(id)
            when {
                current == null -> SaveOcrWhileProcessingResult.Deleted

                current.status != CaptureStatus.PROCESSING -> SaveOcrWhileProcessingResult.NotProcessing(current)

                else -> {
                    val updated = current.copy(ocrText = text)
                    dao.update(updated)
                    SaveOcrWhileProcessingResult.Saved(updated)
                }
            }
        }

    /**
     * Guarda [text] como `ocrText` en cualquier estado, solo si la columna todavía es `null`
     * (actualización atómica en SQL; no falla si la fila se borró). Usado por el export para no
     * repetir el OCR en exportaciones siguientes ni en el worker.
     * @return `true` si se escribió `ocrText`; `false` si ya existía o la captura no existe.
     */
    suspend fun saveOcrTextIfAbsent(id: String, text: String): Boolean = dao.setOcrTextIfAbsent(id, text) > 0

    /** Guarda la transcripción si la captura sigue en `PROCESSING`; si no (o si se borró), `null`. */
    suspend fun saveTranscript(id: String, text: String): Capture? =
        transitionIfProcessing(id) { it.copy(transcriptText = text) }

    /**
     * Recuperación: toda captura en `PROCESSING` desde hace más de [olderThanMs] vuelve a `PENDING`.
     * Con `0` (o menos) vuelven todas, sin mirar el reloj: si la hora del celular retrocedió (reinicio,
     * cambio de hora), una captura colgada podría tener `processingStartedAt` en el "futuro".
     * @return cuántas recuperó.
     */
    suspend fun recoverStuckProcessing(olderThanMs: Long = STUCK_AFTER_MS): Int = database.withTransaction {
        val stuck =
            if (olderThanMs <= 0) {
                dao.getByStatus(CaptureStatus.PROCESSING)
            } else {
                dao.getStuckProcessing(clock.millis() - olderThanMs)
            }
        stuck.forEach { dao.update(it.releaseToPending()) }
        stuck.size
    }

    /**
     * Borra la captura y, en cascada, sus archivos. Primero la fila y después los archivos: si falla
     * el borrado de un archivo queda un archivo huérfano, pero nunca una fila apuntando a la nada.
     * @return `true` si la captura existía.
     */
    suspend fun delete(id: String): Boolean {
        val capture = database.withTransaction { dao.get(id)?.also { dao.delete(id) } } ?: return false
        withContext(NonCancellable) {
            capture.screenshotFile?.let { fileStore.deleteQuietly(FileKind.SCREENSHOT, it) }
            capture.audioFile?.let { fileStore.deleteQuietly(FileKind.AUDIO, it) }
        }
        return true
    }

    private suspend fun transition(id: String, change: (Capture) -> Capture): Capture = database.withTransaction {
        val updated = change(requireCapture(id))
        dao.update(updated)
        updated
    }

    private suspend fun transitionIfProcessing(id: String, change: (Capture) -> Capture): Capture? =
        database.withTransaction {
            dao.get(id)?.takeIf { it.status == CaptureStatus.PROCESSING }?.let(change)?.also { dao.update(it) }
        }

    /** Valida el borrador y arma la fila en `PENDING`. */
    private fun newCapture(draft: CaptureDraft): Capture {
        draft.id?.let { require(it.isNotBlank()) { "Capture id is blank" } }
        require(draft.audioDurationMs >= 0) { "Negative audio duration" }
        draft.createdAtMs?.let { require(it >= 0) { "Negative creation time" } }
        draft.screenshotFile?.let(FileNames::require)
        draft.audioFile?.let(FileNames::require)
        return Capture(
            id = draft.id ?: newId(),
            createdAt = draft.createdAtMs ?: clock.millis(),
            sourcePackage = draft.sourcePackage,
            bankAppId = draft.bankAppId,
            screenshotFile = draft.screenshotFile,
            screenText = draft.screenText,
            audioFile = draft.audioFile,
            audioDurationMs = draft.audioDurationMs
        )
    }

    private suspend fun requireCapture(id: String): Capture =
        dao.get(id) ?: throw NoSuchElementException("Capture not found")

    companion object {
        /** Una captura en `PROCESSING` más de 10 minutos se da por colgada (plan, sección 3). */
        const val STUCK_AFTER_MS = 10 * 60 * 1000L
    }
}

/** Un archivo que no se puede borrar no impide borrar el otro ni la captura. */
private suspend fun FileStore.deleteQuietly(kind: FileKind, name: String) {
    try {
        delete(kind, name)
    } catch (_: IOException) {
        // Orphan file: the row is already gone.
    } catch (_: SecurityException) {
        // Same as above.
    } catch (_: IllegalArgumentException) {
        // Invalid stored name: nothing to delete.
    }
}

/** Fila creada por un audio que llegó antes que el guardado del gesto. */
private fun Capture.isAudioOnlyPending(): Boolean = status == CaptureStatus.PENDING &&
    sourcePackage == null && bankAppId == null && screenshotFile == null && screenText == null

/** Resultado atómico de [CaptureRepository.saveOcrTextWhileProcessing]. */
sealed interface SaveOcrWhileProcessingResult {
    /** La captura seguía en `PROCESSING` y `ocrText` quedó guardado. */
    data class Saved(val capture: Capture) : SaveOcrWhileProcessingResult

    /** La captura cambió de estado antes de guardar; [current] es la fila real releída. */
    data class NotProcessing(val current: Capture) : SaveOcrWhileProcessingResult

    /** La captura fue borrada antes de guardar `ocrText`. */
    data object Deleted : SaveOcrWhileProcessingResult
}

/** Datos de una captura nueva. El estado, los intentos y los campos del procesamiento no se pasan. */
data class CaptureDraft(
    val id: String? = null,
    /** Momento del toque (milisegundos desde epoch); si es `null`, el de [CaptureRepository.create]. */
    val createdAtMs: Long? = null,
    val sourcePackage: String? = null,
    val bankAppId: String? = null,
    val screenshotFile: String? = null,
    val screenText: String? = null,
    val audioFile: String? = null,
    val audioDurationMs: Long = 0
)
