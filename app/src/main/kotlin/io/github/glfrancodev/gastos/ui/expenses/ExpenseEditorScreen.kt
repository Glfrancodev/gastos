package io.github.glfrancodev.gastos.ui.expenses

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val EditorPrimaryButtonMinHeight = 64.dp
private val EditorTouchMinHeight = 48.dp

/**
 * Pantalla sin estado para corregir un gasto (monto en Bs, categoría entre las habilitadas más
 * "Otros", destinatario, fecha con calendario opcional y descripción). Botones grandes y sin menús
 * escondidos para la usuaria principal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditorScreen(
    editor: ExpenseEditorState,
    onAmountChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onPayeeChange: (String) -> Unit,
    onDateChange: (String) -> Unit,
    onCalendarDateSelect: (Long) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = !editor.isSaving, onBack = onCancel)
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    if (showDatePicker) {
        val currentEpochMs =
            parseExpenseDateToEpochMs(editor.dateInput, editor.originalOccurredAtMs) ?: editor.originalOccurredAtMs
        ExpenseDatePickerDialog(
            initialEpochMs = currentEpochMs,
            onPickDate = {
                onCalendarDateSelect(it)
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.expenses_edit_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onCancel,
                        enabled = !editor.isSaving,
                        modifier = Modifier.heightIn(min = EditorTouchMinHeight)
                    ) {
                        Text(stringResource(R.string.expenses_edit_cancel))
                    }
                }
            )
        }
    ) { padding ->
        ExpenseEditorForm(
            editor = editor,
            onAmountChange = onAmountChange,
            onCategorySelect = onCategorySelect,
            onPayeeChange = onPayeeChange,
            onDateChange = onDateChange,
            onOpenDatePicker = { showDatePicker = true },
            onDescriptionChange = onDescriptionChange,
            onSave = onSave,
            modifier = Modifier.fillMaxSize().padding(padding)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseDatePickerDialog(initialEpochMs: Long, onPickDate: (Long) -> Unit, onDismiss: () -> Unit) {
    val datePickerState =
        rememberDatePickerState(initialSelectedDateMillis = epochMsToDatePickerUtcMillis(initialEpochMs))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { datePickerState.selectedDateMillis?.let(onPickDate) ?: onDismiss() },
                modifier = Modifier.heightIn(min = EditorTouchMinHeight)
            ) {
                Text(stringResource(R.string.expenses_edit_date_picker_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = EditorTouchMinHeight)) {
                Text(stringResource(R.string.expenses_edit_cancel))
            }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}

@Composable
private fun ExpenseEditorForm(
    editor: ExpenseEditorState,
    onAmountChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onPayeeChange: (String) -> Unit,
    onDateChange: (String) -> Unit,
    onOpenDatePicker: () -> Unit,
    onDescriptionChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ExpenseAmountField(
            amountInput = editor.amountInput,
            amountError = editor.amountError,
            onAmountChange = onAmountChange
        )
        CategorySelectorSection(editor = editor, onCategorySelect = onCategorySelect)
        OutlinedTextField(
            value = editor.payeeInput,
            onValueChange = onPayeeChange,
            label = { Text(stringResource(R.string.expenses_edit_payee_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        ExpenseDateRow(
            dateInput = editor.dateInput,
            dateError = editor.dateError,
            onDateChange = onDateChange,
            onOpenDatePicker = onOpenDatePicker
        )
        OutlinedTextField(
            value = editor.descriptionInput,
            onValueChange = onDescriptionChange,
            label = { Text(stringResource(R.string.expenses_edit_description_label)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        if (editor.saveError) {
            Text(
                text = stringResource(R.string.expenses_edit_save_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Button(
            onClick = onSave,
            enabled = !editor.isSaving,
            modifier = Modifier.fillMaxWidth().heightIn(min = EditorPrimaryButtonMinHeight)
        ) {
            Text(
                text =
                    stringResource(
                        if (editor.isSaving) R.string.expenses_edit_saving else R.string.expenses_edit_save
                    ),
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}

@Composable
private fun ExpenseAmountField(
    amountInput: String,
    amountError: Boolean,
    onAmountChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = amountInput,
        onValueChange = onAmountChange,
        label = { Text(stringResource(R.string.expenses_edit_amount_label)) },
        isError = amountError,
        supportingText =
            if (amountError) {
                { Text(stringResource(R.string.expenses_edit_amount_error)) }
            } else {
                null
            },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun ExpenseDateRow(
    dateInput: String,
    dateError: Boolean,
    onDateChange: (String) -> Unit,
    onOpenDatePicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        OutlinedTextField(
            value = dateInput,
            onValueChange = onDateChange,
            label = { Text(stringResource(R.string.expenses_edit_date_label)) },
            isError = dateError,
            supportingText =
                if (dateError) {
                    { Text(stringResource(R.string.expenses_edit_date_error)) }
                } else {
                    null
                },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        OutlinedButton(
            onClick = onOpenDatePicker,
            modifier = Modifier.padding(top = 8.dp).heightIn(min = 56.dp)
        ) {
            Text(stringResource(R.string.expenses_edit_pick_date))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySelectorSection(
    editor: ExpenseEditorState,
    onCategorySelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.expenses_edit_category_label),
            style = MaterialTheme.typography.titleMedium
        )
        if (editor.isOriginalCategoryDisabled &&
            editor.selectableCategories.none { it.id == editor.selectedCategoryId }
        ) {
            Text(
                text = stringResource(R.string.expenses_edit_category_disabled_note, editor.originalCategoryName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            editor.selectableCategories.forEach { category ->
                FilterChip(
                    selected = editor.selectedCategoryId == category.id,
                    onClick = { onCategorySelect(category.id) },
                    label = { Text(category.name, style = MaterialTheme.typography.bodyLarge) },
                    modifier = Modifier.heightIn(min = EditorTouchMinHeight)
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ExpenseEditorScreenPreview() {
    GastosTheme {
        ExpenseEditorScreen(
            editor =
                ExpenseEditorState(
                    expenseId = "exp-1",
                    originalOccurredAtMs = 1_797_700_000_000L,
                    amountInput = "25,50",
                    selectedCategoryId = "mercado_comida",
                    originalCategoryName = "Mercado/comida",
                    isOriginalCategoryDisabled = false,
                    selectableCategories = DefaultCategories.ALL,
                    payeeInput = "Tienda Central",
                    dateInput = "19/12/2026",
                    descriptionInput = "Pan y leche"
                ),
            onAmountChange = {},
            onCategorySelect = {},
            onPayeeChange = {},
            onDateChange = {},
            onCalendarDateSelect = {},
            onDescriptionChange = {},
            onSave = {},
            onCancel = {}
        )
    }
}
