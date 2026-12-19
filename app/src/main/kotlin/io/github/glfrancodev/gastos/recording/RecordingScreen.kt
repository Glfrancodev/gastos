package io.github.glfrancodev.gastos.recording

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private const val MS_PER_SECOND = 1_000L
private val DoneButtonHeight = 72.dp
private val DoneButtonMinHeight = 64.dp
private val CancelButtonHeight = 48.dp
private val MicIconSize = 72.dp

/** Pantallita translúcida con el micrófono grande, "Listo" y un "Cancelar" chico. Sin estado propio. */
@Composable
fun RecordingScreen(
    state: RecordingScreenState,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.padding(24.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            when (state) {
                is RecordingScreenState.Recording -> RecordingContent(state, onDone, onCancel)

                RecordingScreenState.Saved ->
                    Message(stringResource(R.string.recording_saved), MaterialTheme.colorScheme.primary)

                RecordingScreenState.MicPermissionMissing ->
                    ErrorContent(stringResource(R.string.recording_mic_permission_missing), onClose)

                RecordingScreenState.RecorderFailed ->
                    ErrorContent(stringResource(R.string.recording_failed), onClose)

                RecordingScreenState.Closed -> Spacer(Modifier.size(1.dp))
            }
        }
    }
}

@Composable
private fun RecordingContent(state: RecordingScreenState.Recording, onDone: () -> Unit, onCancel: () -> Unit) {
    CardColumn {
        Icon(
            painter = painterResource(R.drawable.ic_mic),
            contentDescription = stringResource(R.string.recording_mic_description),
            modifier = Modifier.size(MicIconSize),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            text = stringResource(R.string.recording_listening),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(
                R.string.recording_elapsed,
                (state.elapsedMs / MS_PER_SECOND).toInt(),
                (state.maxMs / MS_PER_SECOND).toInt()
            ),
            style = MaterialTheme.typography.titleMedium
        )
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = DoneButtonHeight)) {
            Text(text = stringResource(R.string.recording_done), style = MaterialTheme.typography.headlineSmall)
        }
        TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = CancelButtonHeight)) {
            Text(text = stringResource(R.string.recording_cancel))
        }
    }
}

@Composable
private fun Message(text: String, color: Color) {
    CardColumn { MessageText(text, color) }
}

@Composable
private fun MessageText(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        color = color,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun CardColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content
    )
}

@Composable
private fun ErrorContent(text: String, onClose: () -> Unit) {
    CardColumn {
        MessageText(text, MaterialTheme.colorScheme.error)
        Button(onClick = onClose, modifier = Modifier.heightIn(min = DoneButtonMinHeight)) {
            Text(text = stringResource(R.string.recording_close))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun RecordingScreenRecordingPreview() {
    GastosTheme {
        RecordingScreen(RecordingScreenState.Recording(7_000, 30_000), onDone = {}, onCancel = {}, onClose = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun RecordingScreenSavedPreview() {
    GastosTheme {
        RecordingScreen(RecordingScreenState.Saved, onDone = {}, onCancel = {}, onClose = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun RecordingScreenNoMicPreview() {
    GastosTheme {
        RecordingScreen(RecordingScreenState.MicPermissionMissing, onDone = {}, onCancel = {}, onClose = {})
    }
}
