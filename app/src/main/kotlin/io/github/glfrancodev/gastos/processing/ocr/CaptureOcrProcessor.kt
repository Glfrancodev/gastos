package io.github.glfrancodev.gastos.processing.ocr

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileNames
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.data.SaveOcrWhileProcessingResult

/** Resultado de ejecutar la etapa de OCR sobre una [Capture]. */
sealed interface CaptureOcrOutcome {
    /** El OCR corrió y `ocrText` quedó guardado de forma atómica en Room. */
    data class Completed(val capture: Capture) : CaptureOcrOutcome

    /**
     * No hizo falta correr el OCR, la captura cambió de estado (en cuyo caso [capture] refleja la
     * fila real releída) o la captura fue borrada ([reason] == [OcrSkipReason.CAPTURE_DELETED] y
     * [capture] == `null`).
     */
    data class Skipped(val capture: Capture?, val reason: OcrSkipReason) : CaptureOcrOutcome

    /**
     * El OCR falló sin romper nada: la captura queda intacta (`ocrText` sigue en `null`) y [error]
     * le indica al worker el código (`error.code`) y si conviene reintentar (`error.retryable`).
     */
    data class Failed(val capture: Capture, val error: OcrError) : CaptureOcrOutcome
}

/**
 * Etapa 1 reanudable del procesamiento (plan, sección 3 · ADR 0003): decide con [OcrPolicy] si una
 * captura en `PROCESSING` necesita OCR, pasa el archivo local al [OcrEngine] y guarda `ocrText` de
 * forma atómica mediante [CaptureRepository.saveOcrTextWhileProcessing].
 *
 * - La imagen solo va al motor local ([OcrEngine]); este componente no tiene acceso a red.
 * - Si el OCR falla, no cambia el estado de la captura ni lanza excepción: devuelve
 *   [CaptureOcrOutcome.Failed] para que el worker (F4 tarea 7) decida reintentar (`releaseForRetry`)
 *   o marcar fallo (`fail`), o seguir con el audio si existe.
 * - Distingue borrado concurrente ([OcrSkipReason.CAPTURE_DELETED]) de cambio de estado
 *   ([OcrSkipReason.NOT_PROCESSING] con el estado real releído), y deja propagar errores reales de
 *   la base (por ejemplo base cerrada).
 * - Si la corrutina se cancela, relanza [kotlinx.coroutines.CancellationException] sin escribir en la base.
 */
class CaptureOcrProcessor(
    private val captureRepository: CaptureRepository,
    private val fileStore: FileStore,
    private val ocrEngine: OcrEngine
) {
    suspend fun process(capture: Capture): CaptureOcrOutcome {
        val decision = OcrPolicy.evaluate(capture)
        return when {
            decision is OcrDecision.Skip -> CaptureOcrOutcome.Skipped(capture, decision.reason)

            capture.status != CaptureStatus.PROCESSING ->
                CaptureOcrOutcome.Skipped(capture, OcrSkipReason.NOT_PROCESSING)

            else -> runOcr(capture, (decision as OcrDecision.Run).screenshotFile)
        }
    }

    private suspend fun runOcr(capture: Capture, screenshotFile: String): CaptureOcrOutcome {
        val imageFile =
            resolveScreenshotOrNull(screenshotFile)
                ?: return CaptureOcrOutcome.Failed(capture, OcrError.FileMissing)
        return when (val result = ocrEngine.recognize(imageFile)) {
            is OcrResult.Failure -> CaptureOcrOutcome.Failed(capture, result.error)
            is OcrResult.Success -> persistOcrText(capture.id, result.text.trim())
        }
    }

    private fun resolveScreenshotOrNull(fileName: String) = if (!FileNames.isValid(fileName)) {
        null
    } else {
        try {
            fileStore.resolve(FileKind.SCREENSHOT, fileName)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private suspend fun persistOcrText(captureId: String, normalizedText: String): CaptureOcrOutcome =
        when (val saved = captureRepository.saveOcrTextWhileProcessing(captureId, normalizedText)) {
            is SaveOcrWhileProcessingResult.Saved -> CaptureOcrOutcome.Completed(saved.capture)

            is SaveOcrWhileProcessingResult.NotProcessing ->
                CaptureOcrOutcome.Skipped(saved.current, OcrSkipReason.NOT_PROCESSING)

            SaveOcrWhileProcessingResult.Deleted ->
                CaptureOcrOutcome.Skipped(capture = null, reason = OcrSkipReason.CAPTURE_DELETED)
        }
}
