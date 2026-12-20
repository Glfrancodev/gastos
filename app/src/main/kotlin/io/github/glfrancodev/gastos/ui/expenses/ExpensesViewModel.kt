package io.github.glfrancodev.gastos.ui.expenses

import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.data.ExpenseEdit
import io.github.glfrancodev.gastos.data.ExpenseRepository
import io.github.glfrancodev.gastos.data.ExpenseWithCategory
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.data.PaymentMethod
import io.github.glfrancodev.gastos.ui.captures.CaptureAudioPlayer
import io.github.glfrancodev.gastos.ui.captures.MediaPlayerCaptureAudioPlayer
import io.github.glfrancodev.gastos.ui.captures.formatAudioDurationSeconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Fila de un gasto en la pantalla Mis gastos. */
data class ExpenseItemUi(
    val id: String,
    val captureId: String,
    val amountCents: Long,
    val formattedAmount: String,
    val categoryId: String,
    val categoryName: String,
    val payee: String?,
    val formattedDate: String,
    val description: String,
    val paymentMethod: PaymentMethod,
    val editedByUser: Boolean,
    val screenshotFile: String?,
    val hasAudio: Boolean,
    val audioDurationSeconds: Int?,
    val isPlayingAudio: Boolean,
    val transcriptText: String?
)

/** Estado del formulario de edición de un gasto. */
data class ExpenseEditorState(
    val expenseId: String,
    val originalOccurredAtMs: Long,
    val amountInput: String,
    val selectedCategoryId: String,
    val originalCategoryName: String,
    val isOriginalCategoryDisabled: Boolean,
    val selectableCategories: List<Category>,
    val payeeInput: String,
    val dateInput: String,
    val descriptionInput: String,
    val amountError: Boolean = false,
    val dateError: Boolean = false,
    val saveError: Boolean = false,
    val isSaving: Boolean = false
)

/** Estado completo de la pantalla Mis gastos. */
data class ExpensesUiState(
    val items: List<ExpenseItemUi> = emptyList(),
    val isLoading: Boolean = true,
    val playbackError: Boolean = false,
    val editor: ExpenseEditorState? = null
)

private data class LocalExpenseUiState(
    val playingExpenseId: String? = null,
    val playbackError: Boolean = false,
    val editor: ExpenseEditorState? = null
)

/**
 * Coordina la lista de gastos (más nuevos arriba), la inspección de su captura/audio/transcripción,
 * la edición con validación (que marca `editedByUser`) y el borrado con confirmación.
 */
