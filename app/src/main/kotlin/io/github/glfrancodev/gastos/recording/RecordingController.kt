package io.github.glfrancodev.gastos.recording

import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Qué grabar: la captura a la que pertenece el audio y el tope de duración. */
data class RecordingRequest(
    val captureId: String,
    val maxDurationMs: Long = RecordingController.DEFAULT_MAX_DURATION_MS
)

/** Estado de una grabación. */
sealed interface RecordingState {
    /** Todavía no arrancó (o está arrancando). */
    data object Idle : RecordingState

    data class Recording(val startedAtMs: Long) : RecordingState

    data class Finished(val outcome: RecordingOutcome) : RecordingState
}

/**
 * Máquina de estados de una grabación, sin dependencias de Android: el grabador, el archivo, el
 * reloj y el temporizador se inyectan.
 *
 * Ciclo: [start] → `Recording` → un [RecordingEvent] ([onEvent]) → `Finished` con **un único**
 * [RecordingOutcome], que se entrega a [onOutcome] una sola vez. Los eventos posteriores se ignoran.
 * Qué evento guarda y cuál descarta lo define [RecordingPolicy].
 *
 * @param request captura a la que pertenece el audio y tope de duración.
 * @param clock reloj monotónico en milisegundos (`SystemClock::elapsedRealtime` en la app).
 * @param scope alcance para el tope de duración y el borrado del audio descartado. No tiene que
 *   cancelarse antes de que la grabación termine.
 */
class RecordingController(
    private val request: RecordingRequest,
    private val recorder: AudioRecorder,
    private val fileStore: FileStore,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val onOutcome: (RecordingOutcome) -> Unit
) {
    private val captureId = request.captureId
    val maxDurationMs: Long = request.maxDurationMs

    private val mutableState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val state: StateFlow<RecordingState> = mutableState

    private val audioFileName = RecordingFiles.audioFileName(request.captureId)
    private var starting = false
    private var earlyEvent: RecordingEvent? = null
    private var limitJob: Job? = null

    /** Milisegundos grabados hasta ahora (0 si no está grabando), con tope en [maxDurationMs]. */
    fun elapsedMs(): Long = when (val current = mutableState.value) {
        is RecordingState.Recording -> (clock() - current.startedAtMs).coerceIn(0L, maxDurationMs)
        else -> 0L
    }

    /**
     * Arranca la grabación en el archivo de `FileStore`. Sin permiso de micrófono termina enseguida
     * con `Failed(MIC_PERMISSION_DENIED)` (la Activity no pide el permiso). Si llegó un evento
     * mientras arrancaba, se aplica apenas empieza a grabar.
     */
    suspend fun start(micPermissionGranted: Boolean) {
        if (starting || mutableState.value != RecordingState.Idle) return
        starting = true
        if (!micPermissionGranted) {
            finishWith(RecordingOutcome.Failed(captureId, FailureReason.MIC_PERMISSION_DENIED))
            return
        }
        val started = tryStartRecorder()
        if (!started) {
            finishWith(RecordingOutcome.Failed(captureId, FailureReason.RECORDER_ERROR))
            return
        }
        mutableState.value = RecordingState.Recording(clock())
        limitJob = scope.launch {
            delay(maxDurationMs)
            onEvent(RecordingEvent.TIME_LIMIT)
        }
        earlyEvent?.let { onEvent(it) }
    }

    /** Aplica un evento. Antes de grabar se difiere; después de terminar se ignora. */
    fun onEvent(event: RecordingEvent) {
        when (mutableState.value) {
            is RecordingState.Finished -> Unit
            RecordingState.Idle -> if (starting) earlyEvent = event else cancelBeforeStart(event)
            is RecordingState.Recording -> stopRecording(event)
        }
    }

    private suspend fun tryStartRecorder(): Boolean = try {
        val file = fileStore.prepareOutput(FileKind.AUDIO, audioFileName)
        recorder.start(file) { onEvent(RecordingEvent.RECORDER_ERROR) }
        true
    } catch (_: IOException) {
        // RecorderStartException también es IOException; en ambos casos no hay audio.
        false
    }

    private fun cancelBeforeStart(event: RecordingEvent) {
        // `onEvent` antes de `start`: no hay nada grabado; solo "Cancelar" termina en descarte.
        val outcome = if (event == RecordingEvent.CANCEL) {
            RecordingOutcome.Cancelled(captureId)
        } else {
            RecordingOutcome.Failed(captureId, FailureReason.RECORDER_ERROR)
        }
        finishWith(outcome)
    }

    private fun stopRecording(event: RecordingEvent) {
        val recording = mutableState.value as? RecordingState.Recording ?: return
        limitJob?.cancel()
        val reason = RecordingPolicy.reasonFor(event)
        if (reason == null) {
            recorder.cancel()
            deleteAudio()
            finishWith(RecordingOutcome.Cancelled(captureId))
            return
        }
        val durationMs = (clock() - recording.startedAtMs).coerceIn(0L, maxDurationMs)
        val valid = recorder.stop()
        if (valid) {
            finishWith(RecordingOutcome.Saved(captureId, audioFileName, durationMs, reason))
        } else {
            deleteAudio()
            finishWith(RecordingOutcome.Failed(captureId, FailureReason.RECORDER_ERROR))
        }
    }

    private fun deleteAudio() {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    fileStore.delete(FileKind.AUDIO, audioFileName)
                } catch (_: IOException) {
                    // Si no se puede borrar queda un archivo suelto; no hay nada más que hacer acá.
                }
            }
        }
    }

    private fun finishWith(outcome: RecordingOutcome) {
        if (mutableState.value is RecordingState.Finished) return
        mutableState.value = RecordingState.Finished(outcome)
        onOutcome(outcome)
    }

    companion object {
        /** Tope de una grabación (plan, sección 3). */
        const val DEFAULT_MAX_DURATION_MS = 30_000L
    }
}
