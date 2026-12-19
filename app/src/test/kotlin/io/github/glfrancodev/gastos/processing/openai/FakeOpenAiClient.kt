package io.github.glfrancodev.gastos.processing.openai

import kotlinx.serialization.json.JsonObject

/**
 * [OpenAiClient] falso para los tests del worker y de las reglas de extracción.
 *
 * Cada respuesta programada se usa una vez, en orden; si la cola se vacía se repite la última.
 * Una respuesta puede ser un valor (`usage = null` por defecto) o un [OpenAiException].
 * Todas las llamadas quedan registradas en [transcriptionCalls] y [extractionCalls].
 */
class FakeOpenAiClient : OpenAiClient {
    val transcriptionCalls = mutableListOf<TranscriptionRequest>()
    val extractionCalls = mutableListOf<ExtractionRequest>()

    private val transcriptions = ArrayDeque<Result<TranscriptionResult>>()
    private val extractions = ArrayDeque<Result<ExtractionResult>>()
    private var lastTranscription: Result<TranscriptionResult>? = null
    private var lastExtraction: Result<ExtractionResult>? = null

    fun enqueueTranscription(text: String, usage: TokenUsage? = null) {
        transcriptions += Result.success(TranscriptionResult(text, usage))
    }

    fun enqueueTranscriptionFailure(error: OpenAiException) {
        transcriptions += Result.failure(error)
    }

    fun enqueueExtraction(output: JsonObject, usage: TokenUsage? = null) {
        extractions += Result.success(ExtractionResult(output, usage))
    }

    fun enqueueExtractionFailure(error: OpenAiException) {
        extractions += Result.failure(error)
    }

    override suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult {
        transcriptionCalls += request
        val result = transcriptions.removeFirstOrNull() ?: lastTranscription
        check(result != null) { "FakeOpenAiClient: no hay transcripción programada" }
        lastTranscription = result
        return result.getOrThrow()
    }

    override suspend fun extract(request: ExtractionRequest): ExtractionResult {
        extractionCalls += request
        val result = extractions.removeFirstOrNull() ?: lastExtraction
        check(result != null) { "FakeOpenAiClient: no hay extracción programada" }
        lastExtraction = result
        return result.getOrThrow()
    }
}
