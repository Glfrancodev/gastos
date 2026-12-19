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
    private val newId: () -> String = { UUID.randomUUID().toString() }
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
        return database.withTransaction {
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

                else -> existing
            }
        }
    }

    /** `PENDING → PROCESSING`. */
    suspend fun startProcessing(id: String): Capture = transition(id) { it.startProcessing(clock.millis()) }

    /** `PROCESSING → DONE`. */
    suspend fun complete(id: String): Capture = transition(id) { it.complete() }

    /** `PROCESSING → FAILED`. [errorCode] no debe llevar datos personales. */
    suspend fun fail(id: String, errorCode: String): Capture = transition(id) { it.fail(errorCode) }

    /** Reproceso manual: `DONE`/`FAILED → PENDING`. */
    suspend fun requeue(id: String): Capture = transition(id) { it.requeue() }

    /** Para el worker: `PROCESSING → PENDING` (reintento), guardando [errorCode] si viene. */
    suspend fun releaseForRetry(id: String, errorCode: String? = null): Capture =
        transition(id) { it.releaseToPending(errorCode) }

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
        return database.withTransaction {
            val current = dao.get(id)
            when {
                current == null -> audioOnly.also { dao.insert(it) }
                current.status != CaptureStatus.PENDING || current.audioFile != null -> null
                else -> current.copy(audioFile = audioFile, audioDurationMs = durationMs).also { dao.update(it) }
            }
        }
    }

    /** Guarda el resultado del OCR; solo mientras la captura se procesa. */
    suspend fun saveOcrText(id: String, text: String): Capture = updateWhileProcessing(id) { it.copy(ocrText = text) }

    /** Guarda la transcripción; solo mientras la captura se procesa. */
    suspend fun saveTranscript(id: String, text: String): Capture =
        updateWhileProcessing(id) { it.copy(transcriptText = text) }

    /**
     * Recuperación: toda captura en `PROCESSING` desde hace más de [olderThanMs] vuelve a `PENDING`.
     * @return cuántas recuperó.
     */
    suspend fun recoverStuckProcessing(olderThanMs: Long = STUCK_AFTER_MS): Int = database.withTransaction {
        val stuck = dao.getStuckProcessing(clock.millis() - olderThanMs)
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
            capture.screenshotFile?.let { deleteQuietly(FileKind.SCREENSHOT, it) }
            capture.audioFile?.let { deleteQuietly(FileKind.AUDIO, it) }
        }
        return true
    }

    /** Un archivo que no se puede borrar no impide borrar el otro ni la captura. */
    private suspend fun deleteQuietly(kind: FileKind, name: String) {
        try {
            fileStore.delete(kind, name)
        } catch (_: IOException) {
            // Orphan file: the row is already gone.
        } catch (_: SecurityException) {
            // Same as above.
        } catch (_: IllegalArgumentException) {
            // Invalid stored name: nothing to delete.
        }
    }

    private suspend fun transition(id: String, change: (Capture) -> Capture): Capture = database.withTransaction {
        val updated = change(requireCapture(id))
        dao.update(updated)
        updated
    }

    private suspend fun updateWhileProcessing(id: String, change: (Capture) -> Capture): Capture =
        database.withTransaction {
            val current = requireCapture(id)
            check(current.status == CaptureStatus.PROCESSING) { "Capture is not being processed" }
            val updated = change(current)
            dao.update(updated)
            updated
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

    /** Fila creada por un audio que llegó antes que el guardado del gesto. */
    private fun Capture.isAudioOnlyPending(): Boolean = status == CaptureStatus.PENDING &&
        sourcePackage == null && bankAppId == null && screenshotFile == null && screenText == null

    private suspend fun requireCapture(id: String): Capture =
        dao.get(id) ?: throw NoSuchElementException("Capture not found")

    companion object {
        /** Una captura en `PROCESSING` más de 10 minutos se da por colgada (plan, sección 3). */
        const val STUCK_AFTER_MS = 10 * 60 * 1000L
    }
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
