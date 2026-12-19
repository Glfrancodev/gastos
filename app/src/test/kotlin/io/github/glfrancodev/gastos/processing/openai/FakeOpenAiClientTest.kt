package io.github.glfrancodev.gastos.processing.openai

import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

class FakeOpenAiClientTest {
    private val request =
        ExtractionRequest("m", "i", "x", "s", buildJsonObject { put("type", "object") })
    private val audio = TranscriptionRequest(File("a.m4a"), "m")

    @Test
    fun `answers in order, repeats the last one and defaults usage to null`() = runTest {
        val fake = FakeOpenAiClient()
        val first = buildJsonObject { put("n", 1) }
        val second = buildJsonObject { put("n", 2) }
        fake.enqueueExtraction(first)
        fake.enqueueExtraction(second, TokenUsage(10, 5))

        val results = List(3) { fake.extract(request) }

        assertThat(results.map { it.output }).isEqualTo(listOf<JsonObject>(first, second, second))
        assertThat(results[0].usage).isNull()
        assertThat(results[1].usage).isEqualTo(TokenUsage(10, 5))
        assertThat(fake.extractionCalls).hasSize(3)
    }

    @Test
    fun `programmed failures are thrown`() = runTest {
        val fake = FakeOpenAiClient()
        fake.enqueueTranscriptionFailure(OpenAiException.Server(500))
        fake.enqueueTranscription("hola")

        val error = runCatching { fake.transcribe(audio) }.exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(OpenAiException.Server::class)
        assertThat(fake.transcribe(audio).text).isEqualTo("hola")
        assertThat(fake.transcriptionCalls).hasSize(2)
    }

    @Test
    fun `without programmed answers it fails loudly`() = runTest {
        val error = runCatching { FakeOpenAiClient().extract(request) }.exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(IllegalStateException::class)
    }
}