class ExpensesViewModel(
    private val expenseRepository: ExpenseRepository,
    private val captureRepository: CaptureRepository,
    private val categoryRepository: CategoryRepository,
    private val fileStore: FileStore,
    private val audioPlayer: CaptureAudioPlayer = MediaPlayerCaptureAudioPlayer()
) : ViewModel() {
    private val localState = MutableStateFlow(LocalExpenseUiState())
    private var latestExpensesById: Map<String, ExpenseWithCategory> = emptyMap()
    private var latestCapturesById: Map<String, Capture> = emptyMap()
    private var latestCategories: List<Category> = emptyList()

    val uiState: StateFlow<ExpensesUiState> =
        combine(
            expenseRepository.observeAll().onEach(::onExpensesChanged),
            captureRepository.observeAll().onEach { captures -> latestCapturesById = captures.associateBy { it.id } },
            categoryRepository.observeAll().onEach { categories -> latestCategories = categories },
            localState
        ) { expenses, captures, _, local ->
            val capturesById = captures.associateBy { it.id }
            ExpensesUiState(
                items = buildItems(expenses, capturesById, local.playingExpenseId),
                isLoading = false,
                playbackError = local.playbackError,
                editor = local.editor
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ExpensesUiState(isLoading = true)
        )

    /** Reproduce o detiene el audio de la captura asociada al gasto [expenseId]. */
    fun onTogglePlayAudio(expenseId: String) {
        localState.update { it.copy(playbackError = false) }
        if (localState.value.playingExpenseId == expenseId) {
            stopAudio()
            return
        }
        val audioFileName =
            latestExpensesById[expenseId]?.let { latestCapturesById[it.expense.captureId]?.audioFile }
        val file =
            audioFileName?.let { name ->
                try {
                    fileStore.resolve(FileKind.AUDIO, name)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        if (file == null) {
            stopAudio()
            localState.update { it.copy(playbackError = true) }
            return
        }
        localState.update { it.copy(playingExpenseId = expenseId) }
        val started =
            audioPlayer.play(
                file = file,
                onCompletion = {
                    localState.update { current ->
                        if (current.playingExpenseId == expenseId) current.copy(playingExpenseId = null) else current
                    }
                },
                onError = {
                    localState.update { current ->
                        if (current.playingExpenseId == expenseId) {
                            current.copy(playingExpenseId = null, playbackError = true)
                        } else {
                            current
                        }
                    }
                }
            )
        if (!started) {
            localState.update { current ->
                if (current.playingExpenseId == expenseId) {
                    current.copy(playingExpenseId = null, playbackError = true)
                } else {
                    current
                }
            }
        }
    }

    /** Detiene y libera el reproductor de audio si está activo. */
    fun stopAudio() {
        localState.update { it.copy(playingExpenseId = null) }
        audioPlayer.stop()
    }

    fun onDismissPlaybackError() {
        localState.update { it.copy(playbackError = false) }
    }

    /** Abre el formulario de edición para [expenseId] con las categorías habilitadas (más "Otros"). */
    fun onStartEdit(expenseId: String) {
        val current = latestExpensesById[expenseId] ?: return
        stopAudio()
        val expense = current.expense
        val selectable = latestCategories.filter { it.enabled || it.id == Category.OTHER_ID }
        val isCurrentDisabled = selectable.none { it.id == expense.categoryId }
        localState.update {
            it.copy(
                editor =
                    ExpenseEditorState(
                        expenseId = expense.id,
                        originalOccurredAtMs = expense.occurredAt,
                        amountInput = formatAmountForInput(expense.amountCents),
                        selectedCategoryId = expense.categoryId,
                        originalCategoryName = current.categoryName,
                        isOriginalCategoryDisabled = isCurrentDisabled,
                        selectableCategories = selectable,
                        payeeInput = expense.payee.orEmpty(),
                        dateInput = formatExpenseDate(expense.occurredAt),
                        descriptionInput = expense.description
                    )
            )
        }
    }

    fun onAmountInputChange(value: String) {
        updateEditor { it.copy(amountInput = value, amountError = false, saveError = false) }
    }

    fun onCategorySelected(categoryId: String) {
        updateEditor { it.copy(selectedCategoryId = categoryId, saveError = false) }
    }

    fun onPayeeInputChange(value: String) {
        updateEditor { it.copy(payeeInput = value, saveError = false) }
    }

    fun onDateInputChange(value: String) {
        updateEditor { it.copy(dateInput = value, dateError = false, saveError = false) }
    }

    fun onDatePickedFromCalendar(utcMillis: Long) {
        val formatted = datePickerUtcMillisToFormattedDate(utcMillis)
        updateEditor { it.copy(dateInput = formatted, dateError = false, saveError = false) }
    }

    fun onDescriptionInputChange(value: String) {
        updateEditor { it.copy(descriptionInput = value, saveError = false) }
    }

    fun onCancelEdit() {
        localState.update { it.copy(editor = null) }
    }

    /** Valida el monto y la fecha, guarda los cambios con `editedByUser = true` y cierra el editor. */
    fun onSaveEdit() {
        val editor = localState.value.editor ?: return
        if (editor.isSaving) return
        val amountCents = parseExpenseAmountCents(editor.amountInput)
        val occurredAtMs = parseExpenseDateToEpochMs(editor.dateInput, editor.originalOccurredAtMs)
        if (amountCents == null || occurredAtMs == null) {
            updateEditor {
                it.copy(amountError = amountCents == null, dateError = occurredAtMs == null, saveError = false)
            }
            return
        }
        val edit =
            ExpenseEdit(
                amountCents = amountCents,
                categoryId = editor.selectedCategoryId,
                payee = editor.payeeInput.trim().ifEmpty { null },
                occurredAt = occurredAtMs,
                description = editor.descriptionInput.trim()
            )
        updateEditor { it.copy(isSaving = true, saveError = false) }
        viewModelScope.launch {
            val saved =
                try {
                    expenseRepository.edit(editor.expenseId, edit)
                } catch (_: SQLiteConstraintException) {
                    false
                } catch (_: IllegalArgumentException) {
                    false
                }
            localState.update { state ->
                if (saved) {
                    state.copy(editor = null)
                } else {
                    state.copy(editor = state.editor?.copy(isSaving = false, saveError = true))
                }
            }
        }
    }

    /** Borra el gasto [expenseId] (marca la captura como modificada por la usuaria). */
    fun onDeleteExpense(expenseId: String) {
        if (localState.value.playingExpenseId == expenseId) {
            stopAudio()
        }
        if (localState.value.editor?.expenseId == expenseId) {
            localState.update { it.copy(editor = null) }
        }
        viewModelScope.launch {
            expenseRepository.delete(expenseId)
        }
    }

    override fun onCleared() {
        stopAudio()
        super.onCleared()
    }

    private fun updateEditor(transform: (ExpenseEditorState) -> ExpenseEditorState) {
        localState.update { state -> state.editor?.let { state.copy(editor = transform(it)) } ?: state }
    }

    private fun onExpensesChanged(expenses: List<ExpenseWithCategory>) {
        val byId = expenses.associateBy { it.expense.id }
        latestExpensesById = byId
        val playingId = localState.value.playingExpenseId
        if (playingId != null && playingId !in byId) {
            stopAudio()
        }
    }

    private fun buildItems(
        expenses: List<ExpenseWithCategory>,
        capturesById: Map<String, Capture>,
        playingExpenseId: String?
    ): List<ExpenseItemUi> = expenses.map { row ->
        val expense = row.expense
        val capture = capturesById[expense.captureId]
        ExpenseItemUi(
            id = expense.id,
            captureId = expense.captureId,
            amountCents = expense.amountCents,
            formattedAmount = formatBolivianos(expense.amountCents),
            categoryId = expense.categoryId,
            categoryName = row.categoryName,
            payee = expense.payee?.trim()?.ifEmpty { null },
            formattedDate = formatExpenseDate(expense.occurredAt),
            description = expense.description.trim(),
            paymentMethod = expense.paymentMethod,
            editedByUser = expense.editedByUser,
            screenshotFile = capture?.screenshotFile,
            hasAudio = capture?.audioFile != null,
            audioDurationSeconds = capture?.let { formatAudioDurationSeconds(it.audioDurationMs) },
            isPlayingAudio = playingExpenseId == expense.id,
            transcriptText = capture?.transcriptText
        )
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            expenseRepository: ExpenseRepository,
            captureRepository: CaptureRepository,
            categoryRepository: CategoryRepository,
            fileStore: FileStore
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ExpensesViewModel(
                    expenseRepository = expenseRepository,
                    captureRepository = captureRepository,
                    categoryRepository = categoryRepository,
                    fileStore = fileStore
                )
            }
        }
    }
}
