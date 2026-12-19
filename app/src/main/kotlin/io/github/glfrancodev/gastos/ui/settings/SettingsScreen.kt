package io.github.glfrancodev.gastos.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

/**
 * Pantalla de Ajustes (plan, sección 3): bancas, capturas y diagnóstico avanzado (el asistente de
 * instalación llega en F2 tarea 6).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenBankApps: () -> Unit,
    onOpenCaptures: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.settings_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.Top
        ) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_bank_apps_title)) },
                supportingContent = { Text(stringResource(R.string.settings_bank_apps_subtitle)) },
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenBankApps)
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_captures_title)) },
                supportingContent = { Text(stringResource(R.string.settings_captures_subtitle)) },
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCaptures)
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_diagnostics_title)) },
                supportingContent = { Text(stringResource(R.string.settings_diagnostics_subtitle)) },
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDiagnostics)
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    GastosTheme {
        SettingsScreen(
            onOpenBankApps = {},
            onOpenCaptures = {},
            onOpenDiagnostics = {},
            onBack = {}
        )
    }
}
