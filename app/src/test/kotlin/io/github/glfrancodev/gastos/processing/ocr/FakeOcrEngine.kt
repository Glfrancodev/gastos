package io.github.glfrancodev.gastos.processing.ocr

import java.io.File

/**
 * [OcrEngine] falso y reutilizable para tests (también pensado para el `ProcessingWorker` de la
 * tarea 7). Registra cada archivo recibido en [recognizedFiles], las liberaciones en [releaseCount]
 * y permite programar respuestas por archivo o una respuesta genérica.
 */
class FakeOcrEngine(
    private val defaultResult: OcrResult = OcrResult.Success(""),
    private val handler: (suspend (File) -> OcrResult)? = null
) : OcrEngine {
    private val _recognizedFiles = mutableListOf<File>()
    val recognizedFiles: List<File>
        get() = _recognizedFiles.toList()

    var releaseCount: Int = 0
        private set

    /** Respuestas programadas por nombre de archivo (`file.name`). */
    val resultsByFileName = mutableMapOf<String, OcrResult>()

    override suspend fun recognize(imageFile: File): OcrResult {
        _recognizedFiles += imageFile
        handler?.let { return it(imageFile) }
        return resultsByFileName[imageFile.name] ?: defaultResult
    }

    override suspend fun release() {
        releaseCount += 1
    }
}
