package io.github.glfrancodev.gastos.processing.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** Resultado de decodificar una imagen con tamaño acotado para OCR. */
internal sealed interface BitmapDecodeResult {
    data class Decoded(val bitmap: Bitmap) : BitmapDecodeResult

    data class Failed(val error: OcrError) : BitmapDecodeResult
}

/**
 * Decodifica imágenes de comprobantes en dos pasadas (`inJustDecodeBounds` + `inSampleSize`) para
 * acotar la memoria en celulares de gama baja sin perder nitidez en capturas reales:
 * - El tope de 5 MP (~19 MiB en `ARGB_8888`, reciclado al terminar) y 3200 px en el lado mayor deja
 *   en 1:1 las capturas 1080p (1080×2400 en A32, 1080×2460 en Tecno Spark 20 Pro) y QHD+
 *   (1440×3200, 4,61 MP), evitando que un `inSampleSize = 2` borronee comas o puntos en montos
 *   bolivianos.
 * - Imágenes más grandes (por ejemplo fotos de cámara de 12 MP o capturas desplazables muy largas)
 *   se reducen por potencias de 2 hasta quedar dentro de ambos topes.
 *
 * Quien llama es responsable de reciclar el [Bitmap].
 */
internal object OcrBitmapDecoder {
    /** Lado máximo permitido antes de reducir por potencias de 2 (cubre capturas QHD+ de 1440×3200). */
    const val DEFAULT_MAX_DIMENSION_PX = 3_200

    /** Tope de píxeles (5 MP ≈ 19 MiB en `ARGB_8888`) para acotar RAM sin reducir capturas de pantalla. */
    const val DEFAULT_MAX_PIXELS = 5_000_000

    private const val MAX_SAMPLE_SIZE = 1 shl 16

    /**
     * Calcula la menor potencia de 2 (`inSampleSize`) tal que ambos lados queden en [maxDimensionPx]
     * o menos y el total de píxeles no supere [maxPixels].
     */
    fun calculateSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
        maxPixels: Int = DEFAULT_MAX_PIXELS
    ): Int {
        val validInput = rawWidth > 0 && rawHeight > 0 && maxDimensionPx > 0 && maxPixels > 0
        if (!validInput) return 1
        var sampleSize = 1
        while (sampleSize < MAX_SAMPLE_SIZE &&
            exceedsBudget(rawWidth, rawHeight, sampleSize, maxDimensionPx, maxPixels)
        ) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /** Decodifica [file] respetando los topes de tamaño y memoria. */
    fun decode(
        file: File,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
        maxPixels: Int = DEFAULT_MAX_PIXELS
    ): BitmapDecodeResult = when {
        !file.isFile -> BitmapDecodeResult.Failed(OcrError.FileMissing)
        !file.canRead() -> BitmapDecodeResult.Failed(OcrError.IoFailure)
        else -> decodeExistingFile(file.absolutePath, maxDimensionPx, maxPixels)
    }

    private fun decodeExistingFile(path: String, maxDimensionPx: Int, maxPixels: Int): BitmapDecodeResult = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            BitmapDecodeResult.Failed(OcrError.InvalidImage)
        } else {
            val decodeOptions =
                BitmapFactory.Options().apply {
                    inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx, maxPixels)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            val bitmap = BitmapFactory.decodeFile(path, decodeOptions)
            if (bitmap == null) {
                BitmapDecodeResult.Failed(OcrError.InvalidImage)
            } else {
                BitmapDecodeResult.Decoded(bitmap)
            }
        }
    } catch (_: OutOfMemoryError) {
        BitmapDecodeResult.Failed(OcrError.OutOfMemory)
    } catch (_: SecurityException) {
        BitmapDecodeResult.Failed(OcrError.IoFailure)
    }

    private fun exceedsBudget(
        rawWidth: Int,
        rawHeight: Int,
        sampleSize: Int,
        maxDimensionPx: Int,
        maxPixels: Int
    ): Boolean {
        val scaledWidth = (rawWidth / sampleSize).coerceAtLeast(1)
        val scaledHeight = (rawHeight / sampleSize).coerceAtLeast(1)
        val scaledPixels = scaledWidth.toLong() * scaledHeight.toLong()
        return scaledWidth > maxDimensionPx || scaledHeight > maxDimensionPx || scaledPixels > maxPixels.toLong()
    }
}
