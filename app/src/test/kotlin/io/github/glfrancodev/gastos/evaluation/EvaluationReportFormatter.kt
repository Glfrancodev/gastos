package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.data.Capture
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formatea un [EvaluationReport] en Markdown **solo con números**, códigos de error e
 * identificadores de muestra (`captureId`). Nunca imprime textos de comprobantes, transcripciones,
 * destinatarios, montos de muestras ni la API key.
 */
object EvaluationReportFormatter {
    private const val PERCENT_SCALE = 100.0
    private const val MILLIS_PER_SECOND = 1_000.0
    private val TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")

    fun formatMarkdown(report: EvaluationReport): String = buildString {
        appendLine("# Reporte del arnés de evaluación — Gastos")
        appendLine()
        appendHeader(report)
        appendDatasetSection(report.dataset)
        appendTranscriptionSection(report.transcription)
        appendModelsSection(report)
        appendIssuesSection(report.models)
        appendNotesSection(report)
    }

    private fun StringBuilder.appendHeader(report: EvaluationReport) {
        val localTime = TIMESTAMP_FORMATTER.format(report.generatedAt.atZone(Capture.ZONE))
        val effort = report.reasoningEffort ?: "(sin parámetro reasoning.effort)"
        val transcriptMode = if (report.reuseExportTranscript) {
            "reutiliza transcriptText del export si existe"
        } else {
            "transcribe audios con OpenAI"
        }
        appendLine("- **Fecha:** $localTime")
        appendLine("- **Esfuerzo de razonamiento:** `$effort`")
        appendLine("- **Transcripción:** `${report.transcription.model}` ($transcriptMode)")
        appendLine(
            "- **Metas (plan, sección 7):** monto QR con texto ≥ ${formatPercent(AccuracyTargets.QR_AMOUNT)}, " +
                "monto efectivo ≥ ${formatPercent(AccuracyTargets.CASH_AMOUNT)}, " +
                "categoría ≥ ${formatPercent(AccuracyTargets.CATEGORY)}"
        )
        appendLine()
    }

    private fun StringBuilder.appendDatasetSection(dataset: DatasetSummary) {
        val counts = dataset.counts
        appendLine("## Conjunto evaluado")
        appendLine()
        appendLine("| Métrica | Cantidad |")
        appendLine("|---|---:|")
        appendLine(
            "| Muestras evaluadas | ${counts.evaluatedSamples} (de ${counts.totalAvailableLabeled} etiquetadas) |"
        )
        if (counts.unlabeledSkipped > 0) {
            appendLine("| Muestras sin etiquetar omitidas (sin `expected.json`) | ${counts.unlabeledSkipped} |")
        }
        appendLine("| Ítems esperados totales | ${counts.totalExpectedItems} |")
        appendLine(
            "| QR con texto (`screenText` u `ocrText`) | ${dataset.qrWithText.samples} muestras " +
                "(${dataset.qrWithText.expectedItems} ítems) |"
        )
        appendLine(
            "| Audios de efectivo | ${dataset.cashAudio.samples} muestras " +
                "(${dataset.cashAudio.expectedItems} ítems) |"
        )
        appendLine(
            "| Muestras con imagen sin texto (ni `screenText` ni `ocrText`) | ${counts.imagesWithoutTextSamples} |"
        )
        if (counts.ocrErrorSamples > 0) {
            appendLine("| Muestras con `ocrError` en el export | ${counts.ocrErrorSamples} |")
        }
        appendLine()
    }

    private fun StringBuilder.appendTranscriptionSection(transcription: TranscriptionSummary) {
        appendLine("## Transcripción (compartida entre modelos)")
        appendLine()
        val seconds = formatDecimal(transcription.counts.totalAudioDurationMs / MILLIS_PER_SECOND, 1)
        appendLine("- **Modelo:** `${transcription.model}`")
        appendLine("- **Audios transcriptos:** ${transcription.counts.transcribedCount} ($seconds s acumulados)")
        appendLine("- **Transcripciones reutilizadas del export:** ${transcription.counts.reusedCount}")
        if (transcription.tokens.totalTokens > 0L) {
            appendLine(
                "- **Tokens informados:** ${transcription.tokens.inputTokens} entrada / " +
                    "${transcription.tokens.outputTokens} salida"
            )
        }
        appendLine("- **Costo estimado de transcripción:** ${formatUsd(transcription.estimatedCostUsd)}")
        appendLine("- **Errores por código:** ${formatErrors(transcription.errorsByCode)}")
        transcription.abortedErrorCode?.let { code ->
            appendLine("- **Corrida interrumpida por error de cuenta:** `$code`")
        }
        appendLine()
    }

    private fun StringBuilder.appendModelsSection(report: EvaluationReport) {
        appendLine("## Resultados por modelo de extracción")
        appendLine()
        if (report.models.isEmpty()) {
            appendLine("_No se ejecutó ningún modelo de extracción._")
            appendLine()
            return
        }
        appendLine(
            "| Modelo | Muestras | Monto QR (≥ 95 %) | Monto efectivo (≥ 90 %) | Categoría (≥ 80 %) | " +
                "Falt. / Sobr. / Desc. | Errores | Tokens (in / out / raz.) | Costo extr. | Total c/ transcr. |"
        )
        appendLine("|---|---:|---|---|---|---|---|---:|---:|---:|")
        for (model in report.models) {
            appendLine(formatModelRow(model, report.transcription.estimatedCostUsd))
        }
        appendLine()
        appendErrorBreakdown(report.models)
    }

