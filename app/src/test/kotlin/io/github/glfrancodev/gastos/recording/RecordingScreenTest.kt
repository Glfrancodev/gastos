package io.github.glfrancodev.gastos.recording

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import io.github.glfrancodev.gastos.ui.theme.GastosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecordingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: RecordingScreenState) {
        composeRule.setContent {
            GastosTheme {
                RecordingScreen(
                    state = state,
                    onDone = { calls += "done" },
                    onCancel = { calls += "cancel" },
                    onClose = { calls += "close" }
                )
            }
        }
    }

    @Test
    fun recordingShowsMicTimerDoneAndCancel() {
        show(RecordingScreenState.Recording(elapsedMs = 7_400, maxMs = 30_000))

        composeRule.onNodeWithContentDescription("Micrófono").assertIsDisplayed()
        composeRule.onNodeWithText("7 s de 30 s").assertIsDisplayed()
        composeRule.onNodeWithText("Listo").assertIsDisplayed().assertHeightIsAtLeast(64.dp)
        composeRule.onNodeWithText("Cancelar").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun doneAndCancelCallBack() {
        show(RecordingScreenState.Recording(0, 30_000))

        composeRule.onNodeWithText("Listo").performClick()
        composeRule.onNodeWithText("Cancelar").performClick()

        assertThat(calls).isEqualTo(listOf("done", "cancel"))
    }

    @Test
    fun savedShowsConfirmation() {
        show(RecordingScreenState.Saved)
        composeRule.onNodeWithText("Anotado ✓").assertIsDisplayed()
    }

    @Test
    fun missingMicPermissionShowsNoticeAndCloses() {
        show(RecordingScreenState.MicPermissionMissing)

        composeRule.onNodeWithText("Falta permiso de micrófono").assertIsDisplayed()
        composeRule.onNodeWithText("Cerrar").assertHeightIsAtLeast(64.dp).performClick()
        assertThat(calls).isEqualTo(listOf("close"))
    }

    @Test
    fun recorderFailureShowsNotice() {
        show(RecordingScreenState.RecorderFailed)
        composeRule.onNodeWithText("No se pudo grabar el audio").assertIsDisplayed()
    }

    @Test
    fun screenStateMapsEveryOutcome() {
        val saved = RecordingState.Finished(RecordingOutcome.Saved("a", "a.m4a", 1, EndReason.DONE))
        val cancelled = RecordingState.Finished(RecordingOutcome.Cancelled("a"))
        val noMic = RecordingState.Finished(RecordingOutcome.Failed("a", FailureReason.MIC_PERMISSION_DENIED))
        val broken = RecordingState.Finished(RecordingOutcome.Failed("a", FailureReason.RECORDER_ERROR))
        val interrupted = RecordingState.Finished(RecordingOutcome.Failed("a", FailureReason.INTERRUPTED))

        assertThat(screenState(RecordingState.Idle, 5, 30)).isEqualTo(RecordingScreenState.Recording(5, 30))
        assertThat(screenState(saved, 0, 30)).isEqualTo(RecordingScreenState.Saved)
        assertThat(screenState(cancelled, 0, 30)).isEqualTo(RecordingScreenState.Closed)
        assertThat(screenState(noMic, 0, 30)).isEqualTo(RecordingScreenState.MicPermissionMissing)
        assertThat(screenState(broken, 0, 30)).isEqualTo(RecordingScreenState.RecorderFailed)
        assertThat(screenState(interrupted, 0, 30)).isEqualTo(RecordingScreenState.RecorderFailed)
    }
}
