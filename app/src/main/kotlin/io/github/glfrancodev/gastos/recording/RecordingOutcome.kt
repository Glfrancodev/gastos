package io.github.glfrancodev.gastos.recording

/** Por qué terminó una grabación que se guardó. */
enum class EndReason {
    /** La usuaria tocó "Listo". */
    DONE,

    /** Se llegó al tope de duración. */
    TIME_LIMIT,

    /** Botón o gesto Atrás. */
    BACK,

    /** La actividad dejó de verse: Home, bloqueo de pantalla, llamada u otra app encima. */
    LEFT_SCREEN,

    /** Otra app tomó el audio (por ejemplo, una llamada entrante). */
    AUDIO_FOCUS_LOST,

    /** El grabador avisó de un error pero ya había audio válido. */
    RECORDER_ERROR
}

/** Por qué no quedó ningún audio. */
enum class FailureReason {
    /** Falta el permiso `RECORD_AUDIO`: la Activity no lo pide (lo pide el asistente de F2 tarea 6). */
    MIC_PERMISSION_DENIED,

    /** El grabador no pudo arrancar o no dejó un archivo válido. */
    RECORDER_ERROR,

    /**
     * La pantalla se cerró (Home, bloqueo, llamada, destrucción de la Activity) **antes** de que
     * empezara a grabar: no hay audio. Con "Cancelar" antes de empezar el resultado es `Cancelled`.
     */
    INTERRUPTED,

    /** Llegó un pedido de grabación mientras otra seguía abierta: este `captureId` no se grabó. */
    RECORDER_BUSY
}

/**
 * Resultado de una grabación. Siempre llega **una sola vez** por `captureId`.
 *
 * Contrato con el flujo de captura (F2 tarea 4):
 * - [Saved]: el audio quedó en `FileStore` (`FileKind.AUDIO`, nombre [audioFileName]) y [durationMs]
 *   es su duración; hay que guardar la `Capture` con `audioFile` y `audioDurationMs`.
 * - [Cancelled]: la usuaria apretó "Cancelar". No queda audio y **no hay que guardar nada** (ni
 *   siquiera la imagen de una banca).
 * - [Failed]: no hay audio (ver [FailureReason]). En una banca hay que guardar igual la captura sin
 *   audio; en efectivo no hay nada que guardar (plan, sección 3). Si la pantalla alcanzó a abrirse,
 *   ya mostró el aviso. Un evento de salida (Home, bloqueo, llamada) antes de empezar a grabar da
 *   `Failed(INTERRUPTED)`, no `Cancelled`: solo "Cancelar" descarta.
 */
sealed interface RecordingOutcome {
    val captureId: String

    data class Saved(
        override val captureId: String,
        val audioFileName: String,
        val durationMs: Long,
        val reason: EndReason
    ) : RecordingOutcome

    data class Cancelled(override val captureId: String) : RecordingOutcome

    data class Failed(override val captureId: String, val reason: FailureReason) : RecordingOutcome
}

/** Eventos que pueden cortar una grabación. */
enum class RecordingEvent {
    DONE,
    CANCEL,
    BACK,
    LEFT_SCREEN,
    AUDIO_FOCUS_LOST,
    TIME_LIMIT,
    RECORDER_ERROR
}

/** Decide si un [RecordingEvent] guarda lo grabado (su [EndReason]) o lo descarta (`null`). */
object RecordingPolicy {
    /** Solo "Cancelar" descarta: todo lo demás guarda lo que haya (plan, sección 3). */
    fun reasonFor(event: RecordingEvent): EndReason? = when (event) {
        RecordingEvent.CANCEL -> null
        RecordingEvent.DONE -> EndReason.DONE
        RecordingEvent.BACK -> EndReason.BACK
        RecordingEvent.LEFT_SCREEN -> EndReason.LEFT_SCREEN
        RecordingEvent.AUDIO_FOCUS_LOST -> EndReason.AUDIO_FOCUS_LOST
        RecordingEvent.TIME_LIMIT -> EndReason.TIME_LIMIT
        RecordingEvent.RECORDER_ERROR -> EndReason.RECORDER_ERROR
    }
}

/** Nombre del archivo de audio de una captura (`filesDir/audio/<id>.m4a`). */
object RecordingFiles {
    private const val EXTENSION = ".m4a"

    fun audioFileName(captureId: String): String = "$captureId$EXTENSION"
}
