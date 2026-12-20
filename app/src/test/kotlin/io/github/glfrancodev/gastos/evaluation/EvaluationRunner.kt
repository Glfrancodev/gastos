package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.ExpenseDraft
import io.github.glfrancodev.gastos.processing.extraction.ExtractionPrompt
import io.github.glfrancodev.gastos.processing.extraction.ExtractionRules
import io.github.glfrancodev.gastos.processing.extraction.MalformedExtractionException
import io.github.glfrancodev.gastos.processing.openai.OpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.processing.openai.TokenUsage
import io.github.glfrancodev.gastos.processing.openai.TranscriptionRequest
import java.io.File
import java.time.Clock
import kotlinx.coroutines.delay

/**
 * Orquesta una corrida del arnés de evaluación reusando el código de producción:
 * [ExtractionPrompt], [ExtractionRules], [TranscriptionRequest.withLanguageHint] y [OpenAiClient].
 *
 * - **OCR:** ML Kit no corre en la JVM; se usa `screenText` u `ocrText` del export y se cuentan las
 *   muestras con imagen que no tienen ninguno de los dos.
 * - **Transcripción:** corre una sola vez por muestra (se comparte entre todos los modelos de
 *   extracción comparados en la misma corrida), salvo que `reuseExportTranscript` esté activo y la
 *   muestra ya traiga `transcriptText`.
 *   Si la transcripción falla y el export trae `transcriptText`, se usa ese (cuenta como reusada).
 * - **Errores pasajeros** (límite de velocidad, servidor, timeout, red): cada llamada se reintenta
 *   tras las esperas de [retryDelaysMs], para que un corte no cuente como desacierto del modelo. Si
 *   igual falla, el código queda en el reporte.
 * - **Errores de cuenta** (`missing_api_key`, `invalid_api_key_format`, `unauthorized`,
 *   `insufficient_quota`): cortan la corrida enseguida para no insistir con pedidos rechazados.
 */
