package io.github.glfrancodev.gastos.processing.ocr

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.Capture
import org.junit.Test

class OcrPolicyTest {
    @Test
    fun runsWhenScreenshotExistsAndDirectAndOcrTextAreMissing() {
        val capture = Capture(id = "c1", createdAt = 1L, screenshotFile = "c1.png")

        assertThat(OcrPolicy.evaluate(capture)).isEqualTo(OcrDecision.Run("c1.png"))
        assertThat(OcrPolicy.shouldRun(capture)).isTrue()
    }

    @Test
    fun runsWhenScreenTextIsEmptyOrBlank() {
        val emptyScreenText = Capture(id = "c1", createdAt = 1L, screenshotFile = "c1.png", screenText = "")
        val blankScreenText = Capture(id = "c2", createdAt = 1L, screenshotFile = "c2.png", screenText = "  \n\t ")

        assertThat(OcrPolicy.evaluate(emptyScreenText)).isEqualTo(OcrDecision.Run("c1.png"))
        assertThat(OcrPolicy.evaluate(blankScreenText)).isEqualTo(OcrDecision.Run("c2.png"))
    }

    @Test
    fun skipsWhenThereIsNoScreenshot() {
        val cashCapture = Capture(id = "cash", createdAt = 1L, audioFile = "cash.m4a")
        val blankScreenshot = Capture(id = "blank", createdAt = 1L, screenshotFile = "   ")

        assertThat(OcrPolicy.evaluate(cashCapture)).isEqualTo(OcrDecision.Skip(OcrSkipReason.NO_SCREENSHOT))
        assertThat(OcrPolicy.evaluate(blankScreenshot)).isEqualTo(OcrDecision.Skip(OcrSkipReason.NO_SCREENSHOT))
        assertThat(OcrPolicy.shouldRun(cashCapture)).isFalse()
    }

    @Test
    fun skipsWhenDirectScreenTextIsPresent() {
        val capture =
            Capture(
                id = "c1",
                createdAt = 1L,
                screenshotFile = "c1.png",
                screenText = "Monto Bs 25,00"
            )

        assertThat(OcrPolicy.evaluate(capture)).isEqualTo(OcrDecision.Skip(OcrSkipReason.HAS_SCREEN_TEXT))
        assertThat(OcrPolicy.shouldRun(capture)).isFalse()
    }

    @Test
    fun skipsWhenOcrTextAlreadyExistsEvenIfEmpty() {
        val withOcr = Capture(id = "c1", createdAt = 1L, screenshotFile = "c1.png", ocrText = "Bs 12,50")
        val withEmptyOcr = Capture(id = "c2", createdAt = 1L, screenshotFile = "c2.png", ocrText = "")

        assertThat(OcrPolicy.evaluate(withOcr)).isEqualTo(OcrDecision.Skip(OcrSkipReason.ALREADY_HAS_OCR_TEXT))
        assertThat(OcrPolicy.evaluate(withEmptyOcr)).isEqualTo(OcrDecision.Skip(OcrSkipReason.ALREADY_HAS_OCR_TEXT))
        assertThat(OcrPolicy.shouldRun(withEmptyOcr)).isFalse()
    }
}
