package io.github.glfrancodev.gastos.recording

/** Lo que muestra la pantallita de grabación. */
sealed interface RecordingScreenState {
    data class Recording(val elapsedMs: Long, val maxMs: Long) : RecordingScreenState

    /** "Anotado ✓". */
    data object Saved : RecordingScreenState

    data object MicPermissionMissing : RecordingScreenState

    data object RecorderFailed : RecordingScreenState

    /** Se descartó con "Cancelar": la pantalla se cierra enseguida y no muestra nada. */
    data object Closed : RecordingScreenState
}
