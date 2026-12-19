package io.github.glfrancodev.gastos.capture

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.FakeFileStore
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.recording.EndReason
import io.github.glfrancodev.gastos.recording.FailureReason
import io.github.glfrancodev.gastos.recording.RecordingOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private class FakeSnapshot(
    override val packageName: String,
    private val text: String?,
    private val textFails: Boolean = false
) : ScreenSnapshot {
    var reads = 0

    override fun readText(): String? {
        reads++
        check(!textFails) { "Stale node" }
        return text
    }
}

/** Escribe la "captura" en el [FakeFileStore], anota el orden de los pasos y los cambios del botón. */
private class FakeHost(private val files: FakeFileStore, private val events: MutableList<String>) : CaptureHost {
    var snapshot: ScreenSnapshot? = null
    var screenshotWorks = true
    var screenshots = 0
    var recordingFails = false
    var foregroundFails = false

    /** Si no es `null`, la escritura del PNG espera a que se complete (como en un celular lento). */
    var screenshotWrite: CompletableDeferred<Unit>? = null
    val busyChanges = Channel<Boolean>(Channel.UNLIMITED)
    val busyHistory = mutableListOf<Boolean>()

    override fun foreground(): ScreenSnapshot? {
        check(!foregroundFails) { "Window gone" }
        return snapshot
    }

    override suspend fun bankPackages(): Set<String> = setOf(BANK)

    override fun startRecording(captureId: String) {
        if (recordingFails) throw SecurityException("Background activity launch blocked")
        events += "recording:$captureId"
    }

    override fun setBusy(busy: Boolean) {
        busyHistory += busy
        busyChanges.trySend(busy)
    }

    override suspend fun takeScreenshot(fileName: String, onScreenReleased: () -> Unit): Boolean {
        screenshots++
        events += "screenshot"
        onScreenReleased()
        screenshotWrite?.await()
        if (screenshotWorks) files.write(FileKind.SCREENSHOT, fileName, byteArrayOf(1, 2, 3))
        return screenshotWorks
    }
}

