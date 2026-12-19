package io.github.glfrancodev.gastos.recording

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.data.FakeFileStore
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** [FileStore] cuyo `prepareOutput` se queda esperando [gate] (o falla con [failure]). */
private class GatedFileStore(private val delegate: FakeFileStore) : FileStore by delegate {
    val gate = CompletableDeferred<Unit>()
    var failure: IOException? = null

    override suspend fun prepareOutput(kind: FileKind, name: String): File {
        gate.await()
        failure?.let { throw it }
        return delegate.prepareOutput(kind, name)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RecordingControllerTest {
    private val recorder = FakeAudioRecorder()
    private val fileStore = FakeFileStore()
    private val outcomes = mutableListOf<RecordingOutcome>()

    private fun TestScope.controller(maxDurationMs: Long = 30_000L, store: FileStore = fileStore) = RecordingController(
        request = RecordingRequest("cap1", maxDurationMs),
        recorder = recorder,
        fileStore = store,
        environment = RecordingEnvironment(this, { testScheduler.currentTime }, StandardTestDispatcher(testScheduler)),
        onOutcome = { outcomes += it }
    )

    private fun saved(durationMs: Long, reason: EndReason) =
        RecordingOutcome.Saved("cap1", "cap1.m4a", durationMs, reason)

    private fun failed(reason: FailureReason) = RecordingOutcome.Failed("cap1", reason)

    @Test
    fun startPreparesTheAudioFileAndRecords() = runTest {
        val controller = controller()
        controller.start(micPermissionGranted = true)

        assertThat(fileStore.preparedOutputs).containsExactly(FileKind.AUDIO to "cap1.m4a")
        assertThat(recorder.startedOutput?.name).isEqualTo("cap1.m4a")
        assertThat(controller.state.value).isInstanceOf<RecordingState.Recording>()
        controller.onEvent(RecordingEvent.CANCEL)
        runCurrent()
    }

    @Test
    fun doneSavesWithDuration() = runTest {
        val controller = controller()
        controller.start(true)
        advanceTimeBy(7_000)

        controller.onEvent(RecordingEvent.DONE)
        runCurrent()

        assertThat(outcomes).containsExactly(saved(7_000, EndReason.DONE))
        assertThat(recorder.stopCalls).isEqualTo(1)
    }

    @Test
    fun doneWithoutSpeakingStillSaves() = runTest {
        val controller = controller()
        controller.start(true)

        controller.onEvent(RecordingEvent.DONE)
        runCurrent()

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
            runCurrent()

            assertThat(outcomes).containsExactly(saved(2_000, reason))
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
        runCurrent()
        assertThat(outcomes).isEmpty()
        advanceTimeBy(2)
        runCurrent()

        assertThat(outcomes).containsExactly(saved(30_000, EndReason.TIME_LIMIT))
    }

    @Test
    fun finishingEarlyCancelsTheTimeLimit() = runTest {
        val controller = controller()
        controller.start(true)
        advanceTimeBy(1_000)
        controller.onEvent(RecordingEvent.DONE)
        runCurrent()

        advanceTimeBy(60_000)

        assertThat(outcomes).containsExactly(saved(1_000, EndReason.DONE))
    }

    @Test
    fun doneAndTimeLimitInTheSameTickProduceASingleOutcome() = runTest {
        val controller = controller()
        controller.start(true)
        advanceTimeBy(30_000)

        controller.onEvent(RecordingEvent.DONE)
        runCurrent()

        assertThat(outcomes).containsExactly(saved(30_000, EndReason.DONE))
        assertThat(recorder.stopCalls).isEqualTo(1)
    }

    @Test
    fun eventsAfterFinishingAreIgnored() = runTest {
        val controller = controller()
        controller.start(true)
        controller.onEvent(RecordingEvent.DONE)
        controller.onEvent(RecordingEvent.LEFT_SCREEN)
        controller.onEvent(RecordingEvent.CANCEL)
        runCurrent()
        controller.onEvent(RecordingEvent.BACK)
        runCurrent()

        assertThat(outcomes).containsExactly(saved(0, EndReason.DONE))
        assertThat(recorder.stopCalls).isEqualTo(1)
        assertThat(recorder.cancelCalls).isEqualTo(0)
    }

    @Test
    fun withoutMicPermissionItFailsWithoutRecording() = runTest {
        val controller = controller()
        controller.start(micPermissionGranted = false)

        assertThat(outcomes).containsExactly(failed(FailureReason.MIC_PERMISSION_DENIED))
        assertThat(recorder.startedOutput).isNull()
        assertThat(fileStore.preparedOutputs).isEmpty()
    }

    @Test
    fun recorderThatCannotStartFailsAndDeletesTheEmptyFile() = runTest {
        recorder.failOnStart = true
        fileStore.files[FileKind.AUDIO to "cap1.m4a"] = byteArrayOf()
        val controller = controller()
        controller.start(true)

        assertThat(outcomes).containsExactly(failed(FailureReason.RECORDER_ERROR))
        assertThat(fileStore.files.keys.toList()).isEmpty()
    }

    @Test
    fun prepareOutputThatThrowsFailsWithoutOpeningTheMic() = runTest {
        val store = GatedFileStore(fileStore).apply {
            failure = IOException("no space")
            gate.complete(Unit)
        }
        val controller = controller(store = store)
        controller.start(true)

        assertThat(outcomes).containsExactly(failed(FailureReason.RECORDER_ERROR))
        assertThat(recorder.startedOutput).isNull()
    }

    @Test
    fun invalidAudioAtStopFailsAndDeletesTheFile() = runTest {
        recorder.stopResult = false
        val controller = controller()
        controller.start(true)
        fileStore.files[FileKind.AUDIO to "cap1.m4a"] = byteArrayOf(1)

        controller.onEvent(RecordingEvent.DONE)
        runCurrent()

        assertThat(outcomes).containsExactly(failed(FailureReason.RECORDER_ERROR))
        assertThat(fileStore.files.keys.toList()).isEmpty()
    }

    @Test
    fun recorderErrorWhileRecordingKeepsValidAudio() = runTest {
        val controller = controller()
        controller.start(true)
        advanceTimeBy(3_000)

        recorder.emitError()
        runCurrent()

        assertThat(outcomes).containsExactly(saved(3_000, EndReason.RECORDER_ERROR))
    }

    @Test
    fun recorderErrorWithoutValidAudioFails() = runTest {
        recorder.stopResult = false
        val controller = controller()
        controller.start(true)

        recorder.emitError()
        runCurrent()

        assertThat(outcomes).containsExactly(failed(FailureReason.RECORDER_ERROR))
    }

    @Test
    fun elapsedGrowsWhileRecordingAndStopsAtTheLimit() = runTest {
        val controller = controller(maxDurationMs = 10_000)
        assertThat(controller.elapsedMs()).isEqualTo(0)
        controller.start(true)
        advanceTimeBy(4_000)
        assertThat(controller.elapsedMs()).isEqualTo(4_000)
        advanceTimeBy(20_000)
        runCurrent()
        assertThat(controller.elapsedMs()).isEqualTo(0) // ya terminó por el tope
    }

    @Test
    fun cancelBeforeStartingReportsCancelled() = runTest {
        val controller = controller()

        controller.onEvent(RecordingEvent.CANCEL)
        controller.start(true)

        assertThat(outcomes).containsExactly(RecordingOutcome.Cancelled("cap1"))
        assertThat(recorder.startedOutput).isNull()
    }

    @Test
    fun leavingBeforeStartingIsAnInterruptionNotACancellation() = runTest {
        val controller = controller()

        controller.onEvent(RecordingEvent.LEFT_SCREEN)
        controller.start(true)

        assertThat(outcomes).containsExactly(failed(FailureReason.INTERRUPTED))
    }

    @Test
    fun eventWhilePrepareOutputIsSuspendedResolvesWithoutOpeningTheMic() = runTest {
        val store = GatedFileStore(fileStore)
        val controller = controller(store = store)
        val job = launch { controller.start(true) }
        runCurrent()

        controller.onEvent(RecordingEvent.LEFT_SCREEN)
        store.gate.complete(Unit)
        runCurrent()
        job.join()

        assertThat(outcomes).containsExactly(failed(FailureReason.INTERRUPTED))
        assertThat(recorder.startedOutput).isNull()
    }

    @Test
    fun cancelWhilePrepareOutputIsSuspendedReportsCancelled() = runTest {
        val store = GatedFileStore(fileStore)
        val controller = controller(store = store)
        val job = launch { controller.start(true) }
        runCurrent()

        controller.onEvent(RecordingEvent.CANCEL)
        store.gate.complete(Unit)
        runCurrent()
        job.join()

        assertThat(outcomes).containsExactly(RecordingOutcome.Cancelled("cap1"))
        assertThat(recorder.startedOutput).isNull()
    }

    @Test
    fun cancellingTheCoroutineWhilePrepareOutputIsSuspendedStillDeliversAnOutcome() = runTest {
        val store = GatedFileStore(fileStore)
        val controller = controller(store = store)
        val job = launch { controller.start(true) }
        runCurrent()

        job.cancel()
        runCurrent()

        assertThat(job.isCancelled).isEqualTo(true) // la cancelación se relanza, no se traga
        assertThat(outcomes).containsExactly(failed(FailureReason.INTERRUPTED))
        assertThat(controller.state.value).isInstanceOf<RecordingState.Finished>()
    }

    @Test
    fun cancellingTheCoroutineWithAPendingCancelReportsCancelled() = runTest {
        val store = GatedFileStore(fileStore)
        val controller = controller(store = store)
        val job = launch { controller.start(true) }
        runCurrent()

        controller.onEvent(RecordingEvent.CANCEL)
        job.cancel()
        runCurrent()

        assertThat(outcomes).containsExactly(RecordingOutcome.Cancelled("cap1"))
    }

    @Test
    fun startingTwiceDoesNotRecordTwice() = runTest {
        val controller = controller()
        controller.start(true)
        controller.start(true)

        assertThat(fileStore.preparedOutputs.size).isEqualTo(1)
        controller.onEvent(RecordingEvent.DONE)
        runCurrent()
    }
}
