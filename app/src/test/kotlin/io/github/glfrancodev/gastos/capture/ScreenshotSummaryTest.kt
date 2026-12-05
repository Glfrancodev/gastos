package io.github.glfrancodev.gastos.capture

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotSameInstanceAs
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenshotSummaryTest {
    @Test
    fun shrinksToThumbnailWidthKeepingProportions() {
        val screenshot = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        val summary = ScreenshotSummary.of(screenshot)
        assertThat(summary.thumbnail.width).isEqualTo(ScreenshotSummary.THUMBNAIL_WIDTH_PX)
        assertThat(summary.thumbnail.height).isEqualTo(533)
        assertThat(summary.width).isEqualTo(1080)
        assertThat(summary.height).isEqualTo(2400)
    }

    @Test
    fun smallScreenshotIsCopiedSoItSurvivesBeingRecycled() {
        val screenshot = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888)
        val summary = ScreenshotSummary.of(screenshot)
        assertThat(summary.thumbnail).isNotSameInstanceAs(screenshot)
        screenshot.recycle()
        assertThat(summary.thumbnail.isRecycled).isFalse()
    }

    @Test
    fun blankScreenshotCountsAsBlack() {
        // Un bitmap nuevo es transparente (0x00000000): cuenta como negro, igual que una
        // ventana segura en Android 13.
        val summary = ScreenshotSummary.of(Bitmap.createBitmap(480, 960, Bitmap.Config.ARGB_8888))
        assertThat(summary.blackRatio).isEqualTo(1f)
    }
}
