package io.github.glfrancodev.gastos.ui.diagnostics

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.capture.CaptureAttempt
import io.github.glfrancodev.gastos.capture.ScreenshotError
import io.github.glfrancodev.gastos.capture.ScreenshotSummary
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiagnosticsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun attempt(
        id: Long,
        screenshot: ScreenshotSummary,
        text: String? = "Pago realizado\nBs 25,50",
        pkg: String? = "com.ejemplo.banca"
    ) = CaptureAttempt(
        id = id,
        atMillis = 0,
        foregroundPackage = pkg,
        screenshot = screenshot,
        screenText = text,
        textReadMs = 12,
        screenshotMs = 80
    )

    private fun show(attempts: List<CaptureAttempt>, connected: Boolean = true, onClear: () -> Unit = {}) {
        composeRule.setContent {
            DiagnosticsScreen(
                attempts = attempts,
                serviceConnected = connected,
                onOpenAccessibilitySettings = {},
                onClear = onClear,
                onBack = {}
            )
        }
    }

    /** La lista es perezosa: lo que queda fuera de la pantalla de Robolectric hay que traerlo. */
    private fun scrollTo(text: String) {
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun emptyAndServiceOff() {
        show(emptyList(), connected = false)
        composeRule.onNodeWithText("Todavía no hay intentos.").assertIsDisplayed()
        composeRule.onNodeWithText("Servicio inactivo", substring = true).assertIsDisplayed()
    }

    @Test
    fun showsSuccessfulCaptureWithThumbnailAndText() {
        val thumbnail = Bitmap.createBitmap(24, 53, Bitmap.Config.ARGB_8888)
        show(listOf(attempt(1, ScreenshotSummary.Captured(thumbnail, 1080, 2400, blackRatio = 0.03f))))
        composeRule.onNodeWithText("com.ejemplo.banca", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Captura: OK, 1080 × 2400, 3 % negro, 80 ms").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Miniatura de la captura").assertIsDisplayed()
        scrollTo("Pago realizado\nBs 25,50")
        composeRule.onNodeWithText("Texto: 23 caracteres, leído en 12 ms").assertIsDisplayed()
        composeRule.onNodeWithText("Pago realizado\nBs 25,50").assertIsDisplayed()
    }

    @Test
    fun showsEachErrorKind() {
        show(
            listOf(
                attempt(1, ScreenshotSummary.Failed(ScreenshotError.SECURE_WINDOW, 6)),
                attempt(2, ScreenshotSummary.Failed(ScreenshotError.INTERVAL_TOO_SHORT, 3)),
                attempt(3, ScreenshotSummary.Failed(ScreenshotError.OTHER, null), text = null, pkg = null)
            )
        )
        composeRule.onNodeWithText("Captura: error de ventana segura (código 6), 80 ms").assertIsDisplayed()
        composeRule.onNodeWithText("Captura: error de intervalo (código 3), 80 ms").assertIsDisplayed()
        scrollTo("Captura: otro error (sin código), 80 ms")
        composeRule.onNodeWithText("Captura: otro error (sin código), 80 ms").assertIsDisplayed()
        composeRule.onNodeWithText("no se encontró la app en pantalla", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Texto: no se leyó (no se encontró la app)").assertIsDisplayed()
    }

    @Test
    fun longTextIsTruncatedUntilTapped() {
        val longText = "a".repeat(299) + "FIN-OCULTO" + "b".repeat(50)
        show(listOf(attempt(1, ScreenshotSummary.Failed(ScreenshotError.OTHER, 1), text = longText)))
        composeRule.onNodeWithText("FIN-OCULTO", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("aaa", substring = true).performClick()
        composeRule.onNodeWithText("FIN-OCULTO", substring = true).assertIsDisplayed()
    }

    @Test
    fun clearButtonCallsBack() {
        var cleared = false
        show(emptyList(), onClear = { cleared = true })
        composeRule.onNodeWithText("Borrar intentos").performClick()
        assertThat(cleared).isTrue()
    }
}
