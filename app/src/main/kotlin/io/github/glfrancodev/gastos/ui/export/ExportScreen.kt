package io.github.glfrancodev.gastos.ui.export

import android.app.Activity
import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.export.ExportSharing
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

private val MinTouchHeight = 48.dp
private val ProgressSize = 20.dp

/** Ajustes → Exportar capturas conectado a [ExportViewModel] y al selector de "Compartir". */
@Composable
fun ExportRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = remember(context) { context.applicationContext.appContainer }
    val factory =
        remember(container) {
            ExportViewModel.factory(
                captureRepository = container.captureRepository,
                exporter = container.captureExporter
            )
        }
    val viewModel: ExportViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val chooserTitle = stringResource(R.string.export_chooser_title)

    val phase = state.phase
    LaunchedEffect(phase) {
        if (phase is ExportPhase.ReadyToShare) {
            try {
                context.startActivity(ExportSharing.createShareIntent(context, phase.file, chooserTitle))
                viewModel.onShareLaunched()
            } catch (_: ActivityNotFoundException) {
                viewModel.onShareUnavailable()
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResumed() }
    // El ViewModel vive con la Activity (no hay NavHost): al salir de la pantalla, no al rotar, se cancela
    // la exportación y se descarta un zip listo que nunca se compartió.
    DisposableEffect(viewModel) {
        onDispose {
            if ((context as? Activity)?.isChangingConfigurations != true) viewModel.onScreenLeft()
        }
    }

    ExportScreen(
        state = state,
        onExport = viewModel::onExportClicked,
        onBack = onBack,
        modifier = modifier
    )
}

/**
 * Pantalla sin estado de exportación: cuántas capturas hay, el aviso de datos personales sin cifrar,
 * el botón "Exportar y compartir" y el progreso o el error.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(state: ExportUiState, onExport: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.export_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = MinTouchHeight)) {
                        Text(stringResource(R.string.settings_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ExportCountText(state.captureCount)
            PrivacyWarning()
            ExportActions(state, onExport)
            ExportMessages(state)
        }
    }
}

@Composable
private fun ExportCountText(captureCount: Int?) {
    val text =
        when (captureCount) {
            null -> stringResource(R.string.export_loading)
            0 -> stringResource(R.string.export_empty)
            else -> stringResource(R.string.export_count, captureCount)
        }
    Text(text = text, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun PrivacyWarning() {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.export_privacy_warning_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error
            )
            Text(
                text = stringResource(R.string.export_privacy_warning),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun ExportActions(state: ExportUiState, onExport: () -> Unit) {
    val phase = state.phase
    val exporting = phase is ExportPhase.Exporting
    val busy = exporting || phase is ExportPhase.ReadyToShare || phase is ExportPhase.Sharing
    val hasCaptures = (state.captureCount ?: 0) > 0
    Button(
        onClick = onExport,
        enabled = hasCaptures && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchHeight)
    ) {
        if (phase is ExportPhase.Exporting) {
            val label =
                if (phase.ocrTotal > 0) {
                    stringResource(R.string.export_ocr_progress, phase.ocrCurrent, phase.ocrTotal)
                } else {
                    stringResource(R.string.export_in_progress)
                }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(ProgressSize), strokeWidth = 2.dp)
                Text(label)
            }
        } else {
            Text(stringResource(R.string.export_action))
        }
    }
}

@Composable
private fun ExportMessages(state: ExportUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (state.phase is ExportPhase.Failed) {
            Text(
                text = stringResource(R.string.export_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (state.omittedFiles > 0) {
            Text(
                text = pluralStringResource(R.plurals.export_omitted, state.omittedFiles, state.omittedFiles),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Text(
            text = stringResource(R.string.export_temp_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ExportScreenPreview() {
    GastosTheme {
        ExportScreen(state = ExportUiState(captureCount = 12), onExport = {}, onBack = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun ExportScreenExportingPreview() {
    GastosTheme {
        ExportScreen(
            state = ExportUiState(captureCount = 12, phase = ExportPhase.Exporting(), omittedFiles = 2),
            onExport = {},
            onBack = {}
        )
    }
}
