package io.github.glfrancodev.gastos.ui.expenses

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.data.PaymentMethod

internal val ExpenseActionMinHeight = 48.dp

@Composable
internal fun ExpensesAudioErrorBanner(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.expenses_audio_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                Text(
                    text = stringResource(R.string.expenses_dialog_close),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
internal fun ExpenseCard(
    item: ExpenseItemUi,
    onTogglePlayAudio: () -> Unit,
    onViewCapture: () -> Unit,
    onViewTranscript: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExpenseCardHeader(item = item)
            ExpenseCardBadges(categoryName = item.categoryName, editedByUser = item.editedByUser)
            if (item.payee != null) {
                Text(text = item.payee, style = MaterialTheme.typography.titleMedium)
            }
            if (item.description.isNotEmpty()) {
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ExpenseCaptureInspectionRow(
                item = item,
                onViewCapture = onViewCapture,
                onTogglePlayAudio = onTogglePlayAudio,
                onViewTranscript = onViewTranscript
            )
            ExpenseCardActions(onEdit = onEdit, onDelete = onDelete)
        }
    }
}

@Composable
private fun ExpenseCardHeader(item: ExpenseItemUi, modifier: Modifier = Modifier) {
    val paymentLabel =
        stringResource(
            when (item.paymentMethod) {
                PaymentMethod.QR -> R.string.expenses_payment_qr
                PaymentMethod.CASH -> R.string.expenses_payment_cash
            }
        )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = item.formattedAmount,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "${item.formattedDate} · $paymentLabel",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpenseCardBadges(categoryName: String, editedByUser: Boolean, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
            Text(
                text = categoryName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        if (editedByUser) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(6.dp)) {
                Text(
                    text = stringResource(R.string.expenses_edited_badge),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ExpenseCardActions(onEdit: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledTonalButton(onClick = onEdit, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
            Text(stringResource(R.string.expenses_edit), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
            onClick = onDelete,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.heightIn(min = ExpenseActionMinHeight)
        ) {
            Text(stringResource(R.string.expenses_delete), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpenseCaptureInspectionRow(
    item: ExpenseItemUi,
    onViewCapture: () -> Unit,
    onTogglePlayAudio: () -> Unit,
    onViewTranscript: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasAnyInspection = item.screenshotFile != null || item.hasAudio || item.transcriptText != null
    if (!hasAnyInspection) return

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (item.screenshotFile != null) {
            OutlinedButton(onClick = onViewCapture, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                Text(stringResource(R.string.expenses_view_capture))
            }
        }
        if (item.hasAudio) {
            val audioLabel =
                when {
                    item.isPlayingAudio -> stringResource(R.string.expenses_stop_audio)

                    item.audioDurationSeconds != null ->
                        stringResource(R.string.expenses_play_audio_duration, item.audioDurationSeconds)

                    else -> stringResource(R.string.expenses_play_audio)
                }
            OutlinedButton(onClick = onTogglePlayAudio, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                Text(audioLabel)
            }
        }
        if (item.transcriptText != null) {
            OutlinedButton(onClick = onViewTranscript, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                Text(stringResource(R.string.expenses_view_transcript))
            }
        }
    }
}

@Composable
internal fun DeleteExpenseDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.expenses_delete_dialog_title)) },
        text = { Text(stringResource(R.string.expenses_delete_dialog_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.heightIn(min = ExpenseActionMinHeight)
            ) {
                Text(stringResource(R.string.expenses_delete_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                Text(stringResource(R.string.expenses_delete_cancel))
            }
        }
    )
}

private sealed interface ReceiptImageState {
    data object Loading : ReceiptImageState

    data class Loaded(val bitmap: Bitmap) : ReceiptImageState

    data object Missing : ReceiptImageState
}

@Composable
internal fun CaptureImageDialog(
    fileName: String,
    loadReceiptImage: suspend (fileName: String) -> Bitmap?,
    onDismiss: () -> Unit
) {
    val currentLoader by rememberUpdatedState(loadReceiptImage)
    val imageState by produceState<ReceiptImageState>(initialValue = ReceiptImageState.Loading, key1 = fileName) {
        val loaded = currentLoader(fileName)
        value = if (loaded != null) ReceiptImageState.Loaded(loaded) else ReceiptImageState.Missing
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.expenses_capture_dialog_title)) },
        text = {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 460.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                when (val current = imageState) {
                    ReceiptImageState.Loading -> Text(stringResource(R.string.expenses_capture_loading))

                    is ReceiptImageState.Loaded -> {
                        val imageBitmap = remember(current.bitmap) { current.bitmap.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = stringResource(R.string.expenses_capture_image_description),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    ReceiptImageState.Missing ->
                        Text(
                            text = stringResource(R.string.expenses_capture_missing),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp)
                        )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                Text(stringResource(R.string.expenses_dialog_close))
            }
        }
    )
}

@Composable
internal fun TranscriptDialog(transcriptText: String, onDismiss: () -> Unit) {
    val body = transcriptText.trim().ifEmpty { stringResource(R.string.expenses_transcript_empty) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.expenses_transcript_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(text = body, style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ExpenseActionMinHeight)) {
                Text(stringResource(R.string.expenses_dialog_close))
            }
        }
    )
}
