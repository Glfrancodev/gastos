package io.github.glfrancodev.gastos.processing.openai

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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

    // Un solo OkHttpClient para toda la clase; se cierra en tearDown.
    private val http = OkHttpClient()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }

    private fun client(timeouts: OpenAiTimeouts = OpenAiTimeouts(), clock: Clock = Clock.systemUTC()) =
        HttpOpenAiClient(
            apiKeyProvider = { apiKey },
            baseUrl = server.url("/").toString().trimEnd('/'),
            httpClient = http,
            timeouts = timeouts,
            clock = clock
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

        val text = client().transcribe(TranscriptionRequest(audio, "gpt-4o-mini-transcribe")).text

        assertThat(text).isEqualTo("gasté diez bolivianos")
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.url.encodedPath).isEqualTo("/v1/audio/transcriptions")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer sk-test")
        assertThat(request.headers["Content-Type"]!!).contains("multipart/form-data")
        val body = request.body!!.utf8()
        assertThat(body).contains("name=\"model\"\r\n\r\ngpt-4o-mini-transcribe")
        assertThat(body).contains("name=\"language\"\r\n\r\nes")
        assertThat(body).contains("name=\"response_format\"\r\n\r\njson")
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

        assertThat(result.output["total"]!!.jsonPrimitive.int).isEqualTo(10)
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
        server.enqueue(json(429, "no es json", "Retry-After" to "pronto"))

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

    // --- Revisión cruzada ---

    @Test
    fun `429 with a spend limit code is a quota error even if type is present`() = runTest {
        val codes =
            listOf(
                "insufficient_quota",
                "credit_balance_exhausted",
                "organization_spend_limit_exceeded",
                "project_spend_limit_exceeded",
                "api_key_spend_limit_exceeded",
                "organization_usage_limit_exceeded"
            )
        for (code in codes) {
            server.enqueue(json(429, """{"error":{"message":"x","type":"billing_error","code":"$code"}}"""))

            val error = extractError()

            assertThat(error).isInstanceOf(OpenAiException.QuotaExceeded::class)
            assertThat(error.retryable).isFalse()
        }
    }

    @Test
    fun `429 with insufficient_quota type wins over an unrelated code`() = runTest {
        server.enqueue(json(429, """{"error":{"type":"insufficient_quota","code":"other"}}"""))
        server.enqueue(json(429, """{"error":{"type":"rate_limit_error","code":"slow_down"}}"""))

        assertThat(extractError()).isInstanceOf(OpenAiException.QuotaExceeded::class)
        assertThat(extractError()).isInstanceOf(OpenAiException.RateLimited::class)
    }

    @Test
    fun `Retry-After as an http date is relative to the clock and never negative`() = runTest {
        val clock = Clock.fixed(Instant.parse("2026-10-21T07:28:00Z"), ZoneOffset.UTC)
        server.enqueue(json(429, "{}", "Retry-After" to "Wed, 21 Oct 2026 07:28:30 GMT"))
        server.enqueue(json(429, "{}", "Retry-After" to "Wed, 21 Oct 2026 07:00:00 GMT"))
        server.enqueue(json(429, "{}", "Retry-After" to "-5"))

        val waits =
            List(3) {
                try {
                    client(clock = clock).extract(extraction())
                    null
                } catch (e: OpenAiException.RateLimited) {
                    e.retryAfter
                }
            }

        assertThat(waits).isEqualTo(listOf(30.seconds, 0.seconds, 0.seconds))
    }

    @Test
    fun `status outside 4xx and 5xx is an unexpected response`() = runTest {
        server.enqueue(MockResponse.Builder().code(304).build())

        assertThat(extractError()).isInstanceOf(OpenAiException.UnexpectedResponse::class)
    }

    @Test
    fun `api key is trimmed before it is sent`() = runTest {
        apiKey = "  sk-test\n"
        server.enqueue(json(200, message(outputText("{}"))))

        client().extract(extraction())

        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer sk-test")
    }

    @Test
    fun `api key with invalid characters is rejected without calling or leaking it`() = runTest {
        for (bad in listOf("sk-te st", "sk-te\nst", "sk-test\u00A0x", "sk-tést", "   ", "")) {
            apiKey = bad

            val error = extractError()

            assertThat(error.retryable).isFalse()
            assertThat(error.message!!.contains("sk-te")).isFalse()
            if (bad.isBlank()) {
                assertThat(error).isInstanceOf(OpenAiException.MissingApiKey::class)
            } else {
                assertThat(error).isInstanceOf(OpenAiException.InvalidApiKeyFormat::class)
            }
        }
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `several output_text parts are joined before parsing`() = runTest {
        server.enqueue(json(200, message(outputText("""{"total":"""), outputText("42}"))))

        val result = client().extract(extraction())

        assertThat(result.output["total"]!!.jsonPrimitive.int).isEqualTo(42)
    }

    @Test
    fun `usage is exposed for responses and transcriptions`() = runTest {
        val usage =
            """"usage":{"input_tokens":120,"input_tokens_details":{"cached_tokens":20},""" +
                """"output_tokens":80,"output_tokens_details":{"reasoning_tokens":50},"total_tokens":200}"""
        server.enqueue(json(200, message(outputText("{}")).dropLast(1) + ",$usage}"))
        server.enqueue(json(200, message(outputText("{}"))))
        server.enqueue(
            json(200, """{"text":"hola","usage":{"type":"tokens","input_tokens":30,"output_tokens":7}}""")
        )
        server.enqueue(json(200, """{"text":"hola","usage":{"type":"duration","seconds":12}}"""))
        val audio = tmp.newFile("b.m4a")

        assertThat(client().extract(extraction()).usage).isEqualTo(TokenUsage(120, 80, 50, 20))
        assertThat(client().extract(extraction()).usage).isNull()
        val request = TranscriptionRequest(audio, "m")
        assertThat(client().transcribe(request).usage).isEqualTo(TokenUsage(30, 7))
        assertThat(client().transcribe(request).usage).isNull()
    }

    @Test
    fun `language is omitted when null`() = runTest {
        server.enqueue(json(200, """{"text":"x"}"""))
        val audio = tmp.newFile("c.m4a")

        client().transcribe(TranscriptionRequest(audio, "gpt-transcribe", language = null))

        assertThat(server.takeRequest().body!!.utf8().contains("name=\"language\"")).isFalse()
    }

    @Test
    fun `languages are sent as repeated languages array fields without language`() = runTest {
        server.enqueue(json(200, """{"text":"x"}"""))
        val audio = tmp.newFile("d.m4a")

        client().transcribe(
            TranscriptionRequest(audio, "gpt-transcribe", language = null, languages = listOf("es", "en"))
        )

        val body = server.takeRequest().body!!.utf8()
        assertThat(body).contains("name=\"languages[]\"\r\n\r\nes")
        assertThat(body).contains("name=\"languages[]\"\r\n\r\nen")
        assertThat(body.contains("name=\"language\"")).isFalse()
    }

    @Test
    fun `language hint uses languages for gpt-transcribe and language for older models`() {
        val audio = tmp.newFile("e.m4a")

        val modern = TranscriptionRequest.withLanguageHint(audio, "gpt-transcribe")
        val legacy = TranscriptionRequest.withLanguageHint(audio, "gpt-4o-mini-transcribe")

        assertThat(modern.language).isNull()
        assertThat(modern.languages).isEqualTo(listOf("es"))
        assertThat(legacy.language).isEqualTo("es")
        assertThat(legacy.languages).isEqualTo(emptyList<String>())
    }

    @Test
    fun `language and languages together are rejected`() {
        val audio = tmp.newFile("f.m4a")

        val error = runCatching { TranscriptionRequest(audio, "m", language = "es", languages = listOf("es")) }
            .exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(IllegalArgumentException::class)
    }

    @Test
    fun `call timeout before the headers is a timeout`() = runTest {
        server.enqueue(MockResponse.Builder().headersDelay(5, TimeUnit.SECONDS).build())

        val error = runCatching { client(OpenAiTimeouts(extractionCall = 300.milliseconds)).extract(extraction()) }
            .exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(OpenAiException.Timeout::class)
    }

    @Test
    fun `call timeout while reading the body is a timeout and not a network error`() = runTest {
        server.enqueue(json(200, "{}").newBuilder().bodyDelay(5, TimeUnit.SECONDS).build())

        val error = runCatching { client(OpenAiTimeouts(extractionCall = 500.milliseconds)).extract(extraction()) }
            .exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(OpenAiException.Timeout::class)
    }

    @Test
    fun `cancelling the coroutine cancels the call in flight`() = runTest {
        server.enqueue(MockResponse.Builder().headersDelay(10, TimeUnit.SECONDS).build())
        val deferred = async(Dispatchers.Default) { client().extract(extraction()) }
        server.takeRequest()
        check(http.dispatcher.runningCallsCount() == 1)

        deferred.cancel()

        assertThat(
            runCatching {
                deferred.await()
            }.exceptionOrNull()
        ).isNotNull().isInstanceOf(CancellationException::class)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (http.dispatcher.runningCallsCount() > 0 && System.nanoTime() < deadline) Thread.sleep(20)
        assertThat(http.dispatcher.runningCallsCount()).isEqualTo(0)
    }
}