    private fun formatModelRow(model: ModelEvaluationReport, transcriptionCostUsd: Double?): String {
        val acc = model.accuracy
        val totalErrors = model.diagnostics.errorsByCode.values.sum()
        val errorCell = if (model.diagnostics.abortedErrorCode != null) {
            "$totalErrors (abortado: `${model.diagnostics.abortedErrorCode}`)"
        } else {
            totalErrors.toString()
        }
        val tokens = model.usage.tokens
        val tokenCell = "${tokens.inputTokens} / ${tokens.outputTokens} / ${tokens.reasoningTokens}"
        val extractionCost = model.usage.estimatedExtractionCostUsd
        // Sin precio de la transcripción el total no se conoce: N/D en vez de mostrar solo la extracción.
        val combinedCost =
            if (extractionCost != null && transcriptionCostUsd != null) {
                extractionCost + transcriptionCostUsd
            } else {
                null
            }
        return listOf(
            "`${model.model}`",
            model.evaluatedSamples.toString(),
            formatAccuracyCell(acc.qrAmount, AccuracyTargets.QR_AMOUNT),
            formatAccuracyCell(acc.cashAmount, AccuracyTargets.CASH_AMOUNT),
            formatAccuracyCell(acc.category, AccuracyTargets.CATEGORY),
            "${model.items.missingItems} / ${model.items.extraItems} / ${model.items.droppedItems}",
            errorCell,
            tokenCell,
            formatUsd(extractionCost),
            formatUsd(combinedCost)
        ).joinToString(prefix = "| ", separator = " | ", postfix = " |")
    }

    private fun StringBuilder.appendErrorBreakdown(models: List<ModelEvaluationReport>) {
        val withErrors = models.filter { it.diagnostics.errorsByCode.isNotEmpty() }
        if (withErrors.isEmpty()) return
        appendLine("### Errores por código")
        appendLine()
        for (model in withErrors) {
            appendLine("- `${model.model}`: ${formatErrors(model.diagnostics.errorsByCode)}")
        }
        appendLine()
    }

    private fun StringBuilder.appendIssuesSection(models: List<ModelEvaluationReport>) {
        val withIssues = models.filter { it.diagnostics.issues.isNotEmpty() }
        if (withIssues.isEmpty()) return
        appendLine("## Muestras con desaciertos o errores (solo IDs y conteos)")
        appendLine()
        for (model in withIssues) {
            appendLine("### `${model.model}` (${model.diagnostics.issues.size})")
            appendLine()
            appendLine("| `captureId` | Error | Esperados | Extraídos | Montos OK | Categorías OK |")
            appendLine("|---|---|---:|---:|---:|---:|")
            for (issue in model.diagnostics.issues) {
                val err = issue.errorCode?.let { "`$it`" } ?: "-"
                val m = issue.match
                appendLine(
                    "| `${issue.captureId}` | $err | ${m.expectedCount} | ${m.predictedCount} | " +
                        "${m.amountMatches} | ${m.categoryMatches} |"
                )
            }
            appendLine()
        }
    }

    private fun StringBuilder.appendNotesSection(report: EvaluationReport) {
        appendLine("## Reglas y referencias")
        appendLine()
        appendLine(
            "- **Emparejamiento:** asignación óptima 1 a 1 por muestra maximizando primero montos exactos " +
                "y, en empate, categorías exactas. Los ítems esperados faltantes cuentan como desacierto."
        )
        appendLine(
            "- **Categoría razonable:** coincide exactamente con la categoría etiquetada en `expected.json`."
        )
        appendLine("- **Fuente de precios:** ${report.pricingSourceNote}. Modelos sin precio figuran como `N/D`.")
        appendLine(
            "- **Tokens de razonamiento:** en `/v1/responses`, `output_tokens` ya incluye los tokens de " +
                "razonamiento; la columna `raz.` se muestra solo como referencia y no se cobra dos veces."
        )
    }

    private fun formatAccuracyCell(metric: AccuracyMetric, target: Double): String {
        val rate = metric.rate ?: return "N/D (0/0)"
        val badge = if (metric.meets(target) == true) "OK" else "NO"
        return "${metric.matched}/${metric.total} (${formatPercent(rate)}) [$badge]"
    }

    private fun formatPercent(rate: Double): String = "${formatDecimal(rate * PERCENT_SCALE, 1)} %"

    private fun formatUsd(amountUsd: Double?): String =
        if (amountUsd == null) "N/D" else "US$ ${formatDecimal(amountUsd, 4)}"

    private fun formatDecimal(value: Double, decimals: Int): String = String.format(Locale.US, "%.${decimals}f", value)

    private fun formatErrors(errorsByCode: Map<String, Int>): String = if (errorsByCode.isEmpty()) {
        "ninguno"
    } else {
        errorsByCode.entries.joinToString(", ") { (code, count) -> "`$code`: $count" }
    }
}
