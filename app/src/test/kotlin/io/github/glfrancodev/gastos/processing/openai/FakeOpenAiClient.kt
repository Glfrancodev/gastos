package io.github.glfrancodev.gastos.processing.openai

import kotlinx.serialization.json.JsonObject

/**
 * [OpenAiClient] falso para los tests del worker y de las reglas de extracción.
 *
 * Cada respuesta programada se usa una vez, en orden; si la cola se vacía se repite la última.
 * Una respuesta programada puede ser un valor o un [OpenAiException] (con `Result.failure`).
 * Todas las llamadas quedan registradas en [transcriptionCalls] y [extractionCalls].
 */
class FakeOpenAiClient : OpenAiClient {
    val transcriptionCalls = mutableListOf<TranscriptionRequest>()
    val extractionCalls = mutableListOf<ExtractionRequest>()

    private val transcriptions = ArrayDeque<Result<String>>()
    private val extractions = ArrayDeque<Result<JsonObject>>()
    private var lastTranscription: Result<String>? = null
    private var lastExtraction: Result<JsonObject>? = null

    fun enqueueTranscription(results: List<Result<String>>) = transcriptions.addAll(results)

    fun enqueueExtraction(results: List<Result<JsonObject>>) = extractions.addAll(results)

    override suspend fun transcribe(request: TranscriptionRequest): String {
        transcriptionCalls += request
        val result = transcriptions.removeFirstOrNull() ?: lastTranscription
        check(result != null) { "FakeOpenAiClient: no hay transcripción programada" }
        lastTranscription = result
        return result.getOrThrow()
    }

    override suspend fun extract(request: ExtractionRequest): JsonObject {
        extractionCalls += request
        val result = extractions.removeFirstOrNull() ?: lastExtraction
        check(result != null) { "FakeOpenAiClient: no hay extracción programada" }
        lastExtraction = result
        return result.getOrThrow()
    }
}
