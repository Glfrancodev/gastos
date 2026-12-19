package io.github.glfrancodev.gastos.processing.openai

import java.io.File
import kotlinx.serialization.json.JsonObject

/**
 * Cliente de OpenAI para el procesamiento (F4). A OpenAI solo van texto y audio, nunca la imagen
 * (ADR 0003). Sin dependencias de Android: el arnés de evaluación (JVM) puede reusarlo.
 *
 * Las funciones lanzan [OpenAiException] y no reintentan: el backoff es del worker.
 */
interface OpenAiClient {
    /**
     * Transcribe el audio con `POST /v1/audio/transcriptions` y devuelve el texto (y el uso, si la API lo informa).
     *
     * @throws OpenAiException si falla la llamada o la respuesta no es la esperada.
     */
    suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult

    /**
     * Extrae datos estructurados con `POST /v1/responses` (salida `json_schema` estricta) y
     * devuelve el objeto JSON de salida y el uso de tokens.
     *
     * @throws OpenAiException si falla la llamada o la salida no es un objeto JSON.
     */
    suspend fun extract(request: ExtractionRequest): ExtractionResult
}

/**
 * Pedido de transcripción.
 *
 * @property audio archivo a subir (`.m4a` de la grabación).
 * @property model modelo de transcripción, configurable. Ojo: según la página de deprecaciones de
 * OpenAI, `gpt-4o-mini-transcribe`, `gpt-4o-transcribe` y `whisper-1` se retiran el 2027-02-26 y los
 * reemplaza `gpt-transcribe`.
 * @property language código ISO-639-1 que se le da como pista al modelo; `null` no envía el campo.
 * Los modelos viejos (`gpt-4o-mini-transcribe`, `whisper-1`) usan este campo.
 * @property languages lista de códigos ISO-639-1 posibles; se envía como `languages[]`, una vez por idioma
 * (la guía de voz a texto de OpenAI lo documenta así). Lo usa `gpt-transcribe`, que no acepta `language`:
 * la API pide no mandar los dos, y por eso el pedido falla al crearse si vienen ambos.
 * Para no equivocarse de campo según el modelo, usar [TranscriptionRequest.withLanguageHint].
 */
data class TranscriptionRequest(
    val audio: File,
    val model: String,
    val language: String? = "es",
    val languages: List<String> = emptyList()
) {
    init {
        require(language == null || languages.isEmpty()) { "No se mandan `language` y `languages` a la vez" }
    }

    companion object {
        /**
         * Pedido con la pista de idioma en el campo que acepta el modelo: `languages` para `gpt-transcribe`
         * y `language` para el resto.
         */
        fun withLanguageHint(audio: File, model: String, isoLanguage: String = "es"): TranscriptionRequest =
            if (model.startsWith(LANGUAGES_MODEL_PREFIX)) {
                TranscriptionRequest(audio, model, language = null, languages = listOf(isoLanguage))
            } else {
                TranscriptionRequest(audio, model, language = isoLanguage)
            }

        private const val LANGUAGES_MODEL_PREFIX = "gpt-transcribe"
    }
}

/** Tokens consumidos por una llamada, para estimar el costo (ADR 0006). */
data class TokenUsage(
    val inputTokens: Int,
    val outputTokens: Int,
    val reasoningTokens: Int = 0,
    val cachedInputTokens: Int = 0
)

/** Texto transcripto; [usage] es `null` si la API no informó tokens (por ejemplo, uso por duración). */
data class TranscriptionResult(val text: String, val usage: TokenUsage? = null)

/** Objeto JSON de salida de la extracción; [usage] es `null` si la respuesta no trajo `usage`. */
data class ExtractionResult(val output: JsonObject, val usage: TokenUsage? = null)

/**
 * Pedido de extracción. El esquema concreto lo define quien lo usa (F4, tarea 6).
 *
 * @property instructions instrucciones del sistema.
 * @property input texto a analizar (texto de pantalla u OCR más transcripción).
 * @property schemaName nombre del esquema (letras, números, `_` o `-`).
 * @property schema esquema JSON; con `strict: true` tiene que declarar `additionalProperties: false`
 * y todas las propiedades en `required`.
 * @property reasoningEffort `reasoning.effort` (por ejemplo `low`); `null` no envía el campo. Qué
 * valores acepta depende del modelo.
 * @property maxOutputTokens tope de tokens generados (incluye razonamiento); `null` no envía el campo.
 */
data class ExtractionRequest(
    val model: String,
    val instructions: String,
    val input: String,
    val schemaName: String,
    val schema: JsonObject,
    val reasoningEffort: String? = null,
    val maxOutputTokens: Int? = null
)
