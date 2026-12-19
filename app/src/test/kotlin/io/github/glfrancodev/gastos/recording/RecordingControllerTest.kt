package io.github.glfrancodev.gastos.recording

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import io.github.glfrancodev.gastos.data.FakeFileStore
import io.github.glfrancodev.gastos.data.FileKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecordingControllerTest {
    private val recorder = FakeAudioRecorder()
    private val fileStore = FakeFileStore()
    private val outcomes = mutableListOf<RecordingOutcome>()

    private fun TestScope.controller(maxDurationMs: Long = 30_000L) = RecordingController(
        request = RecordingRequest("cap1", maxDurationMs),
        recorder = recorder,
        fileStore = fileStore,
        scope = this,
        clock = { testScheduler.currentTime },
        onOutcome = { outcomes += it }
    )

    private fun saved(durationMs: Long, reason: EndReason) =
        RecordingOutcome.Saved("cap1", "cap1.m4a", durationMs, reason)

    @Test
    fun startPreparesTheAudioFileAndRecords() = runTest {
        val controller = controller()
        controller.start(micPermissionGranted = true)

        assertThat(fileStore.preparedOutputs).containsExactly(FileKind.AUDIO to "cap1.m4a")
        assertThat(recorder.startedOutput?.name).isEqualTo("cap1.m4a")
        assertThat(controller.state.value).isInstanceOf<RecordingState.Recording>()
        controller.onEvent(RecordingEvent.CANCEL)
    }

    @Test
    fun doneSavesWithDuration() = runTest {
        val controller = controller()
        controller.start(true)
        advanceTimeBy(7_000)

        controller.onEvent(RecordingEvent.DONE)

        assertThat(outcomes).containsExactly(saved(7_000, EndReason.DONE))
        assertThat(recorder.stopCalls).isEqualTo(1)
    }

    @Test
    fun doneWithoutSpeakingStillSaves() = runTest {
        val controller = controller()
        controller.start(true)

        controller.onEvent(RecordingEvent.DONE)

        assertThat(outcomes).containsExactly(saved(0, EndReason.DONE))
    }

    @Test
    fun backHomeLockAndCallSaveWhatWasRecorded() = runTest {
        listOf(
            RecordingEvent.BACK to EndReason.BACK,
            RecordingEvent.LEFT_SCREEN to EndReason.LEFT_SCREEN,
            RecordingEvent.AUDIO_FOCUS_LOST to EndReason.AUDIO_FOCUS_LOST
        ).forEach { (event, reason) ->
            outcomes.clear()
            val controller = controller()
            controller.start(true)
            advanceTimeBy(2_000)

            controller.onEvent(event)

            assertThat(outcomes.single()).isInstanceOf<RecordingOutcome.Saved>()
            assertThat((outcomes.single() as RecordingOutcome.Saved).reason).isEqualTo(reason)
        }
    }

    @Test
    fun cancelDiscardsAndDeletesTheAudio() = runTest {
        val controller = controller()
        controller.start(true)
        fileStore.files[FileKind.AUDIO to "cap1.m4a"] = byteArrayOf(1)

        controller.onEvent(RecordingEvent.CANCEL)
        runCurrent()

        assertThat(outcomes).containsExactly(RecordingOutcome.Cancelled("cap1"))
        assertThat(recorder.cancelCalls).isEqualTo(1)
        assertThat(recorder.stopCalls).isEqualTo(0)
        assertThat(fileStore.files.keys.toList()).isEmpty()
    }

    @Test
    fun timeLimitStopsAtThirtySecondsOnItsOwn() = runTest {
        val controller = controller()
        controller.start(true)

        advanceTimeBy(29_999)
        assertThat(outcomes).isEmpty()
        advanceTimeBy(2)

        assertThat(outcomes).containsExactly(saved(30_000, EndReason.TIME_LIMIT))
    }

    @Test
    fun finishingEarlyCancelsTheTimeLimit() = runTest {
        val controller = controller()
        controller.start(true)
        advanceTimeBy(1_000)
        controller.onEvent(RecordingEvent.DONE)

        advanceTimeBy(60_000)

        assertThat(outcomes).containsExactly(saved(1_000, EndReason.DONE))
    }

    @Test
    fun eventsAfterFinishingAreIgnored() = runTest {
        val controller = controller()
        controller.start(true)
        controller.onEvent(RecordingEvent.DONE)

        controller.onEvent(RecordingEvent.LEFT_SCREEN)
        controller.onEvent(RecordingEvent.CANCEL)

        assertThat(outcomes).containsExactly(saved(0, EndReason.DONE))
        assertThat(recorder.stopCalls).isEqualTo(1)
        assertThat(recorder.cancelCalls).isEqualTo(0)
    }

    @Test
    fun withoutMicPermissionItFailsWithoutRecording() = runTest {
        val controller = controller()
        controller.start(micPermissionGranted = false)

        assertThat(outcomes)
            .containsExactly(RecordingOutcome.Failed("cap1", FailureReason.MIC_PERMISSION_DENIED))
        assertThat(recorder.startedOutput).isEqualTo(null)
        assertThat(fileStore.preparedOutputs).isEmpty()
    }

    @Test
    fun recorderThatCannotStartFails() = runTest {
        recorder.failOnStart = true
        val controller = controller()
        controller.start(true)

        assertThat(outcomes).containsExactly(RecordingOutcome.Failed("cap1", FailureReason.RECORDER_ERROR))
    }

    @Test
    fun invalidAudioAtStopFailsAndDeletesTheFile() = runTest {
        recorder.stopResult = false
        val controller = controller()
        controller.start(true)
        fileStore.files[FileKind.AUDIO to "cap1.m4a"] = byteArrayOf(1)

        controller.onEvent(RecordingEvent.DONE)
        runCurrent()

        assertThat(outcomes).containsExactly(RecordingOutcome.Failed("cap1", FailureReason.RECORDER_ERROR))
        assertThat(fileStore.files.keys.toList()).isEmpty()
    }

    @Test
    fun recorderErrorWhileRecordingKeepsValidAudio() = runTest {
        val controller = controller()
        controller.start(true)
        advanceTimeBy(3_000)

        recorder.emitError()

        assertThat(outcomes).containsExactly(saved(3_000, EndReason.RECORDER_ERROR))
    }

    @Test
    fun recorderErrorWithoutValidAudioFails() = runTest {
        recorder.stopResult = false
        val controller = controller()
        controller.start(true)

        recorder.emitError()
        runCurrent()

        assertThat(outcomes).containsExactly(RecordingOutcome.Failed("cap1", FailureReason.RECORDER_ERROR))
    }

    @Test
    fun elapsedGrowsWhileRecordingAndIsCappedAtTheLimit() = runTest {
        val controller = controller(maxDurationMs = 10_000)
        assertThat(controller.elapsedMs()).isEqualTo(0)
        controller.start(true)
        advanceTimeBy(4_000)
        assertThat(controller.elapsedMs()).isEqualTo(4_000)
        advanceTimeBy(20_000)
        assertThat(controller.elapsedMs()).isEqualTo(0) // ya terminó por el tope
    }

    @Test
    fun cancelBeforeStartingReportsCancelled() = runTest {
        val controller = controller()

        controller.onEvent(RecordingEvent.CANCEL)
        controller.start(true)

        assertThat(outcomes).containsExactly(RecordingOutcome.Cancelled("cap1"))
        assertThat(recorder.startedOutput).isEqualTo(null)
    }

    @Test
    fun otherEventBeforeStartingFailsWithoutAudio() = runTest {
        val controller = controller()

        controller.onEvent(RecordingEvent.LEFT_SCREEN)
        controller.start(true)

        assertThat(outcomes).containsExactly(RecordingOutcome.Failed("cap1", FailureReason.RECORDER_ERROR))
    }

    @Test
    fun startingTwiceDoesNotRecordTwice() = runTest {
        val controller = controller()
        controller.start(true)
        controller.start(true)

        assertThat(fileStore.preparedOutputs.size).isEqualTo(1)
        controller.onEvent(RecordingEvent.DONE)
    }
}
