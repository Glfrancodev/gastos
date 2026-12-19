package io.github.glfrancodev.gastos.processing.openai

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.time.Clock
import java.time.Duration as JavaDuration
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Tiempos de espera del cliente. La transcripción sube hasta 30 s de audio (unos 250 KB a 64 kbps)
 * y la extracción puede tardar si el modelo razona, por eso las lecturas son generosas.
 */
data class OpenAiTimeouts(
    val connect: Duration = 15.seconds,
    val write: Duration = 60.seconds,
    val read: Duration = 120.seconds,
    val transcriptionCall: Duration = 120.seconds,
    val extractionCall: Duration = 120.seconds
)

/**
 * [OpenAiClient] sobre OkHttp y kotlinx.serialization (ninguna de las dos depende de Android).
 * Solo lanza [OpenAiException] (más `CancellationException` si se cancela la corrutina).
 *
 * @param apiKeyProvider devuelve la API key en el momento de cada llamada (la guarda otra tarea,
 * cifrada; por eso es `suspend`); `null` o vacía lanza [OpenAiException.MissingApiKey] y una con
 * espacios, saltos de línea o caracteres fuera de ASCII imprimible, [OpenAiException.InvalidApiKeyFormat].
 * La key solo va en el encabezado `Authorization` y nunca se escribe en logs ni en mensajes de error.
 * @param baseUrl raíz de la API; se cambia solo en tests.
 * @param clock para calcular la espera de un `Retry-After` en formato fecha.
 */
