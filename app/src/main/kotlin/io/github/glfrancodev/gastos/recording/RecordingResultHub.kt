package io.github.glfrancodev.gastos.recording

/**
 * Canal por el que `RecordingActivity` entrega su [RecordingOutcome] al flujo de captura (F2 tarea 4).
 * Activity y servicio viven en el mismo proceso, así que alcanza con un objeto en memoria.
 *
 * - Si hay un oyente, recibe el resultado enseguida (en el hilo principal, donde corre la Activity).
 * - Si todavía no hay oyente, el resultado espera y se entrega al registrarse con [setListener].
 * - Si el proceso muere, se pierde el aviso pero **el audio queda en disco**: el flujo de captura
 *   puede recuperarlo por el nombre ([RecordingFiles.audioFileName]).
 */
class RecordingResultHub {
    private val lock = Any()
    private val pending = ArrayDeque<RecordingOutcome>()
    private var listener: ((RecordingOutcome) -> Unit)? = null

    fun publish(outcome: RecordingOutcome) {
        val current =
            synchronized(lock) {
                listener ?: run {
                    pending.addLast(outcome)
                    null
                }
            }
        current?.invoke(outcome)
    }

    /** Registra el oyente (o lo quita con `null`) y le entrega lo que haya quedado esperando. */
    fun setListener(newListener: ((RecordingOutcome) -> Unit)?) {
        val toDeliver =
            synchronized(lock) {
                listener = newListener
                if (newListener == null) {
                    emptyList()
                } else {
                    pending.toList().also { pending.clear() }
                }
            }
        toDeliver.forEach { newListener?.invoke(it) }
    }

    companion object {
        /** Instancia compartida por la Activity y el servicio. */
        val shared = RecordingResultHub()
    }
}
