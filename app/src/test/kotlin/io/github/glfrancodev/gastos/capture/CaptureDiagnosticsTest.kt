package io.github.glfrancodev.gastos.capture

import android.accessibilityservice.AccessibilityService
import assertk.assertThat
import assertk.assertions.isCloseTo
import assertk.assertions.isEqualTo
import org.junit.Test

class CaptureDiagnosticsTest {
    @Test
    fun prependCapped_putsNewestFirstAndDropsOldest() {
        assertThat(prependCapped(listOf(2, 1), 3, max = 3)).isEqualTo(listOf(3, 2, 1))
        assertThat(prependCapped(listOf(3, 2, 1), 4, max = 3)).isEqualTo(listOf(4, 3, 2))
    }

    @Test
    fun blackPixelRatio_countsNearBlackPixels() {
        val black = 0xFF000000.toInt()
        val almostBlack = 0xFF0A0B0C.toInt()
        val white = 0xFFFFFFFF.toInt()
        val darkRed = 0xFF400000.toInt()
        assertThat(blackPixelRatio(intArrayOf(black, almostBlack, white, darkRed))).isCloseTo(0.5f, 0.001f)
        assertThat(blackPixelRatio(intArrayOf())).isEqualTo(0f)
    }

    @Test
    fun screenshotError_mapsSystemCodes() {
        assertThat(ScreenshotError.fromCode(AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW))
            .isEqualTo(ScreenshotError.SECURE_WINDOW)
        assertThat(ScreenshotError.fromCode(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT))
            .isEqualTo(ScreenshotError.INTERVAL_TOO_SHORT)
        assertThat(ScreenshotError.fromCode(AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR))
            .isEqualTo(ScreenshotError.OTHER)
    }
}
