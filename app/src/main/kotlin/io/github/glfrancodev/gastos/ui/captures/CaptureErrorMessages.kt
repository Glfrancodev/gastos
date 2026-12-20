package io.github.glfrancodev.gastos.ui.captures

import androidx.annotation.StringRes
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.processing.CaptureProcessor
import io.github.glfrancodev.gastos.processing.CaptureStages

private val ErrorMessagesByCode: Map<String, Int> =
    mapOf(
        CaptureProcessor.MISSING_API_KEY to R.string.captures_error_missing_api_key,
        CaptureProcessor.CATEGORIES_NOT_CHOSEN to R.string.captures_error_categories_not_chosen,
        CaptureProcessor.MALFORMED_OUTPUT to R.string.captures_error_malformed_output,
        CaptureProcessor.INTERNAL_ERROR to R.string.captures_error_internal,
        CaptureStages.AUDIO_FILE_MISSING to R.string.captures_error_audio_missing,
        "invalid_api_key_format" to R.string.captures_error_invalid_api_key_format,
        "unauthorized" to R.string.captures_error_unauthorized,
        "insufficient_quota" to R.string.captures_error_quota,
        "rate_limited" to R.string.captures_error_rate_limited,
        "network" to R.string.captures_error_network,
        "timeout" to R.string.captures_error_timeout,
        "server_error" to R.string.captures_error_server,
        "bad_request" to R.string.captures_error_bad_request,
        "invalid_json" to R.string.captures_error_invalid_json,
        "unexpected_response" to R.string.captures_error_unexpected_response,
        "response_failed" to R.string.captures_error_response_failed,
        "refusal" to R.string.captures_error_refusal,
        "incomplete" to R.string.captures_error_incomplete,
        "audio_unreadable" to R.string.captures_error_audio_unreadable,
        "ocr_file_missing" to R.string.captures_error_ocr_file_missing,
        "ocr_invalid_image" to R.string.captures_error_ocr_invalid_image,
        "ocr_out_of_memory" to R.string.captures_error_ocr_out_of_memory,
        "ocr_io_error" to R.string.captures_error_ocr_io_error,
        "ocr_engine_error" to R.string.captures_error_ocr_engine_error
    )

/**
 * Traduce un código técnico de error (`Capture.lastError` o resultado de reproceso) a un mensaje
 * simple en español para mostrar en *Ajustes → Capturas*. Nunca expone datos personales.
 */
@StringRes
fun captureErrorMessageRes(code: String?): Int = code?.let(ErrorMessagesByCode::get) ?: R.string.captures_error_unknown
