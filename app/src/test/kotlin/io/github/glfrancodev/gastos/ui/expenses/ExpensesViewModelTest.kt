package io.github.glfrancodev.gastos.ui.expenses

import android.content.Context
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
import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.data.ExpenseDraft
import io.github.glfrancodev.gastos.data.ExpenseRepository
import io.github.glfrancodev.gastos.data.FakeFileStore
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.data.PaymentMethod
import io.github.glfrancodev.gastos.ui.captures.CaptureAudioPlayer
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private class FakeExpenseAudioPlayer : CaptureAudioPlayer {
    var shouldFailStart: Boolean = false
    var stopCount: Int = 0
    val playedFiles = mutableListOf<File>()
    var activeOnCompletion: (() -> Unit)? = null
    var activeOnError: (() -> Unit)? = null

    override fun play(file: File, onCompletion: () -> Unit, onError: () -> Unit): Boolean {
        if (shouldFailStart) {
            onError()
            return false
        }
        playedFiles += file
        activeOnCompletion = onCompletion
        activeOnError = onError
        return true
    }

    override fun stop() {
        stopCount += 1
        activeOnCompletion = null
        activeOnError = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ExpensesViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var database: GastosDatabase
    private lateinit var fileStore: FakeFileStore
    private lateinit var captureRepository: CaptureRepository
    private lateinit var categoryRepository: CategoryRepository
    private lateinit var expenseRepository: ExpenseRepository
    private lateinit var audioPlayer: FakeExpenseAudioPlayer

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = GastosDatabase.inMemoryBuilder(context).allowMainThreadQueries().build()
        fileStore = FakeFileStore()
        captureRepository = CaptureRepository(database, fileStore)
        categoryRepository = CategoryRepository(database)
        expenseRepository = ExpenseRepository(database)
        audioPlayer = FakeExpenseAudioPlayer()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    private fun createViewModel(): ExpensesViewModel = ExpensesViewModel(
        expenseRepository = expenseRepository,
        captureRepository = captureRepository,
        categoryRepository = categoryRepository,
        fileStore = fileStore,
        audioPlayer = audioPlayer
    )

    private suspend fun seedCaptureWithExpenses(
        captureId: String,
        draft: CaptureDraft,
        transcriptText: String?,
        expenseDrafts: List<ExpenseDraft>
    ) {
        captureRepository.create(draft.copy(id = captureId))
        captureRepository.startProcessing(captureId)
        if (transcriptText != null) {
            captureRepository.saveTranscript(captureId, transcriptText)
        }
        expenseRepository.completeWithExpenses(captureId, expenseDrafts)
    }

    @Test
    fun emitsNewestFirstWithCaptureMetadataForInspection() = runTest(testDispatcher) {
        val olderMs = Instant.parse("2026-12-18T16:00:00Z").toEpochMilli()
        val newerMs = Instant.parse("2026-12-19T19:30:00Z").toEpochMilli()
        seedCaptureWithExpenses(
            captureId = "cap-old",
            draft = CaptureDraft(audioFile = "cap-old.m4a", audioDurationMs = 4_000L),
            transcriptText = "Taxi diez bolivianos",
            expenseDrafts = listOf(
                ExpenseDraft(1_000L, olderMs, null, "transporte", PaymentMethod.CASH, null, "Taxi", 0.9)
            )
        )
        seedCaptureWithExpenses(
            captureId = "cap-new",
            draft = CaptureDraft(
                bankAppId = "com.bancosol.altoke",
                screenshotFile = "cap-new.png",
                audioFile = "cap-new.m4a",
                audioDurationMs = 7_000L
            ),
            transcriptText = "Pan y leche en la tienda",
            expenseDrafts =
                listOf(
                    ExpenseDraft(
                        2_550L,
                        newerMs,
                        "Tienda Central",
                        "mercado_comida",
                        PaymentMethod.QR,
                        "com.bancosol.altoke",
                        "Pan y leche",
                        0.95
                    )
                )
        )

        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val loaded = viewModel.uiState.first { it.items.size == 2 }
        assertThat(loaded.items.map { it.captureId }).containsExactly("cap-new", "cap-old")
        val first = loaded.items.first()
        assertThat(first.formattedAmount).isEqualTo("Bs 25,50")
        assertThat(first.categoryName).isEqualTo("Mercado/comida")
        assertThat(first.payee).isEqualTo("Tienda Central")
        assertThat(first.formattedDate).isEqualTo("19/12/2026")
        assertThat(first.description).isEqualTo("Pan y leche")
        assertThat(first.screenshotFile).isEqualTo("cap-new.png")
        assertThat(first.hasAudio).isTrue()
        assertThat(first.audioDurationSeconds).isEqualTo(7)
        assertThat(first.transcriptText).isEqualTo("Pan y leche en la tienda")

        collector.cancel()
    }

    @Test
    fun editValidatesInputSavesWithEditedByUserAndOffersOnlyEnabledCategoriesPlusOther() = runTest(testDispatcher) {
        categoryRepository.setEnabled("ropa", enabled = false)
        val originalMs = Instant.parse("2026-12-19T19:30:00Z").toEpochMilli()
        seedCaptureWithExpenses(
            captureId = "cap-1",
            draft = CaptureDraft(bankAppId = "com.bancosol.altoke"),
            transcriptText = null,
            expenseDrafts =
                listOf(
                    ExpenseDraft(
                        amountCents = 2_550L,
                        occurredAt = originalMs,
                        payee = "Almacén",
                        categoryId = "ropa",
                        paymentMethod = PaymentMethod.QR,
                        description = "Camisa",
                        confidence = 0.8
                    )
                )
        )

        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }
        val expenseId = viewModel.uiState.first { it.items.size == 1 }.items.single().id

        viewModel.onStartEdit(expenseId)
        val editor = checkNotNull(viewModel.uiState.first { it.editor != null }.editor)
        assertThat(editor.amountInput).isEqualTo("25,50")
        assertThat(editor.dateInput).isEqualTo("19/12/2026")
        assertThat(editor.isOriginalCategoryDisabled).isTrue()
        assertThat(editor.selectableCategories.none { it.id == "ropa" }).isTrue()
        assertThat(editor.selectableCategories.any { it.id == Category.OTHER_ID }).isTrue()

        // Invalid amount and date show inline errors without saving.
        viewModel.onAmountInputChange("0")
        viewModel.onDateInputChange("31/02/2026")
        viewModel.onSaveEdit()
        val invalid = checkNotNull(viewModel.uiState.first { it.editor?.amountError == true }.editor)
        assertThat(invalid.amountError).isTrue()
        assertThat(invalid.dateError).isTrue()
        assertThat(checkNotNull(expenseRepository.get(expenseId)).editedByUser).isFalse()

        // Valid edit using dot decimal saves and marks editedByUser + capture.expensesModifiedByUser.
        viewModel.onAmountInputChange("42.75")
        viewModel.onCategorySelected("casa")
        viewModel.onPayeeInputChange("  Ferretería Sur  ")
        viewModel.onDateInputChange("18/12/2026")
        viewModel.onDescriptionInputChange("  Foco LED  ")
        viewModel.onSaveEdit()
        advanceUntilIdle()

        val closed = viewModel.uiState.first { it.editor == null }
        assertThat(closed.editor).isNull()
        val saved = checkNotNull(expenseRepository.get(expenseId))
        assertThat(saved.amountCents).isEqualTo(4_275L)
        assertThat(saved.categoryId).isEqualTo("casa")
        assertThat(saved.payee).isEqualTo("Ferretería Sur")
        assertThat(formatExpenseDate(saved.occurredAt)).isEqualTo("18/12/2026")
        assertThat(saved.description).isEqualTo("Foco LED")
        assertThat(saved.editedByUser).isTrue()
        assertThat(expenseRepository.hasUserChanges("cap-1")).isTrue()

        collector.cancel()
    }

    @Test
    fun calendarPickerUpdatesEditorDateWithoutTimezoneShift() = runTest(testDispatcher) {
        val originalMs = Instant.parse("2026-12-20T02:30:00Z").toEpochMilli()
        seedCaptureWithExpenses(
            captureId = "cap-1",
            draft = CaptureDraft(),
            transcriptText = null,
            expenseDrafts =
                listOf(
                    ExpenseDraft(
                        amountCents = 1_000L,
                        occurredAt = originalMs,
                        categoryId = "mercado_comida",
                        paymentMethod = PaymentMethod.CASH,
                        description = "Pan",
                        confidence = 0.9
                    )
                )
        )
        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }
        val expenseId = viewModel.uiState.first { it.items.size == 1 }.items.single().id

        viewModel.onStartEdit(expenseId)
        viewModel.uiState.first { it.editor != null }
        val pickedUtcMs = Instant.parse("2026-12-10T00:00:00Z").toEpochMilli()
        viewModel.onDatePickedFromCalendar(pickedUtcMs)

        val updated = viewModel.uiState.first { it.editor?.dateInput == "10/12/2026" }
        assertThat(updated.editor?.dateError).isEqualTo(false)

        viewModel.onCancelEdit()
        assertThat(viewModel.uiState.first { it.editor == null }.editor).isNull()

        collector.cancel()
    }

    @Test
    fun audioPlaybackAndDeleteStopAudioAndMarkCaptureModified() = runTest(testDispatcher) {
        val nowMs = Instant.parse("2026-12-19T16:00:00Z").toEpochMilli()
        seedCaptureWithExpenses(
            captureId = "cap-1",
            draft = CaptureDraft(audioFile = "cap-1.m4a", audioDurationMs = 5_000L),
            transcriptText = "Café veinte",
            expenseDrafts =
                listOf(
                    ExpenseDraft(
                        amountCents = 2_000L,
                        occurredAt = nowMs,
                        categoryId = "mercado_comida",
                        paymentMethod = PaymentMethod.CASH,
                        description = "Café",
                        confidence = 0.9
                    )
                )
        )
        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }
        val expenseId = viewModel.uiState.first { it.items.size == 1 }.items.single().id

        viewModel.onTogglePlayAudio(expenseId)
        assertThat(viewModel.uiState.first { it.items.single().isPlayingAudio }.items.single().isPlayingAudio).isTrue()
        assertThat(audioPlayer.playedFiles.single().name).isEqualTo("cap-1.m4a")

        val stopsBeforeDelete = audioPlayer.stopCount
        viewModel.onDeleteExpense(expenseId)
        advanceUntilIdle()

        assertThat(viewModel.uiState.first { it.items.isEmpty() }.items).isEmpty()
        assertThat(audioPlayer.stopCount).isEqualTo(stopsBeforeDelete + 1)
        assertThat(expenseRepository.get(expenseId)).isNull()
        assertThat(expenseRepository.hasUserChanges("cap-1")).isTrue()
        assertThat(captureRepository.get("cap-1")).isNotNull()

        collector.cancel()
    }
}
