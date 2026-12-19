package io.github.glfrancodev.gastos.recording

import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

/**
 * Lo que el controlador toma prestado del entorno.
 *
 * @param scope alcance del tope de duración y del corte del grabador. El corte corre aparte, sin
 *   cancelación, así que cancelar [scope] no deja un grabador abierto ni un resultado sin entregar.
 * @param clock reloj monotónico en milisegundos (`SystemClock::elapsedRealtime` en la app).
 * @param recorderDispatcher hilo donde se toca el grabador: uno solo y nunca el principal, para que
 *   `prepare`/`start`/`stop`/`release` se serialicen sin congelar la pantalla.
 */
class RecordingEnvironment(
    val scope: CoroutineScope,
    val clock: () -> Long,
    val recorderDispatcher: CoroutineDispatcher = defaultRecorderDispatcher()
) {
    companion object {
        @OptIn(ExperimentalCoroutinesApi::class)
        fun defaultRecorderDispatcher(): CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    }
}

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
 * [RecordingOutcome], entregado a [onOutcome] una sola vez y **desde un hilo de fondo** (quien lo usa
 * decide a qué hilo pasarlo). Los eventos posteriores se ignoran. Qué evento guarda y cuál descarta
 * lo define [RecordingPolicy].
 *
 * Garantía: toda llamada a [start] que arranca termina con un resultado, incluso si la corrutina se
 * cancela a mitad (por ejemplo, se destruye la Activity): sin audio, `Failed(INTERRUPTED)` o
 * `Cancelled` si había un "Cancelar" pendiente.
 */
