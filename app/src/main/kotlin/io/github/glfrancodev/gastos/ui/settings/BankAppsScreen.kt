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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.settings.BankApp
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.PackageManagerInstalledAppsProvider
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

@Composable
private fun rememberBankAppsRepository(): BankAppsRepository {
    val context = LocalContext.current.applicationContext
    return remember(context) { context.appContainer.bankAppsRepository }
}

/** Pantalla Ajustes → Bancas conectada al [BankAppsViewModel]. */
@Composable
fun BankAppsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    repository: BankAppsRepository = rememberBankAppsRepository()
) {
    val context = LocalContext.current.applicationContext
    val factory =
        remember(context, repository) {
            BankAppsViewModel.factory(
                repository = repository,
                installedAppsProvider = PackageManagerInstalledAppsProvider(context)
            )
        }
    val bankAppsViewModel: BankAppsViewModel = viewModel(factory = factory)
    val state by bankAppsViewModel.uiState.collectAsStateWithLifecycle()

    // Refresca la lista cada vez que se entra o se vuelve a la pantalla (por ejemplo, tras
    // instalar una banca) y limpia la búsqueda al salir.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        bankAppsViewModel.refreshInstalledApps()
    }
    DisposableEffect(bankAppsViewModel) {
        onDispose { bankAppsViewModel.onQueryChange("") }
    }

    BankAppsScreen(
        state = state,
        onQueryChange = bankAppsViewModel::onQueryChange,
        onToggleBankApp = bankAppsViewModel::onToggleBankApp,
        onResetToDefaults = bankAppsViewModel::onResetToDefaults,
        onRetry = bankAppsViewModel::refreshInstalledApps,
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
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showResetDialog by rememberSaveable { mutableStateOf(false) }

    if (showResetDialog) {
        ResetBankAppsDialog(
            onConfirm = {
                showResetDialog = false
                onResetToDefaults()
            },
            onDismiss = { showResetDialog = false }
        )
    }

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
                    TextButton(onClick = { showResetDialog = true }) {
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
                showCount = !state.isLoading && !state.loadError,
                onQueryChange = onQueryChange
            )
            BankAppsContent(
                state = state,
                onToggleBankApp = onToggleBankApp,
                onRetry = onRetry
            )
        }
    }
}

@Composable
private fun ResetBankAppsDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bank_apps_reset_dialog_title)) },
        text = { Text(stringResource(R.string.bank_apps_reset_dialog_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.bank_apps_reset))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.bank_apps_reset_cancel))
            }
        }
    )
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
    onRetry: () -> Unit,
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

        state.loadError -> BankAppsErrorState(onRetry = onRetry, modifier = modifier)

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
private fun BankAppsErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.bank_apps_load_error),
                style = MaterialTheme.typography.bodyLarge
            )
            Button(onClick = onRetry) {
                Text(stringResource(R.string.bank_apps_retry))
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
            onRetry = {},
            onBack = {}
        )
    }
}
