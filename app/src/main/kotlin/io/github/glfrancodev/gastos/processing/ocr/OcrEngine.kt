package io.github.glfrancodev.gastos.processing.ocr

import java.io.File

/**
 * Motor local de OCR sobre un archivo de imagen (ADR 0003: el reconocimiento corre en el celular y
 * la imagen nunca sale hacia OpenAI ni hacia la red).
 *
 * Las implementaciones son suspend, cancelables (relanzan [kotlinx.coroutines.CancellationException])
 * y corren fuera del hilo principal.
 */
interface OcrEngine {
    /** Reconoce el texto de [imageFile] de forma local. */
    suspend fun recognize(imageFile: File): OcrResult

    /**
     * Libera los recursos nativos del reconocedor al terminar un lote (por ejemplo un export o una
     * corrida del worker), para no dejar el pipeline residente en un proceso que sigue vivo por el
     * servicio de accesibilidad. El siguiente llamado a [recognize] lo vuelve a inicializar.
     */
    suspend fun release() = Unit
}

/** Resultado de [OcrEngine.recognize]. */
sealed interface OcrResult {
    /** Texto reconocido en la imagen (puede quedar vacío si la imagen no tiene texto legible). */
    data class Success(val text: String) : OcrResult

    /** Error tipado, sin datos personales. */
    data class Failure(val error: OcrError) : OcrResult
}

/**
 * Errores tipados del OCR local. El motor no reintenta solo: el worker mira [retryable] y guarda
 * [code] en `Capture.lastError` (nunca datos personales).
 */
sealed interface OcrError {
    /** Código corto y estable, sin datos personales, para guardar en `Capture.lastError`. */
    val code: String

    /** `true` si tiene sentido que el worker reintente el OCR más tarde. */
    val retryable: Boolean

    /** El archivo de imagen no existe o su nombre no es válido. Reintentar no lo recupera. */
    data object FileMissing : OcrError {
        override val code: String = "ocr_file_missing"
        override val retryable: Boolean = false
    }

    /** El archivo existe pero no se pudo decodificar como imagen válida. */
    data object InvalidImage : OcrError {
        override val code: String = "ocr_invalid_image"
        override val retryable: Boolean = false
    }

    /** Faltó memoria al decodificar o procesar la imagen (celular de gama baja). */
    data object OutOfMemory : OcrError {
        override val code: String = "ocr_out_of_memory"
        override val retryable: Boolean = true
    }

    /** Error de entrada/salida al leer la imagen del disco. */
    data object IoFailure : OcrError {
        override val code: String = "ocr_io_error"
        override val retryable: Boolean = true
    }

    /** Falla interna del motor de reconocimiento (por ejemplo `MlKitException`). [engineCode] es solo numérico. */
    data class EngineFailure(val engineCode: Int? = null) : OcrError {
        override val code: String = "ocr_engine_error"
        override val retryable: Boolean = true
    }
}
