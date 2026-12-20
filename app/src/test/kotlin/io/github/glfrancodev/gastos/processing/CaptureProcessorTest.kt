package io.github.glfrancodev.gastos.processing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.ExpenseEdit
import io.github.glfrancodev.gastos.data.ExpenseRepository
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.data.PaymentMethod
import io.github.glfrancodev.gastos.processing.ocr.CaptureOcrProcessor
import io.github.glfrancodev.gastos.processing.ocr.FakeOcrEngine
import io.github.glfrancodev.gastos.processing.ocr.OcrError
import io.github.glfrancodev.gastos.processing.ocr.OcrResult
import io.github.glfrancodev.gastos.processing.openai.ExtractionRequest
import io.github.glfrancodev.gastos.processing.openai.ExtractionResult
import io.github.glfrancodev.gastos.processing.openai.FakeOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.processing.openai.TranscriptionRequest
import io.github.glfrancodev.gastos.processing.openai.TranscriptionResult
import io.github.glfrancodev.gastos.settings.AiSettings
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureProcessorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val clock = MutableClock(NOW)
    private lateinit var database: GastosDatabase
    private lateinit var fileStore: DiskFileStore
    private lateinit var captures: CaptureRepository
    private lateinit var expenses: ExpenseRepository
    private lateinit var ocrEngine: FakeOcrEngine
    private val openAi = FakeOpenAiClient()
    private val settings = FakeSettings()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = GastosDatabase.inMemoryBuilder(context).allowMainThreadQueries().build()
        fileStore = DiskFileStore(tmp.newFolder("files"))
        captures = CaptureRepository(database, fileStore, clock)
        expenses = ExpenseRepository(database)
        ocrEngine = FakeOcrEngine(OcrResult.Success("Pago QR\nMonto: Bs 40,00"))
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun processor(client: OpenAiClient = openAi): CaptureProcessor {
        val stages =
            CaptureStages(captures, expenses, fileStore, CaptureOcrProcessor(captures, fileStore, ocrEngine), client)
        return CaptureProcessor(captures, CategoryRepository(database), stages, ocrEngine, settings, clock)
    }

    /** Captura hecha hace 5 minutos (ya asentada). */
    private suspend fun capture(id: String, draft: CaptureDraft = CaptureDraft()): Capture =
        captures.create(draft.copy(id = id, createdAtMs = NOW - 5 * MINUTE))

    private suspend fun bankCapture(id: String, text: String = "Pago QR\nMonto: Bs 25,50\nA: Tienda Central") =
        capture(id, CaptureDraft(bankAppId = "com.bank.app", screenText = text))

    private suspend fun cashCapture(id: String): Capture {
        fileStore.write(FileKind.AUDIO, "$id.m4a", byteArrayOf(1, 2, 3))
        return capture(id, CaptureDraft(sourcePackage = "com.whatsapp", audioFile = "$id.m4a", audioDurationMs = 3_000))
    }

    private fun items(vararg items: String): JsonObject = Json.parseToJsonElement(
        """{"items":[${items.joinToString(",")}]}"""
    ).jsonObject

    private fun item(receipt: String? = null, spoken: String? = null, category: String = "mercado_comida") =
        """{"receiptAmount":${receipt?.let {
            "\"$it\""
        } ?: "null"},"spokenAmount":${spoken?.let { "\"$it\"" } ?: "null"},""" +
            """"payee":null,"category":"$category","description":"compra","confidence":0.9,"occurredDate":null}"""

    private suspend fun status(id: String) = checkNotNull(captures.get(id))

    @Test
    fun withoutApiKeyNothingIsTouched() = runBlocking {
        bankCapture("c1")
        settings.hasKey = false

        val result = processor().processPending()

        assertThat(result).isEqualTo(BatchResult.Blocked(CaptureProcessor.MISSING_API_KEY))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").attempts).isEqualTo(0)
        assertThat(openAi.extractionCalls).isEmpty()
    }

    @Test
    fun withoutChosenCategoriesNothingIsTouched() = runBlocking {
        bankCapture("c1")
        settings.categoriesChosen = false

        assertThat(processor().processPending()).isEqualTo(BatchResult.Blocked(CaptureProcessor.CATEGORIES_NOT_CHOSEN))
        assertThat(status("c1").attempts).isEqualTo(0)
    }

    @Test
    fun bankCaptureBecomesAnExpenseFromTheReceiptText() = runBlocking {
        bankCapture("c1")
        openAi.enqueueExtraction(items(item(receipt = "25,50", spoken = "30")))

        val result = processor().processPending()

        assertThat(result).isEqualTo(BatchResult.Ran(completed = 1, failed = 0, retry = false, settling = false))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(openAi.transcriptionCalls).isEmpty()
        val request = openAi.extractionCalls.single()
        assertThat(request.model).isEqualTo("modelo-extraccion")
        assertThat(request.reasoningEffort).isEqualTo("low")
        assertThat(request.input).contains("Monto: Bs 25,50")
        val saved = expenses.getByCapture("c1").single()
        assertThat(saved.amountCents).isEqualTo(2_550L)
        assertThat(saved.paymentMethod).isEqualTo(PaymentMethod.QR)
        assertThat(ocrEngine.recognizedFiles).isEmpty()
        assertThat(ocrEngine.releaseCount).isEqualTo(1)
    }

    @Test
    fun cashCaptureIsTranscribedSavedAndExtracted() = runBlocking {
        cashCapture("c1")
        openAi.enqueueTranscription("  pan diez y leche quince  ")
        openAi.enqueueExtraction(items(item(spoken = "10"), item(spoken = "15")))

        processor().processPending()

        assertThat(status("c1").transcriptText).isEqualTo("pan diez y leche quince")
        assertThat(openAi.transcriptionCalls.single().model).isEqualTo("modelo-transcripcion")
        assertThat(openAi.extractionCalls.single().input).contains("pan diez y leche quince")
        assertThat(expenses.getByCapture("c1").map { it.amountCents }).containsExactlyInAnyOrder(1_000L, 1_500L)
        assertThat(expenses.getByCapture("c1").first().paymentMethod).isEqualTo(PaymentMethod.CASH)
    }

    @Test
    fun ocrRunsLocallyWhenThereIsNoScreenText() = runBlocking {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1))
        capture("c1", CaptureDraft(bankAppId = "com.bank.app", screenshotFile = "c1.png"))
        openAi.enqueueExtraction(items(item(receipt = "40,00")))

        processor().processPending()

        assertThat(status("c1").ocrText).isEqualTo("Pago QR\nMonto: Bs 40,00")
        assertThat(openAi.extractionCalls.single().input).contains("Monto: Bs 40,00")
        assertThat(expenses.getByCapture("c1").single().amountCents).isEqualTo(4_000L)
    }

    @Test
    fun silentCashCaptureEndsWithoutExpenseAndWithoutCallingExtraction() = runBlocking {
        cashCapture("c1")
        openAi.enqueueTranscription("   ")

        processor().processPending()

        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(status("c1").transcriptText).isEqualTo("")
        assertThat(openAi.extractionCalls).isEmpty()
        assertThat(expenses.getByCapture("c1")).isEmpty()
    }

    @Test
    fun freshCapturesWaitForTheirLateAudio() = runBlocking {
        captures.create(
            CaptureDraft(id = "new", bankAppId = "com.bank.app", screenText = "Bs 10,00", createdAtMs = NOW)
        )

        val result = processor().processPending()

        assertThat(result).isEqualTo(BatchResult.Ran(completed = 0, failed = 0, retry = false, settling = true))
        assertThat(status("new").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("new").attempts).isEqualTo(0)
    }

    @Test
    fun aCaptureLeftProcessingByADeadProcessIsRecoveredRightAway() = runBlocking {
        bankCapture("c1")
        clock.nowMs = NOW - MINUTE
        captures.startProcessing("c1")
        clock.nowMs = NOW
        openAi.enqueueExtraction(items(item(receipt = "25,50")))

        processor().processPending()

        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
    }

    @Test
    fun stuckProcessingCapturesAreRecoveredAndProcessed() = runBlocking {
        bankCapture("c1")
        clock.nowMs = NOW - 20 * MINUTE
        captures.startProcessing("c1")
        clock.nowMs = NOW
        openAi.enqueueExtraction(items(item(receipt = "25,50")))

        processor().processPending()

        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(status("c1").attempts).isEqualTo(2)
    }

    @Test
    fun accountProblemsStopTheBatchAndRefundTheAttempt() = runBlocking {
        cashCapture("c1")
        bankCapture("c2")
        openAi.enqueueTranscription("pan diez")
        openAi.enqueueExtractionFailure(OpenAiException.Unauthorized(401))

        val result = processor().processPending()

        assertThat(result).isEqualTo(BatchResult.Blocked("unauthorized"))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").attempts).isEqualTo(0)
        assertThat(status("c1").lastError).isEqualTo("unauthorized")
        // La transcripción ya pagada queda guardada para el próximo intento.
        assertThat(status("c1").transcriptText).isEqualTo("pan diez")
        assertThat(status("c2").attempts).isEqualTo(0)
        assertThat(openAi.extractionCalls.size).isEqualTo(1)
    }

    @Test
    fun connectionProblemsStopTheBatchWithoutSpendingAttempts() = runBlocking {
        bankCapture("c1")
        bankCapture("c2")
        openAi.enqueueExtractionFailure(OpenAiException.Network(null))

        val result = processor().processPending()

        assertThat(result).isEqualTo(BatchResult.Ran(completed = 0, failed = 0, retry = true, settling = false))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").attempts).isEqualTo(0)
        assertThat(status("c1").lastError).isEqualTo("network")
        assertThat(status("c2").attempts).isEqualTo(0)
    }

    @Test
    fun rateLimitStopsTheBatchWithoutSpendingTheAttempt() = runBlocking {
        bankCapture("c1")
        openAi.enqueueExtractionFailure(OpenAiException.RateLimited(null))

        val result = processor().processPending()

        assertThat((result as BatchResult.Ran).retry).isEqualTo(true)
        assertThat(status("c1").attempts).isEqualTo(0)
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
    }

    @Test
    fun captureSpecificTransientErrorsRetryAndTheBatchGoesOn() = runBlocking {
        bankCapture("c1")
        bankCapture("c2")
        openAi.enqueueExtractionFailure(OpenAiException.InvalidJson())
        openAi.enqueueExtraction(items(item(receipt = "25,50")))

        val result = processor().processPending()

        assertThat(result).isEqualTo(BatchResult.Ran(completed = 1, failed = 0, retry = true, settling = false))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").lastError).isEqualTo("invalid_json")
        assertThat(status("c2").status).isEqualTo(CaptureStatus.DONE)
    }

    @Test
    fun outputWithoutItemsIsRetriedAsMalformed() = runBlocking {
        bankCapture("c1")
        openAi.enqueueExtraction(Json.parseToJsonElement("""{"gastos":[]}""").jsonObject)

        processor().processPending()

        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").lastError).isEqualTo(CaptureProcessor.MALFORMED_OUTPUT)
    }

    @Test
    fun afterMaxAttemptsTheCaptureFails() = runBlocking {
        bankCapture("c1")
        openAi.enqueueExtractionFailure(OpenAiException.InvalidJson())

        repeat(CaptureProcessor.MAX_ATTEMPTS) { processor().processPending() }

        assertThat(status("c1").status).isEqualTo(CaptureStatus.FAILED)
        assertThat(status("c1").attempts).isEqualTo(CaptureProcessor.MAX_ATTEMPTS)
        assertThat(status("c1").lastError).isEqualTo("invalid_json")
        assertThat(processor().processPending()).isEqualTo(BatchResult.Ran(0, 0, retry = false, settling = false))
    }

    @Test
    fun definitiveErrorsFailTheCaptureAndTheBatchGoesOn() = runBlocking {
        bankCapture("c1")
        bankCapture("c2")
        openAi.enqueueExtractionFailure(OpenAiException.ModelRefusal("no"))
        openAi.enqueueExtraction(items(item(receipt = "25,50")))

        val result = processor().processPending()

        assertThat(result).isEqualTo(BatchResult.Ran(completed = 1, failed = 1, retry = false, settling = false))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.FAILED)
        assertThat(status("c1").lastError).isEqualTo("refusal")
    }

    @Test
    fun missingAudioFallsBackToTheReceiptOrFails() = runBlocking {
        capture("withReceipt", CaptureDraft(bankAppId = "b", screenText = "Bs 25,50", audioFile = "gone.m4a"))
        capture("onlyAudio", CaptureDraft(audioFile = "gone2.m4a"))
        openAi.enqueueExtraction(items(item(receipt = "25,50")))

        processor().processPending()

        assertThat(status("withReceipt").status).isEqualTo(CaptureStatus.DONE)
        assertThat(status("onlyAudio").status).isEqualTo(CaptureStatus.FAILED)
        assertThat(status("onlyAudio").lastError).isEqualTo(CaptureStages.AUDIO_FILE_MISSING)
        assertThat(openAi.transcriptionCalls).isEmpty()
    }

    @Test
    fun transientOcrFailureRetriesAndUnreadableImageFallsBackToAudio() = runBlocking {
        fileStore.write(FileKind.SCREENSHOT, "a.png", byteArrayOf(1))
        fileStore.write(FileKind.SCREENSHOT, "b.png", byteArrayOf(1))
        capture("a", CaptureDraft(bankAppId = "b", screenshotFile = "a.png"))
        fileStore.write(FileKind.AUDIO, "b.m4a", byteArrayOf(1))
        capture("b", CaptureDraft(bankAppId = "b", screenshotFile = "b.png", audioFile = "b.m4a"))
        ocrEngine.resultsByFileName["a.png"] = OcrResult.Failure(OcrError.OutOfMemory)
        ocrEngine.resultsByFileName["b.png"] = OcrResult.Failure(OcrError.InvalidImage)
        openAi.enqueueTranscription("cuarenta bolivianos")
        openAi.enqueueExtraction(items(item(spoken = "40")))

        processor().processPending()

        assertThat(status("a").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("a").lastError).isEqualTo("ocr_out_of_memory")
        assertThat(status("b").status).isEqualTo(CaptureStatus.DONE)
        assertThat(status("b").ocrText).isNull()
        assertThat(expenses.getByCapture("b").single().amountCents).isEqualTo(4_000L)
    }

    @Test
    fun expensesCorrectedByTheUserAreNotReplaced() = runBlocking {
        bankCapture("c1")
        openAi.enqueueExtraction(items(item(receipt = "25,50")))
        processor().processPending()
        val original = expenses.getByCapture("c1").single()
        expenses.edit(
            original.id,
            ExpenseEdit(3_000L, "casa", payee = null, occurredAt = original.occurredAt, description = "corregido")
        )
        captures.requeue("c1")

        processor().processPending()

        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(expenses.getByCapture("c1").map { it.amountCents }).containsExactly(3_000L)
        assertThat(openAi.extractionCalls.size, name = "no se paga OpenAI para descartar el resultado").isEqualTo(1)
    }

    @Test
    fun aRejectedRequestBlocksTheQueueCountingTheAttemptUntilTheCaptureFails() = runBlocking {
        bankCapture("c1")
        bankCapture("c2")
        openAi.enqueueExtractionFailure(OpenAiException.BadRequest(404, "model not found"))

        val first = processor().processPending()

        assertThat(first).isEqualTo(BatchResult.Blocked("bad_request"))
        assertThat(status("c1").attempts).isEqualTo(1)
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c2").attempts).isEqualTo(0)

        repeat(CaptureProcessor.MAX_ATTEMPTS - 1) { processor().processPending() }

        // Al quinto intento c1 pasa a FAILED y la corrida sigue con c2, que vuelve a frenar la cola.
        assertThat(status("c1").status).isEqualTo(CaptureStatus.FAILED)
        assertThat(status("c2").attempts).isEqualTo(1)
        assertThat(status("c2").status).isEqualTo(CaptureStatus.PENDING)
    }

    @Test
    fun aPaidTranscriptionIsNotPaidAgainOnRetry() = runBlocking {
        cashCapture("c1")
        openAi.enqueueTranscription("pan diez")
        openAi.enqueueExtractionFailure(OpenAiException.InvalidJson())
        openAi.enqueueExtraction(items(item(spoken = "10")))

        processor().processPending()
        processor().processPending()

        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(openAi.transcriptionCalls.size).isEqualTo(1)
        assertThat(openAi.extractionCalls.size).isEqualTo(2)
    }

    @Test
    fun unreadableAudioFallsBackToTheReceiptOrFails() = runBlocking {
        fileStore.write(FileKind.AUDIO, "a.m4a", byteArrayOf(1))
        fileStore.write(FileKind.AUDIO, "b.m4a", byteArrayOf(1))
        capture("withReceipt", CaptureDraft(bankAppId = "b", screenText = "Bs 25,50", audioFile = "a.m4a"))
        capture("onlyAudio", CaptureDraft(audioFile = "b.m4a"))
        openAi.enqueueTranscriptionFailure(OpenAiException.AudioFileUnreadable())
        openAi.enqueueExtraction(items(item(receipt = "25,50")))

        processor().processPending()

        assertThat(status("withReceipt").status).isEqualTo(CaptureStatus.DONE)
        assertThat(status("withReceipt").transcriptText).isNull()
        assertThat(status("onlyAudio").status).isEqualTo(CaptureStatus.FAILED)
        assertThat(status("onlyAudio").lastError).isEqualTo("audio_unreadable")
    }

    @Test
    fun concurrentRunsAreSerializedAndProcessEachCaptureOnce() = runBlocking {
        bankCapture("c1")
        bankCapture("c2")
        openAi.enqueueExtraction(items(item(receipt = "25,50")))
        val processor = processor()

        val runs = List(2) { async(Dispatchers.IO) { processor.processPending() } }.awaitAll()

        assertThat(runs.sumOf { (it as BatchResult.Ran).completed }).isEqualTo(2)
        assertThat(openAi.extractionCalls.size).isEqualTo(2)
        assertThat(status("c1").attempts).isEqualTo(1)
        assertThat(status("c2").attempts).isEqualTo(1)
    }

    @Test
    fun cancellationReturnsTheCaptureToPendingWithoutSpendingTheAttempt() = runBlocking {
        bankCapture("c1")
        val started = CompletableDeferred<Unit>()
        val hanging =
            object : OpenAiClient {
                override suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult =
                    awaitCancellation()

                override suspend fun extract(request: ExtractionRequest): ExtractionResult {
                    started.complete(Unit)
                    awaitCancellation()
                }
            }
        val job = launch(Dispatchers.IO) { processor(hanging).processPending() }
        withContext(Dispatchers.IO) { withTimeout(5_000) { started.await() } }

        job.cancelAndJoin()

        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").attempts).isEqualTo(0)
        assertThat(ocrEngine.releaseCount).isEqualTo(1)
    }

    @Test
    fun deletedCaptureIsSkipped() = runBlocking {
        cashCapture("c1")
        val deleting =
            object : OpenAiClient by openAi {
                override suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult {
                    captures.delete("c1")
                    return TranscriptionResult("pan diez")
                }
            }

        val result = processor(deleting).processPending()

        assertThat(result).isInstanceOf(BatchResult.Ran::class)
        assertThat(captures.get("c1")).isNull()
        assertThat(openAi.extractionCalls).isEmpty()
    }

    @Test
    fun reprocessNowOverwritesUneditedExpensesWhilePreservingEditedOnes() = runBlocking {
        cashCapture("c1")
        openAi.enqueueTranscription("pan diez y leche quince")
        openAi.enqueueExtraction(items(item(spoken = "10"), item(spoken = "15")))
        processor().processPending()
        val initial = expenses.getByCapture("c1")
        val edited = initial.first { it.amountCents == 1_000L }
        expenses.edit(
            edited.id,
            ExpenseEdit(1_200L, "casa", payee = "Panadería", occurredAt = edited.occurredAt, description = "pan")
        )
        openAi.enqueueExtraction(items(item(spoken = "18", category = "mercado_comida")))

        val result = processor().reprocessNow("c1")

        assertThat(result).isEqualTo(ReprocessResult.Completed)
        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        // Reutiliza la transcripción ya pagada y solo vuelve a extraer.
        assertThat(openAi.transcriptionCalls.size).isEqualTo(1)
        assertThat(openAi.extractionCalls.size).isEqualTo(2)
        val after = expenses.getByCapture("c1")
        assertThat(after.map { it.amountCents }).containsExactlyInAnyOrder(1_200L, 1_800L)
        assertThat(after.first { it.id == edited.id }.editedByUser).isEqualTo(true)
        assertThat(ocrEngine.releaseCount).isEqualTo(2)
    }

    @Test
    fun reprocessNowStopsWithoutTouchingCaptureWhenBlockedByMissingKeyOrCategories() = runBlocking {
        bankCapture("c1")
        openAi.enqueueExtraction(items(item(receipt = "25,50")))
        processor().processPending()

        settings.hasKey = false
        assertThat(processor().reprocessNow("c1")).isEqualTo(ReprocessResult.Blocked(CaptureProcessor.MISSING_API_KEY))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(expenses.getByCapture("c1").map { it.amountCents }).containsExactly(2_550L)

        settings.hasKey = true
        settings.categoriesChosen = false
        assertThat(processor().reprocessNow("c1"))
            .isEqualTo(ReprocessResult.Blocked(CaptureProcessor.CATEGORIES_NOT_CHOSEN))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
    }

    @Test
    fun reprocessNowSharesMutexWithConcurrentProcessPending() = runBlocking {
        bankCapture("c1")
        bankCapture("c2")
        openAi.enqueueExtraction(items(item(receipt = "25,50")))
        processor().processPending()
        // Dejamos c2 pendiente de nuevo y bloqueamos su extracción mientras corre processPending.
        captures.requeue("c2")
        val batchStarted = CompletableDeferred<Unit>()
        val releaseBatch = CompletableDeferred<Unit>()
        val coordinatingClient =
            object : OpenAiClient {
                override suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult =
                    openAi.transcribe(request)

                override suspend fun extract(request: ExtractionRequest): ExtractionResult {
                    if (!batchStarted.isCompleted) {
                        batchStarted.complete(Unit)
                        releaseBatch.await()
                    }
                    return ExtractionResult(items(item(receipt = "25,50")))
                }
            }
        val sharedProcessor = processor(coordinatingClient)

        val batchDeferred = async(Dispatchers.IO) { sharedProcessor.processPending() }
        withContext(Dispatchers.IO) { withTimeout(5_000) { batchStarted.await() } }

        val reprocessDeferred = async(Dispatchers.IO) { sharedProcessor.reprocessNow("c1") }
        // Se le da tiempo a reprocessNow para llegar al candado: sin él, ya habría reencolado c1 y
        // devuelto c2 a PENDING.
        withContext(Dispatchers.IO) { delay(300) }
        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(status("c2").status).isEqualTo(CaptureStatus.PROCESSING)
        releaseBatch.complete(Unit)

        assertThat(batchDeferred.await()).isEqualTo(BatchResult.Ran(1, 0, retry = false, settling = false))
        assertThat(reprocessDeferred.await()).isEqualTo(ReprocessResult.Completed)
        assertThat(status("c1").status).isEqualTo(CaptureStatus.DONE)
        assertThat(status("c2").status).isEqualTo(CaptureStatus.DONE)
    }

    @Test
    fun reprocessNowHandlesBlockedTransientDefinitiveAndMissingErrors() = runBlocking {
        bankCapture("c1")
        openAi.enqueueExtraction(items(item(receipt = "25,50")))
        processor().processPending()

        openAi.enqueueExtractionFailure(OpenAiException.Unauthorized(401))
        assertThat(processor().reprocessNow("c1")).isEqualTo(ReprocessResult.Blocked("unauthorized"))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").attempts).isEqualTo(0)

        openAi.enqueueExtractionFailure(OpenAiException.Network(null))
        assertThat(processor().reprocessNow("c1")).isEqualTo(ReprocessResult.WillRetry("network"))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.PENDING)
        assertThat(status("c1").attempts).isEqualTo(0)

        openAi.enqueueExtractionFailure(OpenAiException.ModelRefusal("no"))
        assertThat(processor().reprocessNow("c1")).isEqualTo(ReprocessResult.Failed("refusal"))
        assertThat(status("c1").status).isEqualTo(CaptureStatus.FAILED)
        assertThat(status("c1").lastError).isEqualTo("refusal")

        // Los gastos previos siguen intactos ante cualquier error.
        assertThat(expenses.getByCapture("c1").map { it.amountCents }).containsExactly(2_550L)
        assertThat(processor().reprocessNow("missing")).isEqualTo(ReprocessResult.Unavailable)
    }

    private class FakeSettings(
        var hasKey: Boolean = true,
        var categoriesChosen: Boolean = true,
        var ai: AiSettings = AiSettings("modelo-extraccion", "modelo-transcripcion", "low")
    ) : ProcessingSettings {
        override suspend fun hasApiKey() = hasKey

        override suspend fun categoriesChosen() = categoriesChosen

        override suspend fun aiSettings() = ai
    }

    private class MutableClock(var nowMs: Long) : Clock() {
        override fun getZone(): ZoneId = Capture.ZONE

        override fun withZone(zone: ZoneId?): Clock = this

        override fun instant(): Instant = Instant.ofEpochMilli(nowMs)
    }

    private companion object {
        const val MINUTE = 60_000L
        val NOW = Instant.parse("2026-12-20T15:00:00Z").toEpochMilli()
    }
}
