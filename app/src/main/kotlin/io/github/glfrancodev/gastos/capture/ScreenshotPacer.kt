package io.github.glfrancodev.gastos.capture

/**
 * Espacia las llamadas a `takeScreenshot` para respetar el intervalo mínimo del sistema (1 s en
 * Android 11; menos en versiones nuevas). El antirrebote cuenta desde el toque, pero la captura
 * sale después de leer el texto y de ocultar el botón, y ese tiempo varía entre toques.
 *
 * @param clock reloj monotónico en milisegundos (`SystemClock::elapsedRealtime` en la app).
 */
class ScreenshotPacer(private val clock: () -> Long, private val minIntervalMs: Long = MIN_INTERVAL_MS) {
    private var lastRequestAt: Long? = null

    /** Cuánto esperar antes de la próxima captura: al menos [minDelayMs] y lo que falte del intervalo. */
    fun delayBeforeNext(minDelayMs: Long): Long {
        val last = lastRequestAt ?: return minDelayMs
        return maxOf(minDelayMs, minIntervalMs - (clock() - last))
    }

    /** Anota que se pidió una captura recién. */
    fun markRequested() {
        lastRequestAt = clock()
    }

    companion object {
        /** El límite de Android 11 (1000 ms) con un margen por la demora en llegar al sistema. */
        const val MIN_INTERVAL_MS = 1_050L
    }
}
