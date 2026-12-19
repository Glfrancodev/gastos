package io.github.glfrancodev.gastos.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.settings.BankApp
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.PackageManagerInstalledAppsProvider
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

/** Pantalla Ajustes → Bancas conectada al [BankAppsViewModel]. */
@Composable
fun BankAppsRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val factory =
        remember(context) {
            BankAppsViewModel.factory(
                repository = BankAppsRepository.from(context),
                installedAppsProvider = PackageManagerInstalledAppsProvider(context)
            )
        }
    val bankAppsViewModel: BankAppsViewModel = viewModel(factory = factory)
    val state by bankAppsViewModel.uiState.collectAsStateWithLifecycle()

    BankAppsScreen(
        state = state,
        onQueryChange = bankAppsViewModel::onQueryChange,
        onToggleBankApp = bankAppsViewModel::onToggleBankApp,
        onResetToDefaults = bankAppsViewModel::onResetToDefaults,
        onBack = onBack,
        modifier = modifier
    )
}

/**
 * Pantalla sin estado para elegir qué apps instaladas cuentan como bancas (plan, sección 3, D15).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankAppsScreen(
    state: BankAppsUiState,
    onQueryChange: (String) -> Unit,
    onToggleBankApp: (packageName: String, enabled: Boolean) -> Unit,
    onResetToDefaults: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bank_apps_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.settings_back))
                    }
                },
                actions = {
                    TextButton(onClick = onResetToDefaults) {
                        Text(stringResource(R.string.bank_apps_reset))
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            BankAppsHeader(
                query = state.query,
                enabledCount = state.enabledCount,
                showCount = !state.isLoading,
                onQueryChange = onQueryChange
            )
            BankAppsContent(state = state, onToggleBankApp = onToggleBankApp)
        }
    }
}

@Composable
private fun BankAppsHeader(
    query: String,
    enabledCount: Int,
    showCount: Boolean,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.bank_apps_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.bank_apps_search_placeholder)) },
            singleLine = true,
            trailingIcon =
                if (query.isNotEmpty()) {
                    {
                        TextButton(onClick = { onQueryChange("") }) {
                            Text(stringResource(R.string.bank_apps_clear_search))
                        }
                    }
                } else {
                    null
                },
            modifier = Modifier.fillMaxWidth()
        )
        if (showCount) {
            Text(
                text = pluralStringResource(R.plurals.bank_apps_selected_count, enabledCount, enabledCount),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun BankAppsContent(
    state: BankAppsUiState,
    onToggleBankApp: (packageName: String, enabled: Boolean) -> Unit,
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
                    Text(stringResource(R.string.bank_apps_loading))
                }
            }
        }

        state.apps.isEmpty() -> {
            Box(
                modifier = modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                val message =
                    if (state.query.isNotBlank()) {
                        R.string.bank_apps_no_matches
                    } else {
                        R.string.bank_apps_empty
                    }
                Text(text = stringResource(message), style = MaterialTheme.typography.bodyLarge)
            }
        }

        else -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(state.apps, key = { it.packageName }) { app ->
                    BankAppRow(
                        app = app,
                        onToggle = { enabled -> onToggleBankApp(app.packageName, enabled) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun BankAppRow(app: BankApp, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(value = app.enabled, role = Role.Switch, onValueChange = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = app.displayName, style = MaterialTheme.typography.titleMedium)
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = app.enabled, onCheckedChange = null)
    }
}

@Preview(showBackground = true)
@Composable
private fun BankAppsScreenPreview() {
    GastosTheme {
        BankAppsScreen(
            state =
                BankAppsUiState(
                    apps =
                        listOf(
                            BankApp("com.bancosol.altoke", "Altoke", enabled = true),
                            BankApp("com.bancounion.unimovilplus", "UNImóvil Plus", enabled = true),
                            BankApp("com.whatsapp", "WhatsApp", enabled = false)
                        ),
                    enabledCount = 2,
                    isLoading = false
                ),
            onQueryChange = {},
            onToggleBankApp = { _, _ -> },
            onResetToDefaults = {},
            onBack = {}
        )
    }
}
