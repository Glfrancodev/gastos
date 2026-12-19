package io.github.glfrancodev.gastos.data

/**
 * Estado de procesamiento de una [Capture] (plan, sección 3).
 *
 * ```
 * PENDING ──► PROCESSING ──► DONE
 *    ▲            │  │
 *    │◄───────────┘  └──► FAILED
 *    │◄── (reproceso manual) ── DONE / FAILED
 * ```
 * `PROCESSING → PENDING` cubre la recuperación de un procesamiento colgado (el sistema mató el
 * proceso a mitad de una llamada) y el reproceso manual vuelve a `PENDING` desde `DONE` o `FAILED`.
 */
enum class CaptureStatus {
    PENDING,
    PROCESSING,
    DONE,
    FAILED
    ;

    /** Estados a los que se puede pasar desde este. */
    val allowedNext: Set<CaptureStatus>
        get() =
            when (this) {
                PENDING -> setOf(PROCESSING)
                PROCESSING -> setOf(DONE, FAILED, PENDING)
                DONE -> setOf(PENDING)
                FAILED -> setOf(PENDING)
            }

    fun canMoveTo(next: CaptureStatus): Boolean = next in allowedNext
}

/** Se lanza al pedir una transición que la máquina de estados no permite. */
class InvalidCaptureTransitionException(val from: CaptureStatus, val to: CaptureStatus) :
    IllegalStateException("Invalid capture transition: $from -> $to")
