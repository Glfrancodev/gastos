package io.github.glfrancodev.gastos.ui.captures

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.CaptureStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CapturesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleItems() = listOf(
        CaptureItemUi(
            id = "cap-bank",
            formattedDateTime = "19/12/2026 · 15:30",
            origin = CaptureOrigin.Bank("Altoke (BancoSol)"),
            screenshotFile = "cap-bank.png",
            hasAudio = true,
            audioDurationSeconds = 7,
            status = CaptureStatus.PENDING,
            isPlaying = false
        ),
        CaptureItemUi(
            id = "cap-cash",
            formattedDateTime = "19/12/2026 · 12:15",
            origin = CaptureOrigin.Cash,
            screenshotFile = null,
            hasAudio = true,
            audioDurationSeconds = 4,
            status = CaptureStatus.DONE,
            isPlaying = true
        ),
        CaptureItemUi(
            id = "cap-failed",
            formattedDateTime = "19/12/2026 · 11:00",
            origin = CaptureOrigin.Bank("Yape Bolivia"),
            screenshotFile = null,
            hasAudio = false,
            audioDurationSeconds = null,
            status = CaptureStatus.FAILED,
            isPlaying = false,
            lastError = "audio_unreadable"
        )
    )

    @Test
    fun loadingStateShowsProgressMessage() {
        composeRule.setContent {
            CapturesScreen(
                state = CapturesUiState(isLoading = true),
                onTogglePlayAudio = {},
                onDeleteCapture = {},
                onDismissPlaybackError = {},
                onBack = {}
            )
        }
        composeRule.onNodeWithText("Cargando capturas…").assertIsDisplayed()
    }

    @Test
    fun emptyStateShowsEmptyMessage() {
        composeRule.setContent {
            CapturesScreen(
                state = CapturesUiState(items = emptyList(), isLoading = false),
                onTogglePlayAudio = {},
                onDeleteCapture = {},
                onDismissPlaybackError = {},
                onBack = {}
            )
        }
        composeRule.onNodeWithText("Todavía no hay capturas.").assertIsDisplayed()
    }

    @Test
    fun displaysBankAndCashCapturesWithAudioControls() {
        var toggledAudioId: String? = null
        var dismissedError = false
        var backCalled = false
        var loadCalled = false
        val fakeThumb = Bitmap.createBitmap(24, 32, Bitmap.Config.ARGB_8888)

        composeRule.setContent {
            CapturesScreen(
                state = CapturesUiState(items = sampleItems().take(2), isLoading = false, playbackError = true),
                onTogglePlayAudio = { toggledAudioId = it },
                onDeleteCapture = {},
                onDismissPlaybackError = { dismissedError = true },
                onBack = { backCalled = true },
                peekThumbnail = { fakeThumb },
                loadThumbnail = {
                    loadCalled = true
                    fakeThumb
                }
            )
        }

        // Synchronous peek skips async loadThumbnail.
        assertThat(loadCalled).isFalse()

        composeRule.onNodeWithText("No se pudo reproducir el audio.").assertIsDisplayed()
        composeRule.onNodeWithText("Cerrar").performClick()
        assertThat(dismissedError).isTrue()

        composeRule.onNodeWithText("Altoke (BancoSol)").assertIsDisplayed()
        composeRule.onNodeWithText("19/12/2026 · 15:30").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Miniatura del comprobante").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sin procesar")[0].assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription("Escuchar audio de Altoke (BancoSol), 19/12/2026 · 15:30, 7 segundos")
            .performClick()
        assertThat(toggledAudioId).isEqualTo("cap-bank")
        composeRule
            .onNodeWithContentDescription("Borrar captura de Altoke (BancoSol), 19/12/2026 · 15:30")
            .assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Detener"))
        composeRule
            .onNodeWithContentDescription("Detener audio de Efectivo, 19/12/2026 · 12:15")
            .performClick()
        assertThat(toggledAudioId).isEqualTo("cap-cash")

        composeRule.onNodeWithText("Volver").performClick()
        assertThat(backCalled).isTrue()
    }

    @Test
    fun displaysDoneAndFailedCapturesWithReprocessAndRetryActions() {
        var retriedId: String? = null
        var reprocessedId: String? = null

        composeRule.setContent {
            CapturesScreen(
                state = CapturesUiState(items = sampleItems().drop(1), isLoading = false),
                onTogglePlayAudio = {},
                onRetryCapture = { retriedId = it },
                onRequestReprocess = { reprocessedId = it },
                onDeleteCapture = {},
                onDismissPlaybackError = {},
                onBack = {}
            )
        }

        composeRule.onNodeWithText("Efectivo").assertIsDisplayed()
        composeRule.onNodeWithText("Procesada").assertIsDisplayed()
        composeRule.onNodeWithText("Reprocesar").performClick()
        assertThat(reprocessedId).isEqualTo("cap-cash")

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Error al procesar"))
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("No se pudo leer el archivo de audio."))
        composeRule.onNodeWithText("No se pudo leer el archivo de audio.").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Reintentar"))
        composeRule.onNodeWithText("Reintentar").performClick()
        assertThat(retriedId).isEqualTo("cap-failed")
    }

    @Test
    fun reprocessConfirmationDialogShowsExplanationAndTriggersConfirmOrDismiss() {
        var confirmedId: String? = null
        var dismissed = false

        composeRule.setContent {
            CapturesScreen(
                state =
                    CapturesUiState(
                        items = sampleItems().take(1),
                        isLoading = false,
                        pendingOverwriteReprocessId = "cap-bank",
                        notice = CapturesNotice.ReprocessBlocked("missing_api_key")
                    ),
                onTogglePlayAudio = {},
                onConfirmReprocessWithOverwrite = { confirmedId = it },
                onDismissReprocessConfirmation = { dismissed = true },
                onDeleteCapture = {},
                onDismissPlaybackError = {},
                onBack = {}
            )
        }

        composeRule.onNodeWithText("¿Reprocesar esta captura?").assertIsDisplayed()
        composeRule.onNodeWithText("tus gastos corregidos se conservan", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("duplicado", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()
        assertThat(dismissed).isTrue()
        assertThat(confirmedId).isNull()

        composeRule.onNodeWithText("Reprocesar").performClick()
        assertThat(confirmedId).isEqualTo("cap-bank")
    }

    @Test
    fun deleteConfirmationDialogDeletesOnlyWhenConfirmed() {
        var deletedId: String? = null

        composeRule.setContent {
            CapturesScreen(
                state = CapturesUiState(items = sampleItems().take(1), isLoading = false),
                onTogglePlayAudio = {},
                onDeleteCapture = { deletedId = it },
                onDismissPlaybackError = {},
                onBack = {}
            )
        }

        composeRule.onNodeWithText("Borrar").performClick()
        composeRule.onNodeWithText("¿Borrar esta captura?").assertIsDisplayed()
        assertThat(deletedId).isNull()

        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.onNodeWithText("¿Borrar esta captura?").assertDoesNotExist()
        assertThat(deletedId).isNull()

        composeRule.onNodeWithText("Borrar").performClick()
        composeRule.onAllNodesWithText("Borrar")[1].performClick()
        assertThat(deletedId).isEqualTo("cap-bank")
    }
}
