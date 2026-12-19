package io.github.glfrancodev.gastos.processing.openai

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HttpOpenAiClientTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private var apiKey: String? = "sk-test"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun client(timeouts: OpenAiTimeouts = OpenAiTimeouts()) = HttpOpenAiClient(
        apiKeyProvider = { apiKey },
        baseUrl = server.url("/").toString().trimEnd('/'),
        httpClient = OkHttpClient(),
        timeouts = timeouts
    )

    private val schema =
        Json.parseToJsonElement(
            """{"type":"object","properties":{"total":{"type":"integer"}},""" +
                """"required":["total"],"additionalProperties":false}"""
        ).jsonObject

    private fun extraction(effort: String? = "low") = ExtractionRequest(
        model = "gpt-test",
        instructions = "Extraé los gastos",
        input = "Total 10",
        schemaName = "expenses",
        schema = schema,
        reasoningEffort = effort,
        maxOutputTokens = 500
    )

    private fun json(code: Int, body: String, vararg headers: Pair<String, String>) =
        MockResponse.Builder().code(code).body(body).apply { headers.forEach { (k, v) -> addHeader(k, v) } }
            .addHeader("Content-Type", "application/json").build()

    private fun message(vararg contents: String) =
        """{"status":"completed","incomplete_details":null,"output":[{"type":"reasoning","summary":[]},{"type":"message","role":"assistant","content":[${contents.joinToString(
            ","
        )}]}]}"""

    private fun outputText(text: String) = """{"type":"output_text","text":${JsonPrimitive(text)}}"""

    private suspend fun extractError(): OpenAiException {
        try {
            client().extract(extraction())
        } catch (e: OpenAiException) {
            return e
        }
        error("se esperaba un OpenAiException")
    }

    @Test
    fun `transcribe sends authorized multipart and returns text`() = runTest {
        server.enqueue(json(200, """{"text":"gasté diez bolivianos","usage":{"type":"tokens"}}"""))
        val audio = tmp.newFile("a.m4a").apply { writeText("audio-falso") }

        val text = client().transcribe(TranscriptionRequest(audio, "gpt-4o-mini-transcribe"))

        assertThat(text).isEqualTo("gasté diez bolivianos")
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.url.encodedPath).isEqualTo("/v1/audio/transcriptions")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer sk-test")
        assertThat(request.headers["Content-Type"]!!).contains("multipart/form-data")
        val body = request.body!!.utf8()
        assertThat(body).contains("name=\"model\"\r\n\r\ngpt-4o-mini-transcribe")
        assertThat(body).contains("name=\"language\"\r\n\r\nes")
        assertThat(body).contains("name=\"file\"; filename=\"a.m4a\"")
        assertThat(body).contains("Content-Type: audio/mp4")
        assertThat(body).contains("audio-falso")
    }

    @Test
    fun `transcribe without text is an unexpected response`() = runTest {
        server.enqueue(json(200, """{"usage":{}}"""))
        val audio = tmp.newFile("a.m4a")

        val error = runCatching { client().transcribe(TranscriptionRequest(audio, "m")) }.exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(OpenAiException.UnexpectedResponse::class)
    }

    @Test
    fun `transcribe with missing file fails before calling`() = runTest {
        val error =
            runCatching { client().transcribe(TranscriptionRequest(tmp.root.resolve("no.m4a"), "m")) }
                .exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(OpenAiException.AudioFileUnreadable::class)
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `extract sends strict json schema and reasoning effort`() = runTest {
        server.enqueue(json(200, message(outputText("""{"total":10}"""))))

        val result = client().extract(extraction())

        assertThat(result["total"]!!.jsonPrimitive.int).isEqualTo(10)
        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v1/responses")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer sk-test")
        assertThat(request.headers["Content-Type"]!!).contains("application/json")
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertThat(body["model"]!!.jsonPrimitive.content).isEqualTo("gpt-test")
        assertThat(body["instructions"]!!.jsonPrimitive.content).isEqualTo("Extraé los gastos")
        assertThat(body["input"]!!.jsonPrimitive.content).isEqualTo("Total 10")
        assertThat(body["store"]!!.jsonPrimitive.boolean).isFalse()
        assertThat(body["max_output_tokens"]!!.jsonPrimitive.int).isEqualTo(500)
        assertThat(body["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content).isEqualTo("low")
        val format = body["text"]!!.jsonObject["format"]!!.jsonObject
        assertThat(format["type"]!!.jsonPrimitive.content).isEqualTo("json_schema")
        assertThat(format["name"]!!.jsonPrimitive.content).isEqualTo("expenses")
        assertThat(format["strict"]!!.jsonPrimitive.boolean).isTrue()
        assertThat(format["schema"]).isEqualTo(schema)
    }

    @Test
    fun `extract omits reasoning and token limit when not configured`() = runTest {
        server.enqueue(json(200, message(outputText("{}"))))

        client().extract(extraction(effort = null).copy(maxOutputTokens = null))

        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertThat(body["reasoning"]).isNull()
        assertThat(body["max_output_tokens"]).isNull()
    }

    @Test
    fun `missing api key fails without calling`() = runTest {
        apiKey = null

        val error = extractError()

        assertThat(error).isInstanceOf(OpenAiException.MissingApiKey::class)
        assertThat(error.retryable).isFalse()
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `401 and 403 are not retryable`() = runTest {
        for (status in listOf(401, 403)) {
            server.enqueue(
                json(
                    status,
                    """{"error":{"message":"Incorrect API key","code":"invalid_api_key"}}"""
                )
            )

            val error = extractError()

            assertThat(error).isInstanceOf(OpenAiException.Unauthorized::class)
            assertThat((error as OpenAiException.Unauthorized).httpStatus).isEqualTo(status)
            assertThat(error.retryable).isFalse()
        }
    }

    @Test
    fun `429 reads Retry-After`() = runTest {
        server.enqueue(
            json(
                429,
                """{"error":{"message":"slow down","type":"requests","code":"rate_limit_exceeded"}}""",
                "Retry-After" to "7"
            )
        )

        val error = extractError()

        assertThat(error).isInstanceOf(OpenAiException.RateLimited::class)
        assertThat((error as OpenAiException.RateLimited).retryAfter).isEqualTo(7.seconds)
        assertThat(error.retryable).isTrue()
    }

    @Test
    fun `429 without Retry-After or with an invalid one has no wait`() = runTest {
        server.enqueue(json(429, """{"error":{"code":"rate_limit_exceeded"}}"""))
        server.enqueue(json(429, "no es json", "Retry-After" to "Wed, 21 Oct 2026 07:28:00 GMT"))

        repeat(2) {
            val error = extractError()

            assertThat(error).isInstanceOf(OpenAiException.RateLimited::class)
            assertThat((error as OpenAiException.RateLimited).retryAfter).isNull()
        }
    }

    @Test
    fun `429 insufficient_quota is not retryable`() = runTest {
        server.enqueue(
            json(
                429,
                """{"error":{"message":"You exceeded your quota","type":"insufficient_quota"}}""",
                "Retry-After" to "5"
            )
        )

        val error = extractError()

        assertThat(error).isInstanceOf(OpenAiException.QuotaExceeded::class)
        assertThat(error.retryable).isFalse()
    }

    @Test
    fun `5xx is retryable`() = runTest {
        server.enqueue(json(500, """{"error":{"message":"boom"}}"""))
        server.enqueue(json(503, "<html>bad gateway</html>"))

        for (status in listOf(500, 503)) {
            val error = extractError()

            assertThat(error).isInstanceOf(OpenAiException.Server::class)
            assertThat((error as OpenAiException.Server).httpStatus).isEqualTo(status)
            assertThat(error.retryable).isTrue()
        }
    }

    @Test
    fun `other 4xx is a bad request with the api message`() = runTest {
        server.enqueue(
            json(
                400,
                """{"error":{"message":"Unsupported value: 'none'","code":"unsupported_value"}}"""
            )
        )

        val error = extractError()

        assertThat(error).isInstanceOf(OpenAiException.BadRequest::class)
        assertThat((error as OpenAiException.BadRequest).apiMessage).isEqualTo("Unsupported value: 'none'")
        assertThat(error.retryable).isFalse()
    }

    @Test
    fun `read timeout is a retryable timeout`() = runTest {
        server.enqueue(MockResponse.Builder().headersDelay(5, TimeUnit.SECONDS).build())

        val error =
            try {
                client(OpenAiTimeouts(read = 200.milliseconds)).extract(extraction())
                null
            } catch (e: OpenAiException) {
                e
            }

        assertThat(error).isNotNull().isInstanceOf(OpenAiException.Timeout::class)
        assertThat(error!!.retryable).isTrue()
    }

    @Test
    fun `connection failure is a retryable network error`() = runTest {
        val client = client()
        server.close()

        val error = runCatching { client.extract(extraction()) }.exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(OpenAiException.Network::class)
        assertThat((error as OpenAiException).retryable).isTrue()
    }

    @Test
    fun `output that is not json is InvalidJson`() = runTest {
        server.enqueue(json(200, message(outputText("esto no es json"))))
        server.enqueue(json(200, message(outputText("[1,2]"))))

        repeat(2) {
            val error = extractError()

            assertThat(error).isInstanceOf(OpenAiException.InvalidJson::class)
            assertThat(error.retryable).isTrue()
        }
    }

    @Test
    fun `refusal is typed and not retryable`() = runTest {
        server.enqueue(json(200, message("""{"type":"refusal","refusal":"No puedo ayudar con eso"}""")))

        val error = extractError()

        assertThat(error).isInstanceOf(OpenAiException.ModelRefusal::class)
        assertThat((error as OpenAiException.ModelRefusal).reason).isEqualTo("No puedo ayudar con eso")
        assertThat(error.retryable).isFalse()
    }

    @Test
    fun `incomplete response carries the reason`() = runTest {
        server.enqueue(
            json(
                200,
                """{"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},"output":[]}"""
            )
        )

        val error = extractError()

        assertThat(error).isInstanceOf(OpenAiException.Incomplete::class)
        assertThat((error as OpenAiException.Incomplete).reason).isEqualTo("max_output_tokens")
    }

    @Test
    fun `failed status and unexpected shapes are typed`() = runTest {
        server.enqueue(
            json(200, """{"status":"failed","error":{"code":"server_error","message":"x"},"output":[]}""")
        )
        server.enqueue(json(200, """{"status":"completed","output":[{"type":"reasoning"}]}"""))
        server.enqueue(json(200, """{"status":"queued"}"""))
        server.enqueue(json(200, "no es json"))

        assertThat(extractError()).isInstanceOf(OpenAiException.ResponseFailed::class)
        repeat(3) { assertThat(extractError()).isInstanceOf(OpenAiException.UnexpectedResponse::class) }
    }

    @Test
    fun `api key never appears in error messages`() = runTest {
        server.enqueue(json(401, """{"error":{"message":"bad key sk-test"}}"""))

        val error = extractError()

        assertThat(error.message!!.contains("sk-test")).isFalse()
    }

    @Test
    fun `fake client returns programmed answers in order and records calls`() = runTest {
        val fake = FakeOpenAiClient()
        val output: JsonObject = buildJsonObject { put("total", 1) }
        fake.enqueueExtraction(listOf(Result.failure(OpenAiException.Server(500)), Result.success(output)))

        assertThat(runCatching { fake.extract(extraction()) }.exceptionOrNull())
            .isNotNull().isInstanceOf(OpenAiException.Server::class)
        assertThat(fake.extract(extraction())).isEqualTo(output)
        assertThat(fake.extractionCalls.size).isEqualTo(2)
    }
}
