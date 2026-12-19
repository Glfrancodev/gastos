package io.github.glfrancodev.gastos.capture

import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.recording.RecordingOutcome

/**
 * Lo que se supo en el momento del toque.
 *
 * @property bankAppId la banca configurada que estaba en pantalla, o `null` si es efectivo.
 * @property screenText el texto de la banca; siempre `null` en efectivo (no se lee).
 */
data class TapContext(
    val captureId: String,
    val createdAtMs: Long,
    val sourcePackage: String?,
    val bankAppId: String?,
    val screenText: String?
)

/** Qué hacer con un toque cuando terminó la grabación. */
sealed interface CaptureDecision {
    /** Guardar la captura. */
    data class Save(val draft: CaptureDraft) : CaptureDecision

    /** No guardar nada y borrar la imagen que se haya alcanzado a escribir. */
    data class Discard(val screenshotFile: String?) : CaptureDecision
}

/**
 * Reglas de guardado del flujo de captura (plan, sección 3, "Flujo de captura" y sus casos borde).
 * Pura: no toca Android, la base ni los archivos.
 */
object CapturePolicy {
    /**
     * - Audio guardado: se guarda la captura con el audio (y, en una banca, la imagen y el texto).
     * - "Cancelar": no se guarda nada, ni siquiera la imagen de la banca.
     * - Sin audio (sin permiso de micrófono, error del grabador, se fue de la pantalla antes de
     *   grabar): en una banca se guarda igual la imagen y el texto; en efectivo no hay nada que
     *   guardar.
     *
     * @param screenshotFile la imagen ya escrita, o `null` si no hubo (efectivo o falló la captura).
     */
    fun decide(tap: TapContext, screenshotFile: String?, outcome: RecordingOutcome): CaptureDecision {
        require(outcome.captureId == tap.captureId) { "Outcome for another capture" }
        val isBank = tap.bankAppId != null
        val base =
            CaptureDraft(
                id = tap.captureId,
                createdAtMs = tap.createdAtMs,
                sourcePackage = tap.sourcePackage,
                bankAppId = tap.bankAppId,
                screenshotFile = screenshotFile.takeIf { isBank },
                screenText = tap.screenText.takeIf { isBank }
            )
        return when (outcome) {
            is RecordingOutcome.Saved ->
                CaptureDecision.Save(base.copy(audioFile = outcome.audioFileName, audioDurationMs = outcome.durationMs))

            is RecordingOutcome.Cancelled -> CaptureDecision.Discard(screenshotFile)

            is RecordingOutcome.Failed ->
                if (isBank) CaptureDecision.Save(base) else CaptureDecision.Discard(screenshotFile)
        }
    }
}
