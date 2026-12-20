package io.github.glfrancodev.gastos.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

private val SettingsItemMinHeight = 64.dp
private val BackButtonMinHeight = 48.dp

/**
 * Settings screen (plan, section 3) with shortcuts to the installation wizard, bank apps,
 * categories, captures, artificial intelligence, export, and advanced diagnostics.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenSetupWizard: () -> Unit,
    onOpenBankApps: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenCaptures: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenExport: () -> Unit,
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
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = BackButtonMinHeight)
                    ) {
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
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Top
        ) {
            val shortcuts =
                listOf(
                    Shortcut(R.string.settings_setup_title, R.string.settings_setup_subtitle, onOpenSetupWizard),
                    Shortcut(R.string.settings_bank_apps_title, R.string.settings_bank_apps_subtitle, onOpenBankApps),
                    Shortcut(
                        R.string.settings_categories_title,
                        R.string.settings_categories_subtitle,
                        onOpenCategories
                    ),
                    Shortcut(R.string.settings_captures_title, R.string.settings_captures_subtitle, onOpenCaptures),
                    Shortcut(R.string.settings_ai_title, R.string.settings_ai_subtitle, onOpenAiSettings),
                    Shortcut(R.string.settings_export_title, R.string.settings_export_subtitle, onOpenExport),
                    Shortcut(
                        R.string.settings_diagnostics_title,
                        R.string.settings_diagnostics_subtitle,
                        onOpenDiagnostics
                    )
                )
            shortcuts.forEach { shortcut ->
                SettingsShortcutItem(
                    title = stringResource(shortcut.title),
                    subtitle = stringResource(shortcut.subtitle),
                    onClick = shortcut.onClick
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

private class Shortcut(@StringRes val title: Int, @StringRes val subtitle: Int, val onClick: () -> Unit)

@Composable
private fun SettingsShortcutItem(title: String, subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ListItem(
        supportingContent = { Text(subtitle) },
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = SettingsItemMinHeight)
                .clickable(onClick = onClick)
    ) {
        Text(title)
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    GastosTheme {
        SettingsScreen(
            onOpenSetupWizard = {},
            onOpenBankApps = {},
            onOpenCategories = {},
            onOpenCaptures = {},
            onOpenAiSettings = {},
            onOpenExport = {},
            onOpenDiagnostics = {},
            onBack = {}
        )
    }
}
