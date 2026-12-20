package io.github.glfrancodev.gastos.ui.expenses

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.data.PaymentMethod
import io.github.glfrancodev.gastos.ui.captures.FileStoreThumbnailLoader
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private const val RECEIPT_PREVIEW_MAX_WIDTH_PX = 720
private const val RECEIPT_PREVIEW_MAX_HEIGHT_PX = 1280

/** Ruta de Mis gastos conectada a [ExpensesViewModel] y [FileStoreThumbnailLoader]. */
@Composable
fun ExpensesRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val container = remember(context) { context.appContainer }
    val thumbnailLoader = remember(container) { FileStoreThumbnailLoader(container.fileStore) }
    val factory =
        remember(container) {
            ExpensesViewModel.factory(
                expenseRepository = container.expenseRepository,
                captureRepository = container.captureRepository,
                categoryRepository = container.categoryRepository,
                fileStore = container.fileStore
            )
        }
    val expensesViewModel: ExpensesViewModel = viewModel(factory = factory)
    val state by expensesViewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        expensesViewModel.stopAudio()
    }
    DisposableEffect(expensesViewModel) {
        onDispose { expensesViewModel.stopAudio() }
    }

    ExpensesScreen(
        state = state,
        onTogglePlayAudio = expensesViewModel::onTogglePlayAudio,
        onDismissPlaybackError = expensesViewModel::onDismissPlaybackError,
        onStartEdit = expensesViewModel::onStartEdit,
        onAmountChange = expensesViewModel::onAmountInputChange,
        onCategorySelect = expensesViewModel::onCategorySelected,
        onPayeeChange = expensesViewModel::onPayeeInputChange,
        onDateChange = expensesViewModel::onDateInputChange,
        onCalendarDateSelect = expensesViewModel::onDatePickedFromCalendar,
        onDescriptionChange = expensesViewModel::onDescriptionInputChange,
        onSaveEdit = expensesViewModel::onSaveEdit,
        onCancelEdit = expensesViewModel::onCancelEdit,
        onDeleteExpense = expensesViewModel::onDeleteExpense,
        onBack = onBack,
        loadReceiptImage = { fileName ->
            thumbnailLoader.loadThumbnail(fileName, RECEIPT_PREVIEW_MAX_WIDTH_PX, RECEIPT_PREVIEW_MAX_HEIGHT_PX)
        },
        modifier = modifier
    )
}

/**
 * Pantalla sin estado de Mis gastos: lista del más nuevo al más antiguo con monto en Bs, categoría,
 * destinatario, fecha, descripción, acciones de inspección ("Ver captura", "Escuchar audio", "Qué
 * entendió la IA"), edición completa y borrado con confirmación.
 */
