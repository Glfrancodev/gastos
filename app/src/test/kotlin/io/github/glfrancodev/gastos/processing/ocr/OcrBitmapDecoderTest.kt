package io.github.glfrancodev.gastos.processing.ocr

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isLessThanOrEqualTo
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OcrBitmapDecoderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun calculateSampleSizeKeepsStandardAndQhdPhoneScreenshotsAtFullResolution() {
        // Samsung A32 (1080x2400), Tecno Spark 20 Pro (1080x2460) y QHD+ (1440x3200 = 4,61 MP)
        assertThat(OcrBitmapDecoder.calculateSampleSize(1_080, 2_400)).isEqualTo(1)
        assertThat(OcrBitmapDecoder.calculateSampleSize(1_080, 2_460)).isEqualTo(1)
        assertThat(OcrBitmapDecoder.calculateSampleSize(1_440, 3_200)).isEqualTo(1)
        assertThat(OcrBitmapDecoder.calculateSampleSize(720, 1_600)).isEqualTo(1)
    }

    @Test
    fun calculateSampleSizeDownsamplesOversizedDimensionsAndPixels() {
        assertThat(OcrBitmapDecoder.calculateSampleSize(2_560, 2_560)).isEqualTo(2)
        assertThat(OcrBitmapDecoder.calculateSampleSize(4_000, 3_000)).isEqualTo(2)
        assertThat(OcrBitmapDecoder.calculateSampleSize(6_000, 4_000)).isEqualTo(4)
        assertThat(OcrBitmapDecoder.calculateSampleSize(100, 10_000)).isEqualTo(4)
    }

    @Test
    fun calculateSampleSizeHandlesNonPositiveInputs() {
        assertThat(OcrBitmapDecoder.calculateSampleSize(0, 100)).isEqualTo(1)
        assertThat(OcrBitmapDecoder.calculateSampleSize(100, -1)).isEqualTo(1)
        assertThat(OcrBitmapDecoder.calculateSampleSize(100, 100, maxDimensionPx = 0)).isEqualTo(1)
        assertThat(OcrBitmapDecoder.calculateSampleSize(100, 100, maxPixels = 0)).isEqualTo(1)
    }

    @Test
    fun decodeReturnsFileMissingForNonExistentFileOrDirectory() {
        val missing = File(tmp.root, "nope.png")
        val dir = tmp.newFolder("subdir")

        assertThat(OcrBitmapDecoder.decode(missing)).isEqualTo(BitmapDecodeResult.Failed(OcrError.FileMissing))
        assertThat(OcrBitmapDecoder.decode(dir)).isEqualTo(BitmapDecodeResult.Failed(OcrError.FileMissing))
    }

    @Test
    fun decodeReturnsInvalidImageForCorruptBytes() {
        val corrupt = tmp.newFile("corrupt.png").apply { writeText("no es un png") }

        assertThat(OcrBitmapDecoder.decode(corrupt)).isEqualTo(BitmapDecodeResult.Failed(OcrError.InvalidImage))
    }

    @Test
    fun decodeDownsamplesLargeGeneratedPngWithinBounds() {
        val png = writeGeneratedPng("large.png", width = 400, height = 400)

        val result = OcrBitmapDecoder.decode(png, maxDimensionPx = 100, maxPixels = 10_000)

        assertThat(result).isInstanceOf(BitmapDecodeResult.Decoded::class)
        val bitmap = (result as BitmapDecodeResult.Decoded).bitmap
        try {
            assertThat(bitmap.width).isLessThanOrEqualTo(100)
            assertThat(bitmap.height).isLessThanOrEqualTo(100)
        } finally {
            bitmap.recycle()
        }
    }

    private fun writeGeneratedPng(name: String, width: Int, height: Int): File {
        val file = tmp.newFile(name)
        val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.WHITE)
        try {
            FileOutputStream(file).use { out ->
                source.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            source.recycle()
        }
        return file
    }
}
