package io.github.glfrancodev.gastos.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.settings.AiSettings

internal val MinTouchHeight = 48.dp

@Composable
internal fun SectionTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun HelpText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun ApiKeySection(state: AiSettingsUiState, onSaveKey: (String) -> Unit, onDeleteKey: () -> Unit) {
    // `remember` a propósito, no `rememberTextFieldState()` (que guarda el texto con `rememberSaveable`):
    // la key tipeada no debe terminar en el estado restaurable.
    val typedKey = remember { TextFieldState() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.ai_settings_key_title))
        HelpText(stringResource(R.string.ai_settings_key_help))
        if (state.apiKey.loaded) {
            Text(
                text = stringResource(R.string.ai_settings_key_loaded, state.apiKey.lastFour.orEmpty()),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedButton(onClick = onDeleteKey, modifier = Modifier.heightIn(min = MinTouchHeight)) {
                Text(stringResource(R.string.ai_settings_key_delete))
            }
        } else if (state.isLoaded) {
            Text(stringResource(R.string.ai_settings_key_missing), style = MaterialTheme.typography.bodyLarge)
        }
        if (state.keySaveFailed) {
            Text(
                text = stringResource(R.string.ai_settings_key_save_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        OutlinedSecureTextField(
            state = typedKey,
            label = { Text(stringResource(R.string.ai_settings_key_field)) },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = {
                onSaveKey(typedKey.text.toString())
                typedKey.clearText()
            },
            enabled = typedKey.text.isNotBlank(),
            modifier = Modifier.heightIn(min = MinTouchHeight)
        ) {
            Text(stringResource(R.string.ai_settings_key_save))
        }
    }
}

@Composable
internal fun ModelsSection(settings: AiSettings, onSaveModels: (String, String) -> Unit) {
    var extraction by rememberSaveable(settings.extractionModel) { mutableStateOf(settings.extractionModel) }
    var transcription by rememberSaveable(settings.transcriptionModel) { mutableStateOf(settings.transcriptionModel) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.ai_settings_models_title))
        HelpText(stringResource(R.string.ai_settings_models_help))
        ModelField(
            label = stringResource(R.string.ai_settings_extraction_model),
            value = extraction,
            suggestions = AiSettings.EXTRACTION_MODEL_SUGGESTIONS,
            onChange = { extraction = it }
        )
        ModelField(
            label = stringResource(R.string.ai_settings_transcription_model),
            value = transcription,
            suggestions = AiSettings.TRANSCRIPTION_MODEL_SUGGESTIONS,
            onChange = { transcription = it }
        )
        Button(
            onClick = {
                // Un campo vacío vuelve al valor por defecto: se muestra así, aunque lo guardado no cambie.
                extraction = extraction.trim().ifEmpty { AiSettings.DEFAULT_EXTRACTION_MODEL }
                transcription = transcription.trim().ifEmpty { AiSettings.DEFAULT_TRANSCRIPTION_MODEL }
                onSaveModels(extraction, transcription)
            },
            modifier = Modifier.heightIn(min = MinTouchHeight)
        ) {
            Text(stringResource(R.string.ai_settings_models_save))
        }
    }
}

@Composable
internal fun ModelField(label: String, value: String, suggestions: List<String>, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEach { suggestion ->
                AssistChip(
                    onClick = { onChange(suggestion) },
                    label = { Text(suggestion) },
                    modifier = Modifier.heightIn(min = MinTouchHeight)
                )
            }
        }
    }
}

@Composable
internal fun EffortSection(selected: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.ai_settings_effort_title))
        HelpText(stringResource(R.string.ai_settings_effort_help))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiSettings.REASONING_EFFORTS.forEach { effort ->
                FilterChip(
                    selected = effort == selected,
                    onClick = { onSelect(effort) },
                    label = { Text(effort) },
                    modifier = Modifier.heightIn(min = MinTouchHeight)
                )
            }
        }
    }
}

@Composable
internal fun ConnectionSection(connection: ConnectionState, keyLoaded: Boolean, onTest: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.ai_settings_test_title))
        HelpText(stringResource(R.string.ai_settings_test_help))
        Button(
            onClick = onTest,
            enabled = keyLoaded && connection != ConnectionState.Testing,
            modifier = Modifier.heightIn(min = MinTouchHeight)
        ) {
            Text(stringResource(R.string.ai_settings_test_button))
        }
        Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            ConnectionStatus(connection)
        }
    }
}

@Composable
private fun ConnectionStatus(connection: ConnectionState) {
    when (connection) {
        ConnectionState.Idle -> Unit

        ConnectionState.Testing ->
            Text(stringResource(R.string.ai_settings_test_running), style = MaterialTheme.typography.bodyLarge)

        ConnectionState.Success ->
            Text(
                stringResource(R.string.ai_settings_test_ok),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary
            )

        is ConnectionState.Failure ->
            Text(
                text = failureText(connection),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error
            )
    }
}

@Composable
internal fun failureText(failure: ConnectionState.Failure): String {
    val base =
        stringResource(
            when (failure.reason) {
                ConnectionFailure.MISSING_KEY -> R.string.ai_settings_error_missing_key
                ConnectionFailure.INVALID_KEY_FORMAT -> R.string.ai_settings_error_key_format
                ConnectionFailure.UNAUTHORIZED -> R.string.ai_settings_error_unauthorized
                ConnectionFailure.QUOTA_EXCEEDED -> R.string.ai_settings_error_quota
                ConnectionFailure.RATE_LIMITED -> R.string.ai_settings_error_rate_limited
                ConnectionFailure.NETWORK -> R.string.ai_settings_error_network
                ConnectionFailure.TIMEOUT -> R.string.ai_settings_error_timeout
                ConnectionFailure.MODEL_NOT_FOUND -> R.string.ai_settings_error_model_not_found
                ConnectionFailure.REJECTED -> R.string.ai_settings_error_rejected
                ConnectionFailure.SERVER -> R.string.ai_settings_error_server
                ConnectionFailure.UNEXPECTED -> R.string.ai_settings_error_unexpected
            }
        )
    return if (failure.detail.isNullOrBlank()) base else "$base ${failure.detail}"
}