@Composable
fun ExpensesScreen(
    state: ExpensesUiState,
    onTogglePlayAudio: (expenseId: String) -> Unit,
    onDismissPlaybackError: () -> Unit,
    onStartEdit: (expenseId: String) -> Unit,
    onAmountChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onPayeeChange: (String) -> Unit,
    onDateChange: (String) -> Unit,
    onCalendarDateSelect: (Long) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onDeleteExpense: (expenseId: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    loadReceiptImage: suspend (fileName: String) -> Bitmap? = { null }
) {
    val activeEditor = state.editor
    if (activeEditor != null) {
        ExpenseEditorScreen(
            editor = activeEditor,
            onAmountChange = onAmountChange,
            onCategorySelect = onCategorySelect,
            onPayeeChange = onPayeeChange,
            onDateChange = onDateChange,
            onCalendarDateSelect = onCalendarDateSelect,
            onDescriptionChange = onDescriptionChange,
            onSave = onSaveEdit,
            onCancel = onCancelEdit,
            modifier = modifier
        )
    } else {
        ExpensesListScaffold(
            state = state,
            onTogglePlayAudio = onTogglePlayAudio,
            onDismissPlaybackError = onDismissPlaybackError,
            onStartEdit = onStartEdit,
            onDeleteExpense = onDeleteExpense,
            onBack = onBack,
            loadReceiptImage = loadReceiptImage,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpensesListScaffold(
    state: ExpensesUiState,
    onTogglePlayAudio: (expenseId: String) -> Unit,
    onDismissPlaybackError: () -> Unit,
    onStartEdit: (expenseId: String) -> Unit,
    onDeleteExpense: (expenseId: String) -> Unit,
    onBack: () -> Unit,
    loadReceiptImage: suspend (fileName: String) -> Bitmap?,
    modifier: Modifier = Modifier
) {
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var viewingScreenshotFile by rememberSaveable { mutableStateOf<String?>(null) }
    // Se guarda el id y no el texto: la transcripción tiene datos personales y no va al estado guardado.
    var viewingTranscriptOf by rememberSaveable { mutableStateOf<String?>(null) }

    pendingDeleteId?.let { idToDelete ->
        DeleteExpenseDialog(
            onConfirm = {
                pendingDeleteId = null
                onDeleteExpense(idToDelete)
            },
            onDismiss = { pendingDeleteId = null }
        )
    }
    viewingScreenshotFile?.let { fileName ->
        CaptureImageDialog(fileName, loadReceiptImage, onDismiss = { viewingScreenshotFile = null })
    }
    viewingTranscriptOf?.let { expenseId ->
        state.items.firstOrNull { it.id == expenseId }?.transcriptText?.let { transcript ->
            TranscriptDialog(transcriptText = transcript, onDismiss = { viewingTranscriptOf = null })
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.expenses_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                        Text(stringResource(R.string.settings_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.playbackError) {
                ExpensesAudioErrorBanner(onDismiss = onDismissPlaybackError)
            }
            ExpensesBody(
                state = state,
                onTogglePlayAudio = onTogglePlayAudio,
                onViewCapture = { viewingScreenshotFile = it },
                onViewTranscript = { viewingTranscriptOf = it },
                onStartEdit = onStartEdit,
                onRequestDelete = { pendingDeleteId = it }
            )
        }
    }
}

@Composable
private fun ExpensesBody(
    state: ExpensesUiState,
    onTogglePlayAudio: (expenseId: String) -> Unit,
    onViewCapture: (fileName: String) -> Unit,
    onViewTranscript: (expenseId: String) -> Unit,
    onStartEdit: (expenseId: String) -> Unit,
    onRequestDelete: (expenseId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        state.isLoading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.expenses_loading))
                }
            }
        }

        state.items.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.expenses_empty_title),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.expenses_empty_subtitle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        else -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.items, key = { it.id }) { item ->
                    ExpenseCard(
                        item = item,
                        onTogglePlayAudio = { onTogglePlayAudio(item.id) },
                        onViewCapture = { item.screenshotFile?.let(onViewCapture) },
                        onViewTranscript = { onViewTranscript(item.id) },
                        onEdit = { onStartEdit(item.id) },
                        onDelete = { onRequestDelete(item.id) }
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ExpensesScreenPreview() {
    val sample =
        ExpenseItemUi(
            id = "e1",
            captureId = "c1",
            amountCents = 2_550L,
            formattedAmount = "Bs 25,50",
            categoryId = "mercado_comida",
            categoryName = "Mercado/comida",
            payee = "Tienda Central",
            formattedDate = "19/12/2026",
            description = "Pan y leche",
            paymentMethod = PaymentMethod.QR,
            editedByUser = false,
            screenshotFile = "c1.png",
            hasAudio = true,
            audioDurationSeconds = 5,
            isPlayingAudio = false,
            transcriptText = "Compré pan y leche en la tienda"
        )
    GastosTheme {
        ExpensesScreen(
            state = ExpensesUiState(items = listOf(sample), isLoading = false),
            onTogglePlayAudio = {},
            onDismissPlaybackError = {},
            onStartEdit = {},
            onAmountChange = {},
            onCategorySelect = {},
            onPayeeChange = {},
            onDateChange = {},
            onCalendarDateSelect = {},
            onDescriptionChange = {},
            onSaveEdit = {},
            onCancelEdit = {},
            onDeleteExpense = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ExpensesScreenEmptyPreview() {
    GastosTheme {
        ExpensesScreen(
            state = ExpensesUiState(items = emptyList(), isLoading = false),
            onTogglePlayAudio = {},
            onDismissPlaybackError = {},
            onStartEdit = {},
            onAmountChange = {},
            onCategorySelect = {},
            onPayeeChange = {},
            onDateChange = {},
            onCalendarDateSelect = {},
            onDescriptionChange = {},
            onSaveEdit = {},
            onCancelEdit = {},
            onDeleteExpense = {},
            onBack = {}
        )
    }
}