private const val BANK = "com.bancounion.unimovilplus"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CaptureFlowTest {
    private lateinit var database: GastosDatabase
    private lateinit var repository: CaptureRepository
    private val files = FakeFileStore()
    private val events = mutableListOf<String>()
    private val screen = FakeHost(files, events)
    private val busyHistory get() = screen.busyHistory
    private var nextId = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, GastosDatabase::class.java).build()
        repository = CaptureRepository(database, files, newId = { "c${nextId++}" })
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun TestScope.newFlow(
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler)),
        timeoutMs: Long = CaptureFlow.OUTCOME_TIMEOUT_MS
    ) = CaptureFlow(
        scope = scope,
        repository = repository,
        fileStore = files,
        host = screen,
        clock = { TAP_AT },
        outcomeTimeoutMs = timeoutMs
    )

    /**
     * Espera con tiempo real (no el virtual de `runTest`, que saltaría al timeout mientras la base
     * trabaja en sus propios hilos).
     */
    private suspend fun <T> waitFor(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { withTimeout(WAIT_MS) { block() } }

    /** Espera a que el flujo termine de guardar: consume hasta el `false` del final del gesto. */
    private suspend fun awaitIdle() {
        waitFor {
            while (screen.busyChanges.receive()) {
                continue
            }
        }
    }

    private suspend fun allCaptures() = repository.observeAll().first()

    @Test
    fun cashTapSavesOnlyTheAudioWithoutReadingTheScreen() = runTest {
        val whatsapp = FakeSnapshot("com.whatsapp", "private chat")
        screen.snapshot = whatsapp
        val flow = newFlow()

        assertThat(flow.onTap()).isTrue()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 3_000, EndReason.DONE))
        awaitIdle()

        val capture = repository.get("c0")
        assertThat(capture).isNotNull()
        assertThat(capture!!.createdAt).isEqualTo(TAP_AT)
        assertThat(capture.sourcePackage).isEqualTo("com.whatsapp")
        assertThat(capture.bankAppId).isNull()
        assertThat(capture.screenText).isNull()
        assertThat(capture.screenshotFile).isNull()
        assertThat(capture.audioFile).isEqualTo("c0.m4a")
        assertThat(capture.audioDurationMs).isEqualTo(3_000)
        assertThat(whatsapp.reads).isEqualTo(0)
        assertThat(screen.screenshots).isEqualTo(0)
        assertThat(busyHistory).containsExactly(true, false)
    }

    @Test
    fun bankTapSavesTextScreenshotAndAudioAndCapturesBeforeRecording() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 5_000, EndReason.TIME_LIMIT))
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.bankAppId).isEqualTo(BANK)
        assertThat(capture.screenText).isEqualTo("Pagaste Bs 25")
        assertThat(capture.screenshotFile).isEqualTo("c0.png")
        assertThat(capture.audioFile).isEqualTo("c0.m4a")
        assertThat(events).containsExactly("screenshot", "recording:c0")
    }

    @Test
    fun cancelOnABankSavesNothingAndDeletesTheScreenshot() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Cancelled("c0"))
        awaitIdle()

        assertThat(allCaptures()).isEmpty()
        assertThat(files.files.keys).isEmpty()
    }

    @Test
    fun bankWithoutMicrophoneStillSavesTheScreenshotAndText() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Failed("c0", FailureReason.MIC_PERMISSION_DENIED))
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.screenshotFile).isEqualTo("c0.png")
        assertThat(capture.screenText).isEqualTo("Pagaste Bs 25")
        assertThat(capture.audioFile).isNull()
    }

    @Test
    fun cashWithoutMicrophoneSavesNothing() = runTest {
        screen.snapshot = FakeSnapshot("com.whatsapp", null)
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Failed("c0", FailureReason.MIC_PERMISSION_DENIED))
        awaitIdle()

        assertThat(allCaptures()).isEmpty()
    }

    @Test
    fun failedScreenshotStillSavesTheTextAndAudio() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        screen.screenshotWorks = false
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 2_000, EndReason.BACK))
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.screenshotFile).isNull()
        assertThat(capture.screenText).isEqualTo("Pagaste Bs 25")
        assertThat(capture.audioFile).isEqualTo("c0.m4a")
    }

    @Test
    fun noAppOnScreenIsTreatedAsCash() = runTest {
        screen.snapshot = null
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 1_000, EndReason.DONE))
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.sourcePackage).isNull()
        assertThat(capture.bankAppId).isNull()
    }

    @Test
    fun aSecondTapWhileBusyIsIgnored() = runTest {
        screen.snapshot = FakeSnapshot("com.whatsapp", null)
        val flow = newFlow()

        assertThat(flow.onTap()).isTrue()
        assertThat(flow.isBusy).isTrue()
        assertThat(flow.onTap()).isFalse()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 1_000, EndReason.DONE))
        awaitIdle()

        assertThat(flow.isBusy).isFalse()
        assertThat(events).containsExactly("recording:c0")
        assertThat(busyHistory).containsExactly(true, false)
    }

    @Test
    fun recordingThatCannotOpenStillSavesTheBankCapture() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        screen.recordingFails = true
        val flow = newFlow()

        flow.onTap()
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.screenshotFile).isEqualTo("c0.png")
        assertThat(capture.audioFile).isNull()
        assertThat(flow.isBusy).isFalse()
    }

    @Test
    fun missingOutcomeTimesOutAndALateAudioIsAttached() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        val flow = newFlow(timeoutMs = 1_000)

        flow.onTap()
        advanceTimeBy(1_001)
        awaitIdle()
        assertThat(repository.get("c0")!!.audioFile).isNull()

        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 7_000, EndReason.LEFT_SCREEN))
        waitFor { repository.observeAll().first { it.singleOrNull()?.audioFile != null } }

        val capture = repository.get("c0")!!
        assertThat(capture.audioFile).isEqualTo("c0.m4a")
        assertThat(capture.audioDurationMs).isEqualTo(7_000)
        assertThat(capture.screenshotFile).isEqualTo("c0.png")
    }

    @Test
    fun aLateAudioWithoutCaptureIsSavedAsCash() = runTest {
        val flow = newFlow()

        flow.onRecordingOutcome(RecordingOutcome.Saved("lost", "lost.m4a", 2_500, EndReason.DONE))
        val saved = waitFor { repository.observeAll().first { it.isNotEmpty() } }.single()

        assertThat(saved.id).isEqualTo("lost")
        assertThat(saved.audioFile).isEqualTo("lost.m4a")
        assertThat(saved.bankAppId).isNull()
    }

    @Test
    fun aLateCancelOrFailureForAnUnknownCaptureIsIgnored() = runTest {
        val flow = newFlow()

        flow.onRecordingOutcome(RecordingOutcome.Cancelled("x"))
        flow.onRecordingOutcome(RecordingOutcome.Failed("y", FailureReason.RECORDER_ERROR))

        assertThat(allCaptures()).isEmpty()
    }

    @Test
    fun closingTheServiceWhileRecordingSavesTheBankCapture() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val flow = newFlow(scope = scope)

        flow.onTap()
        scope.cancel()
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.screenshotFile).isEqualTo("c0.png")
        assertThat(capture.audioFile).isNull()
        assertThat(flow.isBusy).isFalse()
    }

    @Test
    fun cancelWhileThePngIsStillBeingWrittenWaitsAndDeletesIt() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        screen.screenshotWrite = CompletableDeferred()
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Cancelled("c0"))
        assertThat(flow.isBusy).isTrue()
        screen.screenshotWrite!!.complete(Unit)
        awaitIdle()

        assertThat(allCaptures()).isEmpty()
        assertThat(files.files.keys).isEmpty()
    }

    @Test
    fun closingTheServiceWhileThePngIsWrittenKeepsTheAudioThatArrived() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        screen.screenshotWrite = CompletableDeferred()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val flow = newFlow(scope = scope)

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 3_000, EndReason.DONE))
        scope.cancel()
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.audioFile).isEqualTo("c0.m4a")
        assertThat(capture.screenText).isEqualTo("Pagaste Bs 25")
        assertThat(capture.bankAppId).isEqualTo(BANK)
    }

    @Test
    fun aLateAudioThatArrivesBeforeTheGestureIsSavedIsMerged() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "Pagaste Bs 25")
        screen.screenshotWrite = CompletableDeferred()
        val flow = newFlow(timeoutMs = 1_000)

        flow.onTap()
        advanceTimeBy(1_001)
        // El flujo dejó de esperar y todavía escribe la imagen: el audio tardío se guarda primero.
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 6_000, EndReason.DONE))
        waitFor { repository.observeAll().first { it.isNotEmpty() } }
        screen.screenshotWrite!!.complete(Unit)
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.bankAppId).isEqualTo(BANK)
        assertThat(capture.screenshotFile).isEqualTo("c0.png")
        assertThat(capture.screenText).isEqualTo("Pagaste Bs 25")
        assertThat(capture.audioFile).isEqualTo("c0.m4a")
        assertThat(capture.createdAt).isEqualTo(TAP_AT)
    }

    @Test
    fun anErrorFindingTheAppIsTreatedAsCashAndTheButtonComesBack() = runTest {
        screen.foregroundFails = true
        val flow = newFlow()

        assertThat(flow.onTap()).isTrue()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 1_000, EndReason.DONE))
        awaitIdle()

        assertThat(repository.get("c0")!!.bankAppId).isNull()
        assertThat(busyHistory).containsExactly(true, false)
    }

    @Test
    fun anErrorReadingTheBankTextStillTakesTheScreenshot() = runTest {
        screen.snapshot = FakeSnapshot(BANK, "ignored", textFails = true)
        val flow = newFlow()

        flow.onTap()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 1_000, EndReason.DONE))
        awaitIdle()

        val capture = repository.get("c0")!!
        assertThat(capture.bankAppId).isEqualTo(BANK)
        assertThat(capture.screenshotFile).isEqualTo("c0.png")
        assertThat(capture.screenText).isNull()
    }

    @Test
    fun anErrorSavingDoesNotLeaveTheButtonHidden() = runTest {
        screen.snapshot = FakeSnapshot("com.whatsapp", null)
        val flow = newFlow()

        flow.onTap()
        database.close()
        flow.onRecordingOutcome(RecordingOutcome.Saved("c0", "c0.m4a", 1_000, EndReason.DONE))
        awaitIdle()

        assertThat(flow.isBusy).isFalse()
        assertThat(busyHistory).containsExactly(true, false)
    }

    @Test
    fun aTapAfterTheServiceClosedIsIgnored() = runTest {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val flow = newFlow(scope = scope)
        scope.cancel()

        assertThat(flow.onTap()).isFalse()
        assertThat(busyHistory).isEmpty()
    }

    private companion object {
        const val TAP_AT = 1_700_000_000_000L
        const val WAIT_MS = 5_000L
    }
}
