package io.github.glfrancodev.gastos.recording

/**
 * Canal por el que `RecordingActivity` entrega su [RecordingOutcome] al flujo de captura (F2 tarea 4).
 * Activity y servicio viven en el mismo proceso, así que alcanza con un objeto en memoria.
 *
 * - Si hay un oyente, recibe el resultado enseguida; si no, el resultado espera y se entrega al
 *   registrarse con [setListener].
 * - La Activity publica siempre desde el hilo principal. Todo (entregar pendientes, publicar, cambiar
 *   de oyente) ocurre con un mismo candado, así que un `publish()` concurrente nunca se adelanta a los
 *   pendientes. Consecuencia: el oyente se invoca con el candado tomado y **no debe bloquearse**
 *   (puede llamar al hub otra vez desde el mismo hilo).
 * - **El servicio debe quitar su oyente en `onDestroy()`** (`clearListener(miOyente)`); si no, un
 *   oyente viejo seguiría recibiendo resultados.
 * - Si el proceso muere, se pierde el aviso y el audio queda suelto en disco (con el nombre de
 *   [RecordingFiles.audioFileName]); no se recupera al arrancar: la limpieza de archivos sin captura
 *   llega con la retención de F5.
 */
class RecordingResultHub {
    private val lock = Any()
    private val pending = ArrayDeque<RecordingOutcome>()
    private var listener: ((RecordingOutcome) -> Unit)? = null

    fun publish(outcome: RecordingOutcome) {
        synchronized(lock) {
            val current = listener
            if (current == null) pending.addLast(outcome) else current(outcome)
        }
    }

    /** Registra el oyente (o lo quita con `null`) y le entrega lo que haya quedado esperando. */
    fun setListener(newListener: ((RecordingOutcome) -> Unit)?) {
        synchronized(lock) {
            listener = newListener
            if (newListener != null) {
                while (pending.isNotEmpty()) newListener(pending.removeFirst())
            }
        }
    }

    /** Quita [expected] solo si sigue siendo el oyente actual (no pisa a uno más nuevo). */
    fun clearListener(expected: (RecordingOutcome) -> Unit) {
        synchronized(lock) {
            if (listener == expected) listener = null
        }
    }

    /** Descarta los resultados que esperan oyente (para tests y para empezar de cero). */
    fun clearPending() {
        synchronized(lock) { pending.clear() }
    }

    companion object {
        /** Instancia compartida por la Activity y el servicio. */
        val shared = RecordingResultHub()
    }
}