class EvaluationRunner(
    private val openAiClient: OpenAiClient,
    private val clock: Clock = Clock.systemUTC(),
    private val retryDelaysMs: List<Long> = DEFAULT_RETRY_DELAYS_MS
) {
    suspend fun run(
        loaded: LoadedSamples,
        config: EvaluationConfig,
        onProgress: (String) -> Unit = {}
    ): EvaluationReport {
        val dataset = summarizeDataset(loaded)
        val prepared = prepareTranscripts(loaded.samples, config, onProgress)
        val modelReports =
            if (prepared.summary.abortedErrorCode != null) {
                emptyList()
            } else {
                evaluateAllModels(prepared.samples, config, onProgress)
            }
        return EvaluationReport(
            generatedAt = clock.instant(),
            reasoningEffort = config.reasoningEffort,
            reuseExportTranscript = config.reuseExportTranscript,
            dataset = dataset,
            transcription = prepared.summary,
            models = modelReports,
            pricingSourceNote = config.pricingTable.sourceNote
        )
    }

    private fun summarizeDataset(loaded: LoadedSamples): DatasetSummary {
        var qrSamples = 0
        var qrItems = 0
        var cashSamples = 0
        var cashItems = 0
        var imagesWithoutText = 0
        var ocrErrors = 0
        var totalExpectedItems = 0

        for (sample in loaded.samples) {
            totalExpectedItems += sample.expectedItems.size
            val hasReceiptText = ExtractionPrompt.receiptText(sample.capture) != null
            if (sample.hasScreenshot && !hasReceiptText) imagesWithoutText++
            if (sample.ocrError != null) ocrErrors++
            if (sample.isQrWithText()) {
                qrSamples++
                qrItems += sample.expectedItems.size
            }
            if (sample.isCashAudio()) {
                cashSamples++
                cashItems += sample.expectedItems.size
            }
        }

        return DatasetSummary(
            counts = DatasetCounts(
                evaluatedSamples = loaded.samples.size,
                totalAvailableLabeled = loaded.totalAvailableLabeled,
                unlabeledSkipped = loaded.unlabeledCount,
                imagesWithoutTextSamples = imagesWithoutText,
                ocrErrorSamples = ocrErrors,
                totalExpectedItems = totalExpectedItems
            ),
            qrWithText = BucketCount(samples = qrSamples, expectedItems = qrItems),
            cashAudio = BucketCount(samples = cashSamples, expectedItems = cashItems)
        )
    }

    private suspend fun prepareTranscripts(
        samples: List<EvaluationSample>,
        config: EvaluationConfig,
        onProgress: (String) -> Unit
    ): PreparedBatch {
        val state = TranscriptionAccumulator()
        val preparedSamples = mutableListOf<PreparedSample>()

        for ((index, sample) in samples.withIndex()) {
            val label = "[transcripción ${index + 1}/${samples.size}] ${sample.captureId}"
            val updatedCapture = resolveTranscriptForSample(sample, config, state) { onProgress(label) }
            preparedSamples += PreparedSample(sample = sample, capture = updatedCapture)
            if (state.abortedErrorCode != null) break
        }

        val summary = TranscriptionSummary(
            model = config.transcriptionModel,
            counts = TranscriptionCounts(
                transcribedCount = state.transcribedCount,
                reusedCount = state.reusedCount,
                totalAudioDurationMs = state.totalAudioDurationMs
            ),
            tokens = state.tokens,
            errorsByCode = state.errorsByCode.toSortedMap(),
            estimatedCostUsd = config.pricingTable.estimateTranscriptionCostUsd(
                model = config.transcriptionModel,
                totalAudioDurationMs = state.totalAudioDurationMs
            ),
            abortedErrorCode = state.abortedErrorCode
        )
        return PreparedBatch(preparedSamples, summary)
    }

    private suspend fun resolveTranscriptForSample(
        sample: EvaluationSample,
        config: EvaluationConfig,
        state: TranscriptionAccumulator,
        reportProgress: () -> Unit
    ): Capture {
        val capture = sample.capture
        val shouldReuse = capture.transcriptText != null && (config.reuseExportTranscript || sample.audioFile == null)
        if (shouldReuse) {
            state.reusedCount++
            return capture
        }
        val audioFile = sample.audioFile
        if (audioFile == null) {
            if (capture.audioFile != null) state.recordError(AUDIO_FILE_MISSING_ERROR)
            return capture
        }
        reportProgress()
        return transcribeAudio(sample, audioFile, config.transcriptionModel, state)
    }

    private suspend fun transcribeAudio(
        sample: EvaluationSample,
        audioFile: File,
        transcriptionModel: String,
        state: TranscriptionAccumulator
    ): Capture = try {
        val request = TranscriptionRequest.withLanguageHint(audioFile, transcriptionModel)
        val result = withRetries { openAiClient.transcribe(request) }
        state.transcribedCount++
        state.totalAudioDurationMs += sample.capture.audioDurationMs.coerceAtLeast(0L)
        state.tokens += result.usage
        sample.capture.copy(transcriptText = result.text.trim())
    } catch (e: OpenAiException) {
        state.recordError(e.code)
        if (isFatalAccountError(e)) state.abortedErrorCode = e.code
        if (sample.capture.transcriptText != null) state.reusedCount++
        sample.capture
    }

    /** Corre [call] y lo reintenta ante errores pasajeros, una vez por cada espera de [retryDelaysMs]. */
    private suspend fun <T> withRetries(call: suspend () -> T): T {
        for (waitMs in retryDelaysMs) {
            try {
                return call()
            } catch (e: OpenAiException) {
                if (!isTransient(e)) throw e
                delay(
                    (e as? OpenAiException.RateLimited)?.retryAfter?.inWholeMilliseconds?.coerceAtLeast(waitMs)
                        ?: waitMs
                )
            }
        }
        return call()
    }

    private suspend fun evaluateAllModels(
        preparedSamples: List<PreparedSample>,
        config: EvaluationConfig,
        onProgress: (String) -> Unit
    ): List<ModelEvaluationReport> {
        val reports = mutableListOf<ModelEvaluationReport>()
        for (model in config.models) {
            val report = evaluateModel(model, preparedSamples, config, onProgress)
            reports += report
            if (report.diagnostics.abortedErrorCode != null) break
        }
        return reports
    }

    private suspend fun evaluateModel(
        model: String,
        preparedSamples: List<PreparedSample>,
        config: EvaluationConfig,
        onProgress: (String) -> Unit
    ): ModelEvaluationReport {
        val acc = ModelAccumulator()
        val total = preparedSamples.size

        for ((index, prepared) in preparedSamples.withIndex()) {
            onProgress("[$model ${index + 1}/$total] ${prepared.sample.captureId}")
            val outcome = runExtractionStep(prepared, model, config.reasoningEffort)
            acc.record(prepared.sample, outcome)
            if (outcome.abortedErrorCode != null) {
                acc.abortedErrorCode = outcome.abortedErrorCode
                break
            }
        }
        return acc.toReport(model, config.pricingTable)
    }

    private suspend fun runExtractionStep(
        prepared: PreparedSample,
        model: String,
        reasoningEffort: String?
    ): SingleExtractionOutcome {
        val capture = prepared.capture
        if (!ExtractionPrompt.hasContent(capture)) {
            return SingleExtractionOutcome(drafts = emptyList(), droppedItems = 0, usage = null)
        }
        val request = ExtractionPrompt.request(
            capture = capture,
            categories = prepared.sample.categories,
            model = model,
            reasoningEffort = reasoningEffort
        )
        return try {
            val response = withRetries { openAiClient.extract(request) }
            val assembled = ExtractionRules.assemble(response.output, capture, prepared.sample.categories)
            SingleExtractionOutcome(
                drafts = assembled.drafts,
                droppedItems = assembled.droppedItems,
                usage = response.usage
            )
        } catch (_: MalformedExtractionException) {
            SingleExtractionOutcome(
                drafts = emptyList(),
                droppedItems = 0,
                usage = null,
                errorCode = MALFORMED_EXTRACTION_ERROR
            )
        } catch (e: OpenAiException) {
            SingleExtractionOutcome(
                drafts = emptyList(),
                droppedItems = 0,
                usage = null,
                errorCode = e.code,
                abortedErrorCode = e.code.takeIf { isFatalAccountError(e) }
            )
        }
    }

    private fun isFatalAccountError(error: OpenAiException): Boolean = when (error) {
        is OpenAiException.MissingApiKey,
        is OpenAiException.InvalidApiKeyFormat,
        is OpenAiException.Unauthorized,
        is OpenAiException.QuotaExceeded -> true

        else -> false
    }

    private fun isTransient(error: OpenAiException): Boolean = when (error) {
        is OpenAiException.RateLimited,
        is OpenAiException.Server,
        is OpenAiException.Timeout,
        is OpenAiException.Network -> true

        else -> false
    }

    private class PreparedSample(val sample: EvaluationSample, val capture: Capture)

    private class PreparedBatch(val samples: List<PreparedSample>, val summary: TranscriptionSummary)

    private class SingleExtractionOutcome(
        val drafts: List<ExpenseDraft>,
        val droppedItems: Int,
        val usage: TokenUsage?,
        val errorCode: String? = null,
        val abortedErrorCode: String? = null
    )

    private class TranscriptionAccumulator {
        var transcribedCount = 0
        var reusedCount = 0
        var totalAudioDurationMs = 0L
        var tokens = TokenSummary()
        val errorsByCode = linkedMapOf<String, Int>()
        var abortedErrorCode: String? = null

        fun recordError(code: String) {
            errorsByCode[code] = (errorsByCode[code] ?: 0) + 1
        }
    }

    private class ModelAccumulator {
        var evaluatedSamples = 0
        var qrExpected = 0
        var qrMatched = 0
        var cashExpected = 0
        var cashMatched = 0
        var totalExpected = 0
        var totalAmountMatched = 0
        var totalCategoryMatched = 0
        var missingItems = 0
        var extraItems = 0
        var droppedItems = 0
        var tokens = TokenSummary()
        val errorsByCode = linkedMapOf<String, Int>()
        var abortedErrorCode: String? = null
        val issues = mutableListOf<SampleIssue>()

        fun record(sample: EvaluationSample, outcome: SingleExtractionOutcome) {
            evaluatedSamples++
            tokens += outcome.usage
            droppedItems += outcome.droppedItems
            outcome.errorCode?.let { code ->
                errorsByCode[code] = (errorsByCode[code] ?: 0) + 1
            }

            val match = ItemMatcher.match(sample.expectedItems, outcome.drafts)
            totalExpected += match.expectedCount
            totalAmountMatched += match.amountMatches
            totalCategoryMatched += match.categoryMatches
            missingItems += match.missingItems
            extraItems += match.extraItems

            if (sample.isQrWithText()) {
                qrExpected += match.expectedCount
                qrMatched += match.amountMatches
            }
            if (sample.isCashAudio()) {
                cashExpected += match.expectedCount
                cashMatched += match.amountMatches
            }

            if (outcome.errorCode != null || !match.isPerfect) {
                issues += SampleIssue(captureId = sample.captureId, errorCode = outcome.errorCode, match = match)
            }
        }

        fun toReport(model: String, pricingTable: ModelPricingTable): ModelEvaluationReport = ModelEvaluationReport(
            model = model,
            evaluatedSamples = evaluatedSamples,
            accuracy = ModelAccuracySummary(
                qrAmount = AccuracyMetric(qrMatched, qrExpected),
                cashAmount = AccuracyMetric(cashMatched, cashExpected),
                overallAmount = AccuracyMetric(totalAmountMatched, totalExpected),
                category = AccuracyMetric(totalCategoryMatched, totalExpected)
            ),
            items = ModelItemCounts(
                missingItems = missingItems,
                extraItems = extraItems,
                droppedItems = droppedItems
            ),
            usage = ModelUsage(
                tokens = tokens,
                estimatedExtractionCostUsd = pricingTable.estimateExtractionCostUsd(
                    model = model,
                    inputTokens = tokens.inputTokens,
                    outputTokens = tokens.outputTokens
                )
            ),
            diagnostics = ModelDiagnostics(
                errorsByCode = errorsByCode.toSortedMap(),
                abortedErrorCode = abortedErrorCode,
                issues = issues.toList()
            )
        )
    }

    companion object {
        const val AUDIO_FILE_MISSING_ERROR = "audio_file_missing"
        const val MALFORMED_EXTRACTION_ERROR = "malformed_extraction"

        /** Esperas entre reintentos ante errores pasajeros (dos reintentos). */
        val DEFAULT_RETRY_DELAYS_MS = listOf(2_000L, 10_000L)
    }
}

/** Comprobante QR con texto: lo que mide la meta de monto en QR (sección 7 del plan). */
private fun EvaluationSample.isQrWithText(): Boolean =
    capture.bankAppId != null && ExtractionPrompt.receiptText(capture) != null

/** Efectivo con audio: lo que mide la meta de monto en audios de efectivo (sección 7 del plan). */
private fun EvaluationSample.isCashAudio(): Boolean =
    capture.bankAppId == null && (audioFile != null || capture.audioFile != null || capture.transcriptText != null)
