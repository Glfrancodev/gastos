package io.github.glfrancodev.gastos.processing

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.CompleteWithExpensesResult
import io.github.glfrancodev.gastos.data.ExpenseDraft
import io.github.glfrancodev.gastos.data.ExpenseRepository
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileNames
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.processing.extraction.ExtractionPrompt
import io.github.glfrancodev.gastos.processing.extraction.ExtractionRules
import io.github.glfrancodev.gastos.processing.ocr.CaptureOcrOutcome
import io.github.glfrancodev.gastos.processing.ocr.CaptureOcrProcessor
import io.github.glfrancodev.gastos.processing.ocr.OcrSkipReason
import io.github.glfrancodev.gastos.processing.openai.OpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.processing.openai.TranscriptionRequest
import io.github.glfrancodev.gastos.settings.AiSettings
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Lo que una corrida necesita saber: modelos de IA y categorías entre las que se clasifica. */
data class ProcessingConfig(val ai: AiSettings, val categories: List<Category>)

/** Cómo terminó una captura en [CaptureStages.run]. Los errores de OpenAI se propagan como excepción. */
sealed interface StageOutcome {
    /** Quedó en `DONE` (con gastos, "sin gasto" o sin tocar los gastos que la usuaria corrigió). */
    data object Completed : StageOutcome

    /** La captura se borró o dejó de estar en `PROCESSING` mientras tanto: no se toca más. */
    data object Gone : StageOutcome

    /** Falló una etapa local; [retryable] dice si conviene otro intento. [code] no lleva datos personales. */
    data class Failed(val code: String, val retryable: Boolean) : StageOutcome
}

/**
 * Las etapas reanudables de una captura en `PROCESSING` (plan, sección 3, "Etapas reanudables"):
 *
 * 1. **OCR** local ([CaptureOcrProcessor]): solo si hay imagen, no hay `screenText` y `ocrText` es `null`.
 * 2. **Transcripción**: solo si hay audio y `transcriptText` es `null`. Se guarda apenas vuelve, así un
 *    reintento no la paga dos veces.
 * 3. **Extracción** ([ExtractionPrompt], [ExtractionRules]) y guardado atómico con
 *    [ExpenseRepository.completeWithExpenses]. Sin comprobante ni audio con texto no se llama a OpenAI:
 *    la captura queda "sin gasto".
 *
 * Si una fuente falla sin remedio (imagen ilegible, audio que no está) y la otra tiene contenido, se
 * sigue con esa: un comprobante sin audio o un audio sin comprobante alcanzan para armar el gasto.
 * A OpenAI solo van el audio y texto; la imagen nunca sale del celular (ADR 0003).
 */
