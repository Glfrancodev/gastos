package io.github.glfrancodev.gastos.capture

/**
 * Antirrebote del botón: acepta un toque solo si pasó al menos [minIntervalMs] desde el último
 * aceptado. Evita capturas dobles por un toque doble y respeta el límite del sistema entre
 * llamadas a `takeScreenshot` (plan, sección 3: ≥ 1 s).
 *
 * @param clock reloj monotónico en milisegundos (`SystemClock::elapsedRealtime` en la app).
 */
class TapDebouncer(private val clock: () -> Long, private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS) {
    private var lastAcceptedAt: Long? = null

    /** @return `true` si el toque se acepta (y cuenta como el último aceptado). */
    fun tryAccept(): Boolean {
        val now = clock()
        val last = lastAcceptedAt
        if (last != null && now - last < minIntervalMs) return false
        lastAcceptedAt = now
        return true
    }

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 1_000L
    }
}
