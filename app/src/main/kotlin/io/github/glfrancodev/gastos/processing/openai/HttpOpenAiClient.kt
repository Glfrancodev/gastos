package io.github.glfrancodev.gastos.processing.openai

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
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
 *
 * @param apiKeyProvider devuelve la API key en el momento de cada llamada (la guarda otra tarea,
 * cifrada); `null` o vacía lanza [OpenAiException.MissingApiKey]. La key solo va en el encabezado
 * `Authorization` y nunca se escribe en logs ni en mensajes de error.
 * @param baseUrl raíz de la API; se cambia solo en tests.
 */
class HttpOpenAiClient(
    private val apiKeyProvider: () -> String?,
    private val baseUrl: String = DEFAULT_BASE_URL,
    httpClient: OkHttpClient = OkHttpClient(),
    private val timeouts: OpenAiTimeouts = OpenAiTimeouts()
) : OpenAiClient {
    private val http: OkHttpClient =
        httpClient.newBuilder()
            .connectTimeout(timeouts.connect.toJavaDuration())
            .writeTimeout(timeouts.write.toJavaDuration())
            .readTimeout(timeouts.read.toJavaDuration())
            .build()

    override suspend fun transcribe(request: TranscriptionRequest): String {
        val audio = request.audio
        if (!audio.isFile || !audio.canRead()) throw OpenAiException.AudioFileUnreadable()
        val body =
            MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", request.model)
                .addFormDataPart("language", request.language)
                .addFormDataPart("response_format", "json")
                .addFormDataPart("file", audio.name, audio.asRequestBody(audioMediaType(audio)))
                .build()
        val json = post("v1/audio/transcriptions", body, timeouts.transcriptionCall)
        return json.string("text") ?: throw OpenAiException.UnexpectedResponse("transcripción sin texto")
    }

    override suspend fun extract(request: ExtractionRequest): JsonObject {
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
        return parseOutput(response)
    }

    private suspend fun post(path: String, body: RequestBody, callTimeout: Duration): JsonObject {
        val raw = send(path, body, callTimeout, requireApiKey())
        if (raw.code !in HTTP_OK_RANGE) throw errorFor(raw)
        return parseObject(raw.body) ?: throw OpenAiException.UnexpectedResponse("cuerpo que no es un objeto JSON")
    }

    private fun requireApiKey(): String =
        apiKeyProvider()?.takeIf { it.isNotBlank() } ?: throw OpenAiException.MissingApiKey()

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
        } catch (e: InterruptedIOException) {
            throw OpenAiException.Timeout(e)
        } catch (e: IOException) {
            throw OpenAiException.Network(e)
        }
    }

    private fun errorFor(raw: RawResponse): OpenAiException {
        val error = parseObject(raw.body)?.get("error") as? JsonObject
        val code = error.string("code") ?: error.string("type")
        return when (raw.code) {
            HTTP_UNAUTHORIZED, HTTP_FORBIDDEN -> OpenAiException.Unauthorized(raw.code)

            HTTP_TOO_MANY_REQUESTS ->
                if (code == "insufficient_quota") {
                    OpenAiException.QuotaExceeded()
                } else {
                    OpenAiException.RateLimited(raw.retryAfterSeconds?.seconds)
                }

            in HTTP_SERVER_ERRORS -> OpenAiException.Server(raw.code)

            else -> OpenAiException.BadRequest(raw.code, error.string("message"))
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

    private fun parseObject(text: String): JsonObject? = try {
        JSON.parseToJsonElement(text) as? JsonObject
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

    private class RawResponse(val code: Int, val retryAfterSeconds: Long?, val body: String)

    /** Espera la respuesta leyendo el cuerpo en el hilo de OkHttp; cancelar la corrutina cancela la llamada. */
    private suspend fun Call.await(): RawResponse = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            val retryAfter = it.header("Retry-After")?.trim()?.toLongOrNull()?.coerceAtLeast(0)
                            continuation.resume(RawResponse(it.code, retryAfter, it.body.string()))
                        } catch (e: IOException) {
                            continuation.resumeWithException(e)
                        }
                    }
                }
            }
        )
    }

    private fun JsonObject?.string(key: String): String? = (this?.get(key) as? JsonPrimitive)?.takeIf {
        it.isString
    }?.content

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com"
        private val JSON_MEDIA_TYPE = "application/json".toMediaType()
        private val JSON = Json
        private val HTTP_OK_RANGE = 200..299
        private val HTTP_SERVER_ERRORS = 500..599
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
