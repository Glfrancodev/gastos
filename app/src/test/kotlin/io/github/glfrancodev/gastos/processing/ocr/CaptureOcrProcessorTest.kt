package io.github.glfrancodev.gastos.processing.ocr

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.data.SaveOcrWhileProcessingResult
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CaptureOcrProcessorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var database: GastosDatabase
    private lateinit var filesRoot: File
    private lateinit var fileStore: DiskFileStore
    private lateinit var repository: CaptureRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room.inMemoryDatabaseBuilder(context, GastosDatabase::class.java).allowMainThreadQueries().build()
        filesRoot = tmp.newFolder("files")
        fileStore = DiskFileStore(filesRoot)
        repository = CaptureRepository(database, fileStore)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun runsLocalOcrWhenImageExistsWithoutScreenTextAndPersistsAtomically() = runTest {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        repository.create(
            CaptureDraft(
                id = "c1",
                bankAppId = "com.bank.example",
                screenshotFile = "c1.png",
                screenText = null,
                audioFile = "c1.m4a",
                audioDurationMs = 2_000
            )
        )
        val processing = repository.startProcessing("c1")
        val engine = FakeOcrEngine(OcrResult.Success("  Monto Bs 85,50\nTienda Central  "))
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val outcome = processor.process(processing)

        assertThat(outcome).isInstanceOf(CaptureOcrOutcome.Completed::class)
        val updated = (outcome as CaptureOcrOutcome.Completed).capture
        assertThat(updated.ocrText).isEqualTo("Monto Bs 85,50\nTienda Central")
        assertThat(updated.status).isEqualTo(CaptureStatus.PROCESSING)
        assertThat(updated.audioFile).isEqualTo("c1.m4a")
        assertThat(repository.get("c1")?.ocrText).isEqualTo("Monto Bs 85,50\nTienda Central")
        // La imagen solo se pasa como archivo local dentro de `files/captures/` al motor local.
        assertThat(engine.recognizedFiles).containsExactly(fileStore.resolve(FileKind.SCREENSHOT, "c1.png"))
    }

    @Test
    fun emptyRecognizedTextIsPersistedAndPreventsRedundantRetries() = runTest {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png", screenText = ""))
        val processing = repository.startProcessing("c1")
        val engine = FakeOcrEngine(OcrResult.Success("   \n  "))
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val first = processor.process(processing)
        assertThat(first).isInstanceOf(CaptureOcrOutcome.Completed::class)
        val saved = repository.get("c1")!!
        assertThat(saved.ocrText).isEqualTo("")

        val second = processor.process(saved)
        assertThat(second).isEqualTo(CaptureOcrOutcome.Skipped(saved, OcrSkipReason.ALREADY_HAS_OCR_TEXT))
        assertThat(engine.recognizedFiles.size).isEqualTo(1)
    }

    @Test
    fun skipsWithoutCallingEngineWhenDirectScreenTextOrNoScreenshotOrAlreadyDone() = runTest {
        val withScreenText =
            repository.create(CaptureDraft(id = "s1", screenshotFile = "s1.png", screenText = "Bs 10"))
                .let { repository.startProcessing(it.id) }
        val cashCapture =
            repository.create(CaptureDraft(id = "cash", audioFile = "cash.m4a"))
                .let { repository.startProcessing(it.id) }
        val alreadyOcr =
            repository.create(CaptureDraft(id = "o1", screenshotFile = "o1.png"))
                .let { repository.startProcessing(it.id) }
                .let {
                    (repository.saveOcrTextWhileProcessing(it.id, "ya calculado") as SaveOcrWhileProcessingResult.Saved)
                        .capture
                }

        val engine = FakeOcrEngine(OcrResult.Success("no debería correr"))
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        assertThat(processor.process(withScreenText))
            .isEqualTo(CaptureOcrOutcome.Skipped(withScreenText, OcrSkipReason.HAS_SCREEN_TEXT))
        assertThat(processor.process(cashCapture))
            .isEqualTo(CaptureOcrOutcome.Skipped(cashCapture, OcrSkipReason.NO_SCREENSHOT))
        assertThat(processor.process(alreadyOcr))
            .isEqualTo(CaptureOcrOutcome.Skipped(alreadyOcr, OcrSkipReason.ALREADY_HAS_OCR_TEXT))
        assertThat(engine.recognizedFiles).isEmpty()
    }

    @Test
    fun skipsWhenCaptureIsNotInProcessing() = runTest {
        val pending = repository.create(CaptureDraft(id = "p1", screenshotFile = "p1.png"))
        val engine = FakeOcrEngine(OcrResult.Success("texto"))
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val outcome = processor.process(pending)

        assertThat(outcome).isEqualTo(CaptureOcrOutcome.Skipped(pending, OcrSkipReason.NOT_PROCESSING))
        assertThat(engine.recognizedFiles).isEmpty()
        assertThat(repository.get("p1")?.ocrText).isNull()
    }

    @Test
    fun failureLeavesCaptureIntactAndAllowsWorkerRetry() = runTest {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png"))
        val firstRun = repository.startProcessing("c1")
        var attempt = 0
        val engine =
            FakeOcrEngine {
                attempt++
                if (attempt == 1) {
                    OcrResult.Failure(OcrError.OutOfMemory)
                } else {
                    OcrResult.Success("Bs 120,00")
                }
            }
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val failed = processor.process(firstRun)

        assertThat(failed).isEqualTo(CaptureOcrOutcome.Failed(firstRun, OcrError.OutOfMemory))
        assertThat((failed as CaptureOcrOutcome.Failed).error.retryable).isTrue()
        assertThat(failed.error.code).isEqualTo("ocr_out_of_memory")
        assertThat(repository.get("c1")?.ocrText).isNull()
        assertThat(repository.get("c1")?.status).isEqualTo(CaptureStatus.PROCESSING)

        // El worker libera para reintento guardando el código de error y luego vuelve a intentar.
        repository.releaseForRetry("c1", failed.error.code)
        val secondRun = repository.startProcessing("c1")
        val recovered = processor.process(secondRun)

        assertThat(recovered).isInstanceOf(CaptureOcrOutcome.Completed::class)
        assertThat(repository.get("c1")?.ocrText).isEqualTo("Bs 120,00")
        assertThat(repository.get("c1")?.attempts).isEqualTo(2)
    }

    @Test
    fun invalidScreenshotNameFailsNonRetryableWithoutCallingEngine() = runTest {
        val corruptRow =
            io.github.glfrancodev.gastos.data.Capture(
                id = "bad",
                createdAt = 1L,
                screenshotFile = "../escape.png",
                status = CaptureStatus.PROCESSING
            )
        val engine = FakeOcrEngine(OcrResult.Success("no"))
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val outcome = processor.process(corruptRow)

        assertThat(outcome).isEqualTo(CaptureOcrOutcome.Failed(corruptRow, OcrError.FileMissing))
        assertThat((outcome as CaptureOcrOutcome.Failed).error.retryable).isFalse()
        assertThat(engine.recognizedFiles).isEmpty()
    }

    @Test
    fun cancellationPropagatesWithoutSavingOcrText() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png"))
        val processing = repository.startProcessing("c1")
        val started = CompletableDeferred<Unit>()
        val neverFinishes = CompletableDeferred<OcrResult>()
        val engine =
            FakeOcrEngine {
                started.complete(Unit)
                neverFinishes.await()
            }
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        var cancelled = false
        val job =
            launch(dispatcher) {
                try {
                    processor.process(processing)
                } catch (e: CancellationException) {
                    cancelled = true
                    throw e
                }
            }
        advanceUntilIdle()
        started.await()

        job.cancel()
        advanceUntilIdle()

        assertThat(cancelled).isTrue()
        assertThat(repository.get("c1")?.ocrText).isNull()
    }

    @Test
    fun captureDeletedWhileOcrRunsReturnsCaptureDeleted() = runTest {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png"))
        val processing = repository.startProcessing("c1")
        val engine =
            FakeOcrEngine {
                repository.delete("c1")
                OcrResult.Success("Bs 50,00")
            }
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val outcome = processor.process(processing)

        assertThat(outcome).isEqualTo(CaptureOcrOutcome.Skipped(capture = null, reason = OcrSkipReason.CAPTURE_DELETED))
        assertThat(repository.get("c1")).isNull()
    }

    @Test
    fun captureReleasedToPendingWhileOcrRunsReturnsReReadCaptureAndDoesNotOverwrite() = runTest {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png"))
        val processing = repository.startProcessing("c1")
        val engine =
            FakeOcrEngine {
                repository.releaseForRetry("c1", "stuck")
                OcrResult.Success("Bs 50,00")
            }
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val outcome = processor.process(processing)

        val actual = repository.get("c1")!!
        assertThat(
            outcome
        ).isEqualTo(CaptureOcrOutcome.Skipped(capture = actual, reason = OcrSkipReason.NOT_PROCESSING))
        assertThat(actual.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(actual.lastError).isEqualTo("stuck")
        assertThat(actual.ocrText).isNull()
    }

    @Test
    fun closedDatabasePropagatesInsteadOfSilentSkip() = runTest {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png"))
        val processing = repository.startProcessing("c1")
        val engine =
            FakeOcrEngine {
                database.close()
                OcrResult.Success("Bs 50,00")
            }
        val processor = CaptureOcrProcessor(repository, fileStore, engine)

        val error = runCatching { processor.process(processing) }.exceptionOrNull()

        assertThat(error).isNotNull().isInstanceOf(IllegalStateException::class)
    }
}
