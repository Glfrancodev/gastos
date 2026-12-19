package io.github.glfrancodev.gastos.ui.captures

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isLessThanOrEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.FileKind
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

class CalculateInSampleSizeTest {
    @Test
    fun returnsOneWhenImageAlreadyFitsOrInputsAreNonPositive() {
        assertThat(calculateInSampleSize(100, 100, 200, 200)).isEqualTo(1)
        assertThat(calculateInSampleSize(200, 200, 200, 200)).isEqualTo(1)
        assertThat(calculateInSampleSize(0, 100, 200, 200)).isEqualTo(1)
        assertThat(calculateInSampleSize(100, 100, 0, 200)).isEqualTo(1)
    }

    @Test
    fun computesPowerOfTwoSampleSizeForLargeScreenshots() {
        // 1080x2400: /4 = 270x600 (>= 200x200), /8 = 135x300 (< 200 width), so sampleSize = 4.
        assertThat(calculateInSampleSize(1080, 2400, 200, 200)).isEqualTo(4)
        // 1080x2400: /8 = 135x300 (>= 120x160), /16 = 67x150 (< 120x160), so sampleSize = 8.
        assertThat(calculateInSampleSize(1080, 2400, 120, 160)).isEqualTo(8)
    }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FileStoreThumbnailLoaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun decodesDownsampledPngAndSupportsSynchronousPeek() = runTest {
        val fileStore = DiskFileStore(tempFolder.root)
        val loader = FileStoreThumbnailLoader(fileStore)

        val large = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        val pngBytes =
            ByteArrayOutputStream().use { out ->
                large.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.toByteArray()
            }
        fileStore.write(FileKind.SCREENSHOT, "cap-1.png", pngBytes)

        assertThat(loader.peekThumbnail("cap-1.png", maxWidthPx = 100, maxHeightPx = 100)).isNull()

        val thumb = loader.loadThumbnail("cap-1.png", maxWidthPx = 100, maxHeightPx = 100)
        assertThat(thumb).isNotNull()
        assertThat(thumb!!.width).isLessThanOrEqualTo(200)
        assertThat(thumb.height).isLessThanOrEqualTo(400)

        // Cached instance is returned synchronously via peekThumbnail and on repeated load.
        assertThat(loader.peekThumbnail("cap-1.png", maxWidthPx = 100, maxHeightPx = 100)).isEqualTo(thumb)
        assertThat(loader.loadThumbnail("cap-1.png", maxWidthPx = 100, maxHeightPx = 100)).isEqualTo(thumb)
    }

    @Test
    fun returnsNullForCorruptMissingOrInvalidFiles() = runTest {
        val fileStore = DiskFileStore(tempFolder.root)
        val loader = FileStoreThumbnailLoader(fileStore)

        fileStore.write(FileKind.SCREENSHOT, "corrupt.png", byteArrayOf(0x00, 0x01, 0x02, 0x03))

        assertThat(loader.loadThumbnail("corrupt.png", maxWidthPx = 100, maxHeightPx = 100)).isNull()
        assertThat(loader.peekThumbnail("corrupt.png", maxWidthPx = 100, maxHeightPx = 100)).isNull()
        assertThat(loader.loadThumbnail("missing.png", maxWidthPx = 100, maxHeightPx = 100)).isNull()
        assertThat(loader.loadThumbnail("../escape.png", maxWidthPx = 100, maxHeightPx = 100)).isNull()
        assertThat(loader.loadThumbnail("corrupt.png", maxWidthPx = 0, maxHeightPx = 100)).isNull()
    }
}