class CaptureStages(
    private val captureRepository: CaptureRepository,
    private val expenseRepository: ExpenseRepository,
    private val fileStore: FileStore,
    private val ocrProcessor: CaptureOcrProcessor,
    private val openAiClient: OpenAiClient
) {
    /**
     * @throws OpenAiException si falla la transcripción o la extracción (lo decide [CaptureProcessor]).
     * @throws io.github.glfrancodev.gastos.processing.extraction.MalformedExtractionException si la
     *   respuesta no trae `items`.
     */
    suspend fun run(capture: Capture, config: ProcessingConfig, overwriteUserChanges: Boolean = false): StageOutcome =
        // La usuaria ya corrigió o borró gastos de esta captura: el automático no los toca (plan, sección 3),
        // así que no se paga OpenAI para descartar el resultado. Solo se cierra la captura, salvo en un
        // reproceso manual confirmado (overwriteUserChanges = true).
        if (capture.expensesModifiedByUser && !overwriteUserChanges) {
            complete(capture, emptyList(), overwriteUserChanges = false)
        } else {
            runStages(capture, config, overwriteUserChanges)
        }

    private suspend fun runStages(
        capture: Capture,
        config: ProcessingConfig,
        overwriteUserChanges: Boolean
    ): StageOutcome {
        val afterOcr =
            when (val ocr = runOcr(capture)) {
                is Step.Next -> ocr.capture
                is Step.Stop -> return ocr.outcome
            }
        val afterTranscription =
            when (val transcription = runTranscription(afterOcr, config)) {
                is Step.Next -> transcription.capture
                is Step.Stop -> return transcription.outcome
            }
        return extract(afterTranscription, config, overwriteUserChanges)
    }

    /** Resultado intermedio: seguir con la captura actualizada o cortar con un resultado. */
    private sealed interface Step {
        data class Next(val capture: Capture) : Step

        data class Stop(val outcome: StageOutcome) : Step
    }

    private suspend fun runOcr(capture: Capture): Step = when (val ocr = ocrProcessor.process(capture)) {
        is CaptureOcrOutcome.Completed -> Step.Next(ocr.capture)

        is CaptureOcrOutcome.Skipped ->
            when (ocr.reason) {
                OcrSkipReason.CAPTURE_DELETED, OcrSkipReason.NOT_PROCESSING -> Step.Stop(StageOutcome.Gone)
                else -> Step.Next(ocr.capture ?: capture)
            }

        is CaptureOcrOutcome.Failed ->
            when {
                ocr.error.retryable -> Step.Stop(StageOutcome.Failed(ocr.error.code, retryable = true))
                capture.audioFile != null -> Step.Next(capture)
                else -> Step.Stop(StageOutcome.Failed(ocr.error.code, retryable = false))
            }
    }

    private suspend fun runTranscription(capture: Capture, config: ProcessingConfig): Step {
        val audioName = capture.audioFile
        if (audioName == null || capture.transcriptText != null) return Step.Next(capture)
        val audio = resolveAudioOrNull(audioName) ?: return withoutAudio(capture, AUDIO_FILE_MISSING)
        return transcribe(capture, audio, config)
    }

    private suspend fun transcribe(capture: Capture, audio: File, config: ProcessingConfig): Step {
        val text =
            try {
                val request = TranscriptionRequest.withLanguageHint(audio, config.ai.transcriptionModel)
                openAiClient.transcribe(request).text.trim()
            } catch (e: OpenAiException.AudioFileUnreadable) {
                return withoutAudio(capture, e.code)
            }
        // La transcripción ya se pagó: se guarda aunque el trabajo se esté cancelando, y recién después se
        // atiende la cancelación (antes de empezar la extracción).
        val saved = withContext(NonCancellable) { captureRepository.saveTranscript(capture.id, text) }
        currentCoroutineContext().ensureActive()
        return if (saved == null) Step.Stop(StageOutcome.Gone) else Step.Next(saved)
    }

    /** El audio no se puede usar: se sigue con el comprobante si hay; si no, la captura falla. */
    private fun withoutAudio(capture: Capture, code: String): Step = if (ExtractionPrompt.receiptText(capture) !=
        null
    ) {
        Step.Next(capture)
    } else {
        Step.Stop(StageOutcome.Failed(code, retryable = false))
    }

    private fun resolveAudioOrNull(name: String): File? {
        if (!FileNames.isValid(name)) return null
        val file =
            try {
                fileStore.resolve(FileKind.AUDIO, name)
            } catch (_: IllegalArgumentException) {
                return null
            }
        return file.takeIf { it.isFile }
    }

    private suspend fun extract(
        capture: Capture,
        config: ProcessingConfig,
        overwriteUserChanges: Boolean
    ): StageOutcome {
        val drafts =
            if (ExtractionPrompt.hasContent(capture)) {
                val request =
                    ExtractionPrompt.request(
                        capture = capture,
                        categories = config.categories,
                        model = config.ai.extractionModel,
                        reasoningEffort = config.ai.reasoningEffort
                    )
                ExtractionRules.assemble(openAiClient.extract(request).output, capture, config.categories).drafts
            } else {
                emptyList()
            }
        return complete(capture, drafts, overwriteUserChanges)
    }

    /** Guarda los gastos y cierra la captura; si la extracción ya se pagó, aunque el trabajo se cancele. */
    private suspend fun complete(
        capture: Capture,
        drafts: List<ExpenseDraft>,
        overwriteUserChanges: Boolean
    ): StageOutcome = when (
        withContext(NonCancellable) {
            expenseRepository.completeWithExpenses(capture.id, drafts, overwriteUserChanges)
        }
    ) {
        is CompleteWithExpensesResult.Saved, is CompleteWithExpensesResult.SkippedUserModified ->
            StageOutcome.Completed

        is CompleteWithExpensesResult.NotProcessing, CompleteWithExpensesResult.Deleted -> StageOutcome.Gone
    }

    companion object {
        /** El archivo de audio de la captura no existe o su nombre no es válido. */
        const val AUDIO_FILE_MISSING = "audio_file_missing"
    }
}
