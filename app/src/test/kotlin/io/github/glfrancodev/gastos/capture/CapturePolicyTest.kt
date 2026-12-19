package io.github.glfrancodev.gastos.capture

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.recording.EndReason
import io.github.glfrancodev.gastos.recording.FailureReason
import io.github.glfrancodev.gastos.recording.RecordingOutcome
import org.junit.Test

class CapturePolicyTest {
    private val bankTap = TapContext("c1", 1_000, "com.bank", "com.bank", "Pagaste Bs 25")
    private val cashTap = TapContext("c1", 1_000, "com.whatsapp", null, null)
    private val saved = RecordingOutcome.Saved("c1", "c1.m4a", 4_200, EndReason.DONE)

    @Test
    fun bankWithAudioSavesEverything() {
        assertThat(CapturePolicy.decide(bankTap, "c1.png", saved)).isEqualTo(
            CaptureDecision.Save(
                CaptureDraft(
                    id = "c1",
                    createdAtMs = 1_000,
                    sourcePackage = "com.bank",
                    bankAppId = "com.bank",
                    screenshotFile = "c1.png",
                    screenText = "Pagaste Bs 25",
                    audioFile = "c1.m4a",
                    audioDurationMs = 4_200
                )
            )
        )
    }

    @Test
    fun cashWithAudioSavesOnlyTheAudio() {
        val withStrayData = cashTap.copy(screenText = "should not be kept")

        assertThat(CapturePolicy.decide(withStrayData, "c1.png", saved)).isEqualTo(
            CaptureDecision.Save(
                CaptureDraft(
                    id = "c1",
                    createdAtMs = 1_000,
                    sourcePackage = "com.whatsapp",
                    audioFile = "c1.m4a",
                    audioDurationMs = 4_200
                )
            )
        )
    }

    @Test
    fun cancelDiscardsEverythingAndTheScreenshot() {
        val cancelled = RecordingOutcome.Cancelled("c1")

        assertThat(CapturePolicy.decide(bankTap, "c1.png", cancelled)).isEqualTo(CaptureDecision.Discard("c1.png"))
        assertThat(CapturePolicy.decide(cashTap, null, cancelled)).isEqualTo(CaptureDecision.Discard(null))
    }

    @Test
    fun bankWithoutAudioStillSavesTheScreenshotAndText() {
        FailureReason.entries.forEach { reason ->
            val decision = CapturePolicy.decide(bankTap, "c1.png", RecordingOutcome.Failed("c1", reason))

            assertThat(decision).isInstanceOf<CaptureDecision.Save>()
            val draft = (decision as CaptureDecision.Save).draft
            assertThat(draft.screenshotFile).isEqualTo("c1.png")
            assertThat(draft.screenText).isEqualTo("Pagaste Bs 25")
            assertThat(draft.audioFile).isEqualTo(null)
        }
    }

    @Test
    fun cashWithoutAudioSavesNothing() {
        val failed = RecordingOutcome.Failed("c1", FailureReason.MIC_PERMISSION_DENIED)

        assertThat(CapturePolicy.decide(cashTap, null, failed)).isEqualTo(CaptureDecision.Discard(null))
    }

    @Test
    fun rejectsAnOutcomeForAnotherCapture() {
        assertFailure { CapturePolicy.decide(bankTap, null, RecordingOutcome.Cancelled("other")) }
            .isInstanceOf<IllegalArgumentException>()
    }
}