class HttpOpenAiClient(
    private val apiKeyProvider: suspend () -> String?,
    private val baseUrl: String = DEFAULT_BASE_URL,
    httpClient: OkHttpClient = OkHttpClient(),
    private val timeouts: OpenAiTimeouts = OpenAiTimeouts(),
    private val clock: Clock = Clock.systemUTC()
) : OpenAiClient {
    private val http: OkHttpClient =
        httpClient.newBuilder()
            .connectTimeout(timeouts.connect.toJavaDuration())
            .writeTimeout(timeouts.write.toJavaDuration())
            .readTimeout(timeouts.read.toJavaDuration())
            .build()

    override suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult {
        val audio = request.audio
        val readable = withContext(Dispatchers.IO) { audio.isFile && audio.canRead() }
        if (!readable) throw OpenAiException.AudioFileUnreadable()
        val builder =
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", request.model)
                .addFormDataPart("response_format", "json")
        request.language?.let { builder.addFormDataPart("language", it) }
        request.languages.forEach { builder.addFormDataPart("languages[]", it) }
        val body = builder.addFormDataPart("file", audio.name, audio.asRequestBody(audioMediaType(audio))).build()
        val json = post("v1/audio/transcriptions", body, timeouts.transcriptionCall)
        val text = json.string("text") ?: throw OpenAiException.UnexpectedResponse("transcripción sin texto")
        return TranscriptionResult(text, parseUsage(json["usage"] as? JsonObject))
    }

    override suspend fun extract(request: ExtractionRequest): ExtractionResult {
        val payload =
            buildJsonObject {
                put("model", request.model)
                put("instructions", request.instructions)
                put("input", request.input)
                // No se pide a OpenAI que guarde la respuesta (datos personales).
                put("store", false)
                request.maxOutputTokens?.let { put("max_output_tokens", it) }
                request.reasoningEffort?.let { effort ->
                    putJsonObject("reasoning") { put("effort", effort) }
                }
                putJsonObject("text") {
                    putJsonObject("format") {
                        put("type", "json_schema")
                        put("name", request.schemaName)
                        put("strict", true)
                        put("schema", request.schema)
                    }
                }
            }
        val body = payload.toString().toRequestBody(JSON_MEDIA_TYPE)
        val response = post("v1/responses", body, timeouts.extractionCall)
        return ExtractionResult(parseOutput(response), parseUsage(response["usage"] as? JsonObject))
    }

    private suspend fun post(path: String, body: RequestBody, callTimeout: Duration): JsonObject {
        val raw = send(path, body, callTimeout, requireApiKey())
        if (raw.code !in HTTP_OK_RANGE) throw errorFor(raw)
        return parseObject(raw.body) ?: throw OpenAiException.UnexpectedResponse("cuerpo que no es un objeto JSON")
    }

    private suspend fun requireApiKey(): String {
        val key = apiKeyProvider()?.trim()?.takeIf { it.isNotEmpty() } ?: throw OpenAiException.MissingApiKey()
        if (!key.all { it.code in PRINTABLE_ASCII }) throw OpenAiException.InvalidApiKeyFormat()
        return key
    }

    private suspend fun send(path: String, body: RequestBody, callTimeout: Duration, apiKey: String): RawResponse {
        val request =
            Request.Builder()
                .url(baseUrl.toHttpUrl().newBuilder().addPathSegments(path).build())
                .header("Authorization", "Bearer $apiKey")
                .post(body)
                .build()
        val call = http.newCall(request)
        call.timeout().timeout(callTimeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        return try {
            call.await()
        } catch (e: FileNotFoundException) {
            throw OpenAiException.AudioFileUnreadable(e)
        } catch (e: IOException) {
            throw if (e.isTimeout()) OpenAiException.Timeout(e) else OpenAiException.Network(e)
        }
    }

    private fun IOException.isTimeout() =
        this is SocketTimeoutException || (this is InterruptedIOException && message == "timeout")

    private fun errorFor(raw: RawResponse): OpenAiException {
        val error = parseObject(raw.body)?.get("error") as? JsonObject
        return when (raw.code) {
            HTTP_UNAUTHORIZED, HTTP_FORBIDDEN -> OpenAiException.Unauthorized(raw.code)

            HTTP_TOO_MANY_REQUESTS ->
                if (error.string("type") == "insufficient_quota" || error.string("code") in QUOTA_CODES) {
                    OpenAiException.QuotaExceeded()
                } else {
                    OpenAiException.RateLimited(parseRetryAfter(raw.retryAfter))
                }

            in HTTP_SERVER_ERRORS -> OpenAiException.Server(raw.code)

            in HTTP_CLIENT_ERRORS -> OpenAiException.BadRequest(raw.code, error.string("message"))

            else -> OpenAiException.UnexpectedResponse("HTTP ${raw.code}")
        }
    }

    /** `Retry-After` puede ser segundos o una fecha RFC 1123; nunca devuelve una espera negativa. */
    private fun parseRetryAfter(value: String?): Duration? {
        val text = value?.trim().orEmpty()
        val seconds = text.toLongOrNull()
        if (seconds != null) return seconds.coerceAtLeast(0).seconds
        return try {
            val date = DateTimeFormatter.RFC_1123_DATE_TIME.parse(text, java.time.Instant::from)
            JavaDuration.between(clock.instant(), date).toKotlinDuration().coerceAtLeast(Duration.ZERO)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private fun parseOutput(response: JsonObject): JsonObject {
        checkStatus(response)
        val text = outputText(response)
        if (text.isBlank()) throw OpenAiException.UnexpectedResponse("sin texto de salida")
        return parseObject(text) ?: throw OpenAiException.InvalidJson()
    }

    private fun checkStatus(response: JsonObject) {
        val error =
            when (val status = response.string("status")) {
                "completed" -> null

                "incomplete" ->
                    OpenAiException.Incomplete((response["incomplete_details"] as? JsonObject).string("reason"))

                "failed" -> OpenAiException.ResponseFailed((response["error"] as? JsonObject).string("code"))

                else -> OpenAiException.UnexpectedResponse("estado '$status'")
            }
        if (error != null) throw error
    }

    /** Junta los `output_text` de los mensajes; si hay un `refusal`, lanza [OpenAiException.ModelRefusal]. */
    private fun outputText(response: JsonObject): String {
        val parts =
            (response["output"] as? JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
                .filter { it.string("type") == "message" }
                .flatMap { (it["content"] as? JsonArray).orEmpty() }
                .mapNotNull { it as? JsonObject }
        parts.firstOrNull { it.string("type") == "refusal" }?.let {
            throw OpenAiException.ModelRefusal(it.string("refusal").orEmpty())
        }
        return parts.filter { it.string("type") == "output_text" }
            .mapNotNull { it.string("text") }
            .joinToString("")
    }

    /**
     * Tokens de `usage`: `/v1/responses` trae `input_tokens_details.cached_tokens` y
     * `output_tokens_details.reasoning_tokens`; la transcripción por duración (`type: "duration"`)
     * no trae tokens y da `null`.
     */
    private fun parseUsage(usage: JsonObject?): TokenUsage? {
        val input = usage.int("input_tokens")
        val output = usage.int("output_tokens")
        if (input == null || output == null) return null
        return TokenUsage(
            inputTokens = input,
            outputTokens = output,
            reasoningTokens = (usage?.get("output_tokens_details") as? JsonObject).int("reasoning_tokens") ?: 0,
            cachedInputTokens = (usage?.get("input_tokens_details") as? JsonObject).int("cached_tokens") ?: 0
        )
    }

    private fun parseObject(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (_: SerializationException) {
        null
    }

    private fun audioMediaType(audio: File) = when (audio.extension.lowercase()) {
        "m4a", "mp4" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "webm" -> "audio/webm"
        else -> "application/octet-stream"
    }.toMediaType()

    private class RawResponse(val code: Int, val retryAfter: String?, val body: String)

    /**
     * Espera la respuesta leyendo el cuerpo en el hilo de OkHttp. La corrutina siempre termina:
     * cancelarla cancela la llamada, y cualquier falla al leer se reanuda como excepción.
     */
    private suspend fun Call.await(): RawResponse = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                // Se atrapa Exception y Error a propósito: la continuación nunca puede quedar sin reanudar.
                @Suppress("TooGenericExceptionCaught")
                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        if (continuation.isCancelled) return
                        try {
                            continuation.resume(RawResponse(it.code, it.header("Retry-After"), it.body.string()))
                        } catch (e: IOException) {
                            // Si la llamada se canceló y la corrutina no, fue el callTimeout leyendo el cuerpo.
                            val failure =
                                if (call.isCanceled()) {
                                    SocketTimeoutException("timeout").apply {
                                        initCause(e)
                                    }
                                } else {
                                    e
                                }
                            continuation.resumeWithException(failure)
                        } catch (e: Exception) {
                            continuation.resumeWithException(e)
                        } catch (e: Error) {
                            continuation.resumeWithException(e)
                            throw e
                        }
                    }
                }
            }
        )
    }

    private fun JsonObject?.string(key: String): String? = (this?.get(key) as? JsonPrimitive)?.takeIf {
        it.isString
    }?.content

    private fun JsonObject?.int(key: String): Int? = (this?.get(key) as? JsonPrimitive)?.intOrNull

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com"
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val HTTP_OK_RANGE = 200..299
        private val HTTP_CLIENT_ERRORS = 400..499
        private val HTTP_SERVER_ERRORS = 500..599
        private val PRINTABLE_ASCII = 0x21..0x7E
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_TOO_MANY_REQUESTS = 429

        /** `code` de un 429 que significa "sin cuota o tope de gasto", según la guía de errores de OpenAI. */
        private val QUOTA_CODES =
            setOf(
                "insufficient_quota",
                "credit_balance_exhausted",
                "organization_spend_limit_exceeded",
                "project_spend_limit_exceeded",
                "api_key_spend_limit_exceeded",
                "organization_usage_limit_exceeded"
            )
    }
}
