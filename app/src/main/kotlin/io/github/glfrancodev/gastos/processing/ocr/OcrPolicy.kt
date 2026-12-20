package io.github.glfrancodev.gastos.processing.ocr

import io.github.glfrancodev.gastos.data.Capture

/** Motivo por el cual el OCR no se ejecutó sobre una captura. */
enum class OcrSkipReason {
    /** La captura no tiene imagen (por ejemplo, gasto en efectivo o captura de pantalla fallida). */
    NO_SCREENSHOT,

    /** Ya existe texto directo leído de la pantalla por accesibilidad (`screenText`). */
    HAS_SCREEN_TEXT,

    /** La etapa de OCR ya se completó antes (`ocrText != null`, incluso si quedó vacío `""`). */
    ALREADY_HAS_OCR_TEXT,

    /** La captura no está en `PROCESSING` (o cambió de estado mientras corría el OCR). */
    NOT_PROCESSING,

    /** La captura fue borrada mientras corría el OCR. */
    CAPTURE_DELETED
}

/** Decisión pura sobre si una [Capture] necesita pasar por OCR local. */
sealed interface OcrDecision {
    /** Corresponde correr el OCR sobre [screenshotFile]. */
    data class Run(val screenshotFile: String) : OcrDecision

    /** No corresponde correr el OCR por [reason]. */
    data class Skip(val reason: OcrSkipReason) : OcrDecision
}

/**
 * Regla pura de la etapa 1 del procesamiento (plan, sección 3 · ADR 0003):
 * el OCR corre **solo** cuando hay imagen, no hay texto directo de pantalla (`screenText` nulo o
 * en blanco) y todavía no se calculó `ocrText` (`ocrText == null`).
 *
 * Nota: `ocrText = ""` (cadena vacía, no `null`) marca que el OCR ya corrió y no encontró texto
 * legible, así un reintento de etapas posteriores no vuelve a correr ML Kit sobre la misma imagen.
 */
object OcrPolicy {
    fun evaluate(capture: Capture): OcrDecision = when {
        capture.screenshotFile.isNullOrBlank() -> OcrDecision.Skip(OcrSkipReason.NO_SCREENSHOT)
        !capture.screenText.isNullOrBlank() -> OcrDecision.Skip(OcrSkipReason.HAS_SCREEN_TEXT)
        capture.ocrText != null -> OcrDecision.Skip(OcrSkipReason.ALREADY_HAS_OCR_TEXT)
        else -> OcrDecision.Run(capture.screenshotFile)
    }

    fun shouldRun(capture: Capture): Boolean = evaluate(capture) is OcrDecision.Run
}
