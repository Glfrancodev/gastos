package io.github.glfrancodev.gastos.ui.captures

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.data.CaptureStatus

internal val CaptureActionMinHeight = 48.dp

@Composable
internal fun DeleteCaptureDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.captures_delete_dialog_title)) },
        text = { Text(stringResource(R.string.captures_delete_dialog_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.heightIn(min = CaptureActionMinHeight)
            ) {
                Text(stringResource(R.string.captures_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = CaptureActionMinHeight)) {
                Text(stringResource(R.string.captures_delete_cancel))
            }
        }
    )
}

@Composable
internal fun ReprocessOverwriteDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.captures_reprocess_dialog_title)) },
        text = { Text(stringResource(R.string.captures_reprocess_dialog_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = CaptureActionMinHeight)) {
                Text(stringResource(R.string.captures_reprocess_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = CaptureActionMinHeight)) {
                Text(stringResource(R.string.captures_reprocess_cancel))
            }
        }
    )
}

@Composable
internal fun CapturesNoticeBanner(notice: CapturesNotice, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val (message, isError) =
        when (notice) {
            CapturesNotice.QueuedForProcessing -> stringResource(R.string.captures_notice_queued) to false

            CapturesNotice.ReprocessCompleted -> stringResource(R.string.captures_notice_reprocess_done) to false

            is CapturesNotice.ReprocessBlocked ->
                stringResource(
                    R.string.captures_notice_reprocess_blocked,
                    stringResource(captureErrorMessageRes(notice.errorCode))
                ) to true

            is CapturesNotice.ReprocessWillRetry ->
                stringResource(
                    R.string.captures_notice_reprocess_will_retry,
                    stringResource(captureErrorMessageRes(notice.errorCode))
                ) to true

            is CapturesNotice.ReprocessFailed ->
                stringResource(
                    R.string.captures_notice_reprocess_failed,
                    stringResource(captureErrorMessageRes(notice.errorCode))
                ) to true

            CapturesNotice.ReprocessUnavailable ->
                stringResource(R.string.captures_notice_reprocess_unavailable) to true
        }
    CapturesBanner(message = message, isError = isError, onDismiss = onDismiss, modifier = modifier)
}

@Composable
internal fun CapturesBanner(message: String, isError: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val containerColor =
        if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val contentColor =
        if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        color = containerColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = CaptureActionMinHeight)) {
                Text(text = stringResource(R.string.captures_dismiss_error), color = contentColor)
            }
        }
    }
}

@Composable
internal fun CaptureStatusBadge(status: CaptureStatus, modifier: Modifier = Modifier) {
    val labelRes =
        when (status) {
            CaptureStatus.PENDING -> R.string.captures_status_pending
            CaptureStatus.PROCESSING -> R.string.captures_status_processing
            CaptureStatus.DONE -> R.string.captures_status_done
            CaptureStatus.FAILED -> R.string.captures_status_failed
        }
    val containerColor =
        when (status) {
            CaptureStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
            CaptureStatus.DONE -> MaterialTheme.colorScheme.primaryContainer
            CaptureStatus.PENDING, CaptureStatus.PROCESSING -> MaterialTheme.colorScheme.secondaryContainer
        }
    val contentColor =
        when (status) {
            CaptureStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
            CaptureStatus.DONE -> MaterialTheme.colorScheme.onPrimaryContainer
            CaptureStatus.PENDING, CaptureStatus.PROCESSING -> MaterialTheme.colorScheme.onSecondaryContainer
        }

    Surface(modifier = modifier, color = containerColor, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaptureActionsRow(
    item: CaptureItemUi,
    effectiveStatus: CaptureStatus,
    originLabel: String,
    onTogglePlayAudio: () -> Unit,
    onRetry: () -> Unit,
    onReprocess: () -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val deleteDescription = stringResource(R.string.captures_delete_cd, originLabel, item.formattedDateTime)

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (item.hasAudio) {
            CaptureAudioButton(item = item, originLabel = originLabel, onTogglePlayAudio = onTogglePlayAudio)
        } else {
            Text(
                text = stringResource(R.string.captures_no_audio),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }

        if (effectiveStatus == CaptureStatus.FAILED) {
            val retryDescription = stringResource(R.string.captures_retry_cd, originLabel, item.formattedDateTime)
            OutlinedButton(
                onClick = onRetry,
                modifier =
                    Modifier
                        .heightIn(min = CaptureActionMinHeight)
                        .semantics { contentDescription = retryDescription }
            ) {
                Text(stringResource(R.string.captures_retry))
            }
        }

        if (effectiveStatus == CaptureStatus.DONE) {
            val reprocessDescription =
                stringResource(R.string.captures_reprocess_cd, originLabel, item.formattedDateTime)
            OutlinedButton(
                onClick = onReprocess,
                enabled = !item.isReprocessing,
                modifier =
                    Modifier
                        .heightIn(min = CaptureActionMinHeight)
                        .semantics { contentDescription = reprocessDescription }
            ) {
                Text(stringResource(R.string.captures_reprocess))
            }
        }

        TextButton(
            onClick = onRequestDelete,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier =
                Modifier
                    .heightIn(min = CaptureActionMinHeight)
                    .semantics { contentDescription = deleteDescription }
        ) {
            Text(stringResource(R.string.captures_delete))
        }
    }
}

@Composable
private fun CaptureAudioButton(
    item: CaptureItemUi,
    originLabel: String,
    onTogglePlayAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label =
        when {
            item.isPlaying -> stringResource(R.string.captures_stop_audio)

            item.audioDurationSeconds != null ->
                stringResource(R.string.captures_play_audio_duration, item.audioDurationSeconds)

            else -> stringResource(R.string.captures_play_audio)
        }
    val audioDescription =
        when {
            item.isPlaying ->
                stringResource(R.string.captures_stop_audio_cd, originLabel, item.formattedDateTime)

            item.audioDurationSeconds != null ->
                stringResource(
                    R.string.captures_play_audio_duration_cd,
                    originLabel,
                    item.formattedDateTime,
                    item.audioDurationSeconds
                )

            else ->
                stringResource(R.string.captures_play_audio_cd, originLabel, item.formattedDateTime)
        }
    FilledTonalButton(
        onClick = onTogglePlayAudio,
        modifier =
            modifier
                .heightIn(min = CaptureActionMinHeight)
                .semantics { contentDescription = audioDescription }
    ) {
        Text(label)
    }
}
