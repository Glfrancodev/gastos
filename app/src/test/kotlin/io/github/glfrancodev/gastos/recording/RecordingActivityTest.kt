package io.github.glfrancodev.gastos.recording

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecordingActivityTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val received = mutableListOf<RecordingOutcome>()

    @Before
    fun setUp() {
        RecordingResultHub.shared.setListener { received += it }
    }

    @After
    fun tearDown() {
        RecordingResultHub.shared.setListener(null)
    }

    @Test
    fun createIntentCarriesTheCaptureIdAndStartsItsOwnTask() {
        val intent = RecordingActivity.createIntent(context, "cap7")

        assertThat(intent.getStringExtra(RecordingActivity.EXTRA_CAPTURE_ID)).isEqualTo("cap7")
        assertThat(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0).isTrue()
    }

    @Test
    fun captureIdMustBeASimpleFileName() {
        assertThat(RecordingActivity.isValidCaptureId("abc-123")).isTrue()
        assertThat(RecordingActivity.isValidCaptureId("../x")).isFalse()
        assertThat(RecordingActivity.isValidCaptureId("")).isFalse()
    }

    @Test
    fun withoutAnIdItClosesAndPublishesNothing() {
        val intent = Intent(context, RecordingActivity::class.java)

        ActivityScenario.launch<RecordingActivity>(intent).use { scenario ->
            assertThat(scenario.state).isEqualTo(Lifecycle.State.DESTROYED)
        }
        assertThat(received).isEmpty()
    }

    @Test
    fun withoutMicPermissionItShowsTheNoticeAndPublishesFailed() {
        // Robolectric no concede RECORD_AUDIO por defecto.
        val intent = RecordingActivity.createIntent(context, "cap7")

        ActivityScenario.launch<RecordingActivity>(intent).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Falta permiso de micrófono").assertIsDisplayed()
            assertThat(received)
                .containsExactly(RecordingOutcome.Failed("cap7", FailureReason.MIC_PERMISSION_DENIED))
        }
    }
}