class RecordingController(
    private val request: RecordingRequest,
    private val recorder: AudioRecorder,
    private val fileStore: FileStore,
    private val environment: RecordingEnvironment,
    private val onOutcome: (RecordingOutcome) -> Unit
) {
    private val mutableState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val state: StateFlow<RecordingState> = mutableState

    val maxDurationMs: Long = request.maxDurationMs
    private val captureId = request.captureId
    private val audioFileName = RecordingFiles.audioFileName(captureId)
    private val scope = environment.scope
    private val clock = environment.clock
    private val recorderDispatcher = environment.recorderDispatcher

    private val lock = Any()
    private var starting = false
    private var ending = false

    @Volatile
    private var earlyEvent: RecordingEvent? = null
    private var limitJob: Job? = null

    /** Milisegundos grabados hasta ahora (0 si no está grabando), con tope en [maxDurationMs]. */
    fun elapsedMs(): Long = when (val current = mutableState.value) {
        is RecordingState.Recording -> (clock() - current.startedAtMs).coerceIn(0L, maxDurationMs)
        else -> 0L
    }

    /**
     * Arranca la grabación en el archivo de `FileStore`. Sin permiso de micrófono termina enseguida
     * con `Failed(MIC_PERMISSION_DENIED)` (la Activity no pide el permiso). Un evento que llegue
     * mientras arranca se aplica antes de abrir el micrófono o apenas empieza a grabar.
     */
    suspend fun start(micPermissionGranted: Boolean) {
        val canStart =
            synchronized(lock) {
                (!starting && mutableState.value == RecordingState.Idle).also { if (it) starting = true }
            }
        when {
            !canStart -> Unit

            !micPermissionGranted ->
                finishWith(RecordingOutcome.Failed(captureId, FailureReason.MIC_PERMISSION_DENIED))

            else ->
                try {
                    begin()
                } catch (e: CancellationException) {
                    abortStart()
                    throw e
                }
        }
    }

    /** Aplica un evento. Mientras arranca se difiere; después de terminar se ignora. */
    fun onEvent(event: RecordingEvent) {
        val action =
            synchronized(lock) {
                when {
                    ending || mutableState.value is RecordingState.Finished -> Action.IGNORE
                    mutableState.value is RecordingState.Recording -> Action.STOP.also { ending = true }
                    starting -> Action.IGNORE.also { if (earlyEvent == null) earlyEvent = event }
                    else -> Action.FINISH_NOW.also { ending = true }
                }
            }
        when (action) {
            Action.STOP -> stopRecording(event)
            Action.FINISH_NOW -> finishWith(outcomeWithoutAudio(event))
            Action.IGNORE -> Unit
        }
    }

    private enum class Action { STOP, FINISH_NOW, IGNORE }

    private suspend fun begin() {
        val file =
            try {
                fileStore.prepareOutput(FileKind.AUDIO, audioFileName)
            } catch (_: IOException) {
                finishWith(RecordingOutcome.Failed(captureId, FailureReason.RECORDER_ERROR))
                return
            }
        val early = earlyEvent
        if (early != null) {
            // La pantalla se cerró mientras se preparaba la carpeta: sin abrir el micrófono.
            finishWith(outcomeWithoutAudio(early))
            return
        }
        try {
            withContext(recorderDispatcher) { recorder.start(file) { onEvent(RecordingEvent.RECORDER_ERROR) } }
        } catch (_: RecorderStartException) {
            discardFile()
            finishWith(RecordingOutcome.Failed(captureId, FailureReason.RECORDER_ERROR))
            return
        }
        mutableState.value = RecordingState.Recording(clock())
        limitJob =
            scope.launch {
                delay(maxDurationMs)
                onEvent(RecordingEvent.TIME_LIMIT)
            }
        earlyEvent?.let { onEvent(it) }
    }

    /** La corrutina de [start] se canceló a mitad: se suelta el grabador y se entrega un resultado. */
    private suspend fun abortStart() {
        withContext(NonCancellable) {
            withContext(recorderDispatcher) { recorder.cancel() }
            discardFile()
            finishWith(outcomeWithoutAudio(earlyEvent ?: RecordingEvent.LEFT_SCREEN))
        }
    }

    /** Resultado de un evento que llegó antes de grabar: solo "Cancelar" descarta, lo demás es una interrupción. */
    private fun outcomeWithoutAudio(event: RecordingEvent): RecordingOutcome = if (event == RecordingEvent.CANCEL) {
        RecordingOutcome.Cancelled(captureId)
    } else {
        RecordingOutcome.Failed(captureId, FailureReason.INTERRUPTED)
    }

    private fun stopRecording(event: RecordingEvent) {
        val recording = mutableState.value as? RecordingState.Recording ?: return
        limitJob?.cancel()
        val reason = RecordingPolicy.reasonFor(event)
        val durationMs = (clock() - recording.startedAtMs).coerceIn(0L, maxDurationMs)
        // Sin cancelación: el corte y la entrega del resultado se completan aunque se cancele el alcance.
        scope.launch(NonCancellable + recorderDispatcher) {
            if (reason == null) {
                recorder.cancel()
                discardFile()
                finishWith(RecordingOutcome.Cancelled(captureId))
            } else if (recorder.stop()) {
                finishWith(RecordingOutcome.Saved(captureId, audioFileName, durationMs, reason))
            } else {
                discardFile()
                finishWith(RecordingOutcome.Failed(captureId, FailureReason.RECORDER_ERROR))
            }
        }
    }

    private suspend fun discardFile() {
        try {
            fileStore.delete(FileKind.AUDIO, audioFileName)
        } catch (_: IOException) {
            // Si no se puede borrar queda un archivo suelto; no hay nada más que hacer acá.
        }
    }

    private fun finishWith(outcome: RecordingOutcome) {
        val first =
            synchronized(lock) {
                (mutableState.value !is RecordingState.Finished).also {
                    if (it) mutableState.value = RecordingState.Finished(outcome)
                }
            }
        if (first) onOutcome(outcome)
    }

    companion object {
        /** Tope de una grabación (plan, sección 3). */
        const val DEFAULT_MAX_DURATION_MS = 30_000L
    }
}
