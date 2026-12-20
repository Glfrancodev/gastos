package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.processing.openai.TokenUsage
import java.time.Instant

/** Metas de acierto de la IA definidas en la sección 7 del plan. */
object AccuracyTargets {
    const val QR_AMOUNT = 0.95
    const val CASH_AMOUNT = 0.90
    const val CATEGORY = 0.80
}

/** Fracción de aciertos [matched] sobre [total] ítems esperados. */
data class AccuracyMetric(val matched: Int, val total: Int) {
    /** Proporción en `0.0..1.0`, o `null` si no hubo ítems en este grupo. */
    val rate: Double?
        get() = if (total == 0) null else matched.toDouble() / total.toDouble()

    /** `true`/`false` contra [target], o `null` si [total] es 0. */
    fun meets(target: Double): Boolean? = rate?.let { it >= target }
}

/** Acumulado de tokens consumidos en llamadas a OpenAI. */
data class TokenSummary(
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val reasoningTokens: Long = 0L,
    val cachedInputTokens: Long = 0L
) {
    operator fun plus(usage: TokenUsage?): TokenSummary = if (usage == null) {
        this
    } else {
        TokenSummary(
            inputTokens = inputTokens + usage.inputTokens,
            outputTokens = outputTokens + usage.outputTokens,
            reasoningTokens = reasoningTokens + usage.reasoningTokens,
            cachedInputTokens = cachedInputTokens + usage.cachedInputTokens
        )
    }

    val totalTokens: Long
        get() = inputTokens + outputTokens
}

/** Cantidad de muestras y de ítems esperados en un subconjunto del dataset. */
data class BucketCount(val samples: Int, val expectedItems: Int)

/** Conteos generales del conjunto de muestras evaluado (solo números). */
data class DatasetCounts(
    val evaluatedSamples: Int,
    val totalAvailableLabeled: Int,
    val unlabeledSkipped: Int,
    val imagesWithoutTextSamples: Int,
    val ocrErrorSamples: Int,
    val totalExpectedItems: Int
)

/** Resumen numérico del dataset evaluado. */
data class DatasetSummary(val counts: DatasetCounts, val qrWithText: BucketCount, val cashAudio: BucketCount)

/** Conteos de la fase de transcripción (compartida entre los modelos de extracción). */
data class TranscriptionCounts(val transcribedCount: Int, val reusedCount: Int, val totalAudioDurationMs: Long)

/** Resumen numérico de la etapa de transcripción. */
data class TranscriptionSummary(
    val model: String,
    val counts: TranscriptionCounts,
    val tokens: TokenSummary,
    val errorsByCode: Map<String, Int>,
    val estimatedCostUsd: Double?,
    val abortedErrorCode: String?
)

/**
 * Incidencia en una muestra individual: identifica la muestra solo por [captureId], el código de
 * error si falló y los conteos del emparejamiento. Nunca guarda montos, textos ni destinatarios.
 */
data class SampleIssue(val captureId: String, val errorCode: String?, val match: ItemMatchResult)

/** Acierto de un modelo frente a las métricas del plan. */
data class ModelAccuracySummary(
    val qrAmount: AccuracyMetric,
    val cashAmount: AccuracyMetric,
    val overallAmount: AccuracyMetric,
    val category: AccuracyMetric
)

/** Conteos de ítems faltantes, sobrantes y descartados por las reglas locales. */
data class ModelItemCounts(val missingItems: Int, val extraItems: Int, val droppedItems: Int)

/** Consumo de tokens y costo estimado de un modelo de extracción. */
data class ModelUsage(val tokens: TokenSummary, val estimatedExtractionCostUsd: Double?)

/** Errores e incidencias de un modelo (solo códigos y conteos). */
data class ModelDiagnostics(
    val errorsByCode: Map<String, Int>,
    val abortedErrorCode: String?,
    val issues: List<SampleIssue>
)

/** Resultado completo de evaluar un modelo de extracción sobre el set de muestras. */
data class ModelEvaluationReport(
    val model: String,
    val evaluatedSamples: Int,
    val accuracy: ModelAccuracySummary,
    val items: ModelItemCounts,
    val usage: ModelUsage,
    val diagnostics: ModelDiagnostics
)

/** Informe completo de una corrida del arnés de evaluación (solo números y códigos). */
data class EvaluationReport(
    val generatedAt: Instant,
    val reasoningEffort: String?,
    val reuseExportTranscript: Boolean,
    val dataset: DatasetSummary,
    val transcription: TranscriptionSummary,
    val models: List<ModelEvaluationReport>,
    val pricingSourceNote: String
)
