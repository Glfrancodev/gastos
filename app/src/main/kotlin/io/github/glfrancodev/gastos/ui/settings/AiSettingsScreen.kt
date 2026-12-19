package io.github.glfrancodev.gastos.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.settings.AiSettings
import io.github.glfrancodev.gastos.settings.ApiKeyStatus
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

/** Pantalla Ajustes → Inteligencia artificial conectada al [AiSettingsViewModel]. */
@Composable
fun AiSettingsRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val factory =
        remember(context) {
            val container = context.appContainer
            AiSettingsViewModel.factory(
                apiKeys = container.apiKeyRepository,
                settingsStore = container.aiSettingsStore,
                client = container.openAiClient
            )
        }
    val viewModel: AiSettingsViewModel = viewModel(factory = factory)
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    AiSettingsScreen(
        state = state,
        onSaveKey = viewModel::onSaveKey,
        onDeleteKey = viewModel::onDeleteKey,
        onSaveModels = viewModel::onSaveModels,
        onSelectEffort = viewModel::onSelectEffort,
        onTestConnection = viewModel::onTestConnection,
        onBack = onBack,
        modifier = modifier
    )
}

/**
 * Pantalla sin estado de la configuración de IA ("lo tuyo", no de la usuaria principal): API key,
 * modelos, esfuerzo de razonamiento y "Probar conexión". La key tipeada vive solo en esta pantalla, no
 * se restaura con el estado guardado y se borra del campo apenas se guarda.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(
    state: AiSettingsUiState,
    onSaveKey: (String) -> Unit,
    onDeleteKey: () -> Unit,
    onSaveModels: (extractionModel: String, transcriptionModel: String) -> Unit,
    onSelectEffort: (String) -> Unit,
    onTestConnection: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ai_settings_title)) },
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
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            ApiKeySection(state, onSaveKey, onDeleteKey)
            ModelsSection(state.settings, onSaveModels)
            EffortSection(state.settings.reasoningEffort, onSelectEffort)
            ConnectionSection(state.connection, state.apiKey.loaded, onTestConnection)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AiSettingsScreenPreview() {
    GastosTheme {
        AiSettingsScreen(
            state = AiSettingsUiState(apiKey = ApiKeyStatus(true, "abcd"), connection = ConnectionState.Success),
            onSaveKey = {},
            onDeleteKey = {},
            onSaveModels = { _, _ -> },
            onSelectEffort = {},
            onTestConnection = {},
            onBack = {}
        )
    }
}
