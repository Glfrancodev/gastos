package io.github.glfrancodev.gastos.processing.openai

import kotlin.time.Duration

/**
 * Errores tipados del [OpenAiClient]. El cliente no reintenta solo: el worker mira [retryable]
 * (y, en [RateLimited], [RateLimited.retryAfter]) para decidir si vuelve a intentar y con qué espera.
 *
 * Los mensajes nunca incluyen la API key ni el contenido de los pedidos. Los textos que vienen de
 * OpenAI ([BadRequest.apiMessage], [ModelRefusal.reason]) son para mostrar en pantalla (por ejemplo
 * en "Probar conexión") y no se escriben en logs.
 */
sealed class OpenAiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** `true` si tiene sentido volver a intentar más tarde con el mismo pedido. */
    abstract val retryable: Boolean

    /** Código corto y estable, sin datos personales, para guardar como último error de la captura. */
    abstract val code: String

    /** No hay API key cargada. No se hizo ninguna llamada. */
    class MissingApiKey : OpenAiException("Falta la API key") {
        override val retryable = false
        override val code = "missing_api_key"
    }

    /** La key tiene espacios, saltos de línea u otros caracteres que no van en un encabezado. Nunca incluye la key. */
    class InvalidApiKeyFormat : OpenAiException("La API key tiene caracteres no válidos") {
        override val retryable = false
        override val code = "invalid_api_key_format"
    }

    /** 401 o 403: la key es inválida, fue revocada o no tiene permisos. */
    class Unauthorized(val httpStatus: Int) : OpenAiException("API key rechazada (HTTP $httpStatus)") {
        override val retryable = false
        override val code = "unauthorized"
    }

    /**
     * 429 por cuota: `type` `insufficient_quota` o `code` `insufficient_quota`, `credit_balance_exhausted`
     * o alguno de los topes de gasto o uso (organización, proyecto, API key). Esperar no lo arregla.
     */
    class QuotaExceeded : OpenAiException("Sin cuota o crédito en la cuenta de OpenAI") {
        override val retryable = false
        override val code = "insufficient_quota"
    }

    /** 429 por límite de velocidad. [retryAfter] sale del encabezado `Retry-After` si vino. */
    class RateLimited(val retryAfter: Duration?) : OpenAiException("Límite de velocidad de OpenAI") {
        override val retryable = true
        override val code = "rate_limited"
    }

    /** 5xx de OpenAI. */
    class Server(val httpStatus: Int) : OpenAiException("Error del servidor de OpenAI (HTTP $httpStatus)") {
        override val retryable = true
        override val code = "server_error"
    }

    /** Otro 4xx, sin 401, 403 ni 429 (modelo inexistente, parámetro inválido, archivo demasiado grande…). */
    class BadRequest(val httpStatus: Int, val apiMessage: String?) :
        OpenAiException("Pedido rechazado por OpenAI (HTTP $httpStatus)") {
        override val retryable = false
        override val code = "bad_request"
    }

    /** Se acabó el tiempo de la llamada. */
    class Timeout(cause: Throwable?) : OpenAiException("Se acabó el tiempo de espera", cause) {
        override val retryable = true
        override val code = "timeout"
    }

    /** Sin red, DNS o conexión cortada. */
    class Network(cause: Throwable?) : OpenAiException("Sin conexión con OpenAI", cause) {
        override val retryable = true
        override val code = "network"
    }

    /** La respuesta llegó bien, pero el texto de salida no es un objeto JSON válido. */
    class InvalidJson(cause: Throwable? = null) : OpenAiException("La salida de la IA no es un JSON válido", cause) {
        override val retryable = true
        override val code = "invalid_json"
    }

    /** La respuesta no tiene la forma documentada (faltan campos, estado desconocido, cuerpo vacío). */
    class UnexpectedResponse(detail: String, cause: Throwable? = null) :
        OpenAiException("Respuesta inesperada de OpenAI: $detail", cause) {
        override val retryable = false
        override val code = "unexpected_response"
    }

    /**
     * `status: "failed"` en una respuesta 200: falla del lado de OpenAI. Es reintentable, pero el worker
     * tiene que poner un tope de intentos (`attempts`), porque una falla persistente no se arregla sola.
     */
    class ResponseFailed(val errorCode: String?) : OpenAiException("OpenAI no pudo completar la respuesta") {
        override val retryable = true
        override val code = "response_failed"
    }

    /** El modelo se negó a responder (`refusal`). Con el mismo texto va a volver a negarse. */
    class ModelRefusal(val reason: String) : OpenAiException("El modelo se negó a responder") {
        override val retryable = false
        override val code = "refusal"
    }

    /** `status: "incomplete"` (por ejemplo `max_output_tokens`). */
    class Incomplete(val reason: String?) : OpenAiException("Respuesta incompleta (${reason ?: "sin motivo"})") {
        override val retryable = false
        override val code = "incomplete"
    }

    /** El archivo de audio no existe o no se puede leer. */
    class AudioFileUnreadable(cause: Throwable? = null) : OpenAiException("No se pudo leer el audio", cause) {
        override val retryable = false
        override val code = "audio_unreadable"
    }
}
