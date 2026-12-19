package io.github.glfrancodev.gastos.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.glfrancodev.gastos.ui.captures.CapturesRoute
import io.github.glfrancodev.gastos.ui.diagnostics.DiagnosticsRoute
import io.github.glfrancodev.gastos.ui.home.HomeRoute
import io.github.glfrancodev.gastos.ui.settings.BankAppsRoute
import io.github.glfrancodev.gastos.ui.settings.SettingsScreen
import io.github.glfrancodev.gastos.ui.setup.SetupWizardRoute

/**
 * Top-level destinations of the app. A small saveable back stack keeps navigation simple and
 * dependency-free (YAGNI, plan principle 5) while allowing Bank Apps to return cleanly to either
 * Settings or the Setup Wizard, and the Setup Wizard to return to either Home or Settings.
 */
private enum class GastosDestination {
    HOME,
    SETTINGS,
    SETUP_WIZARD,
    BANK_APPS,
    CAPTURES,
    DIAGNOSTICS
}

private val BackStackSaver =
    listSaver<List<GastosDestination>, String>(
        save = { stack -> stack.map { it.name } },
        restore = { names ->
            names
                .mapNotNull { name -> GastosDestination.entries.firstOrNull { it.name == name } }
                .ifEmpty { listOf(GastosDestination.HOME) }
        }
    )

/**
 * Root navigation graph for Inicio and Ajustes (Asistente de instalación, Bancas, Capturas,
 * Diagnóstico avanzado).
 */
@Composable
fun GastosNavigation(modifier: Modifier = Modifier) {
    var backStack by rememberSaveable(stateSaver = BackStackSaver) {
        mutableStateOf(listOf(GastosDestination.HOME))
    }

    fun navigateTo(destination: GastosDestination) {
        if (backStack.lastOrNull() != destination) {
            backStack = backStack + destination
        }
    }

    fun navigateBack() {
        if (backStack.size > 1) {
            backStack = backStack.dropLast(1)
        }
    }

    if (backStack.size > 1) {
        BackHandler(onBack = ::navigateBack)
    }

    when (backStack.lastOrNull() ?: GastosDestination.HOME) {
        GastosDestination.HOME ->
            HomeRoute(
                onOpenSetupWizard = { navigateTo(GastosDestination.SETUP_WIZARD) },
                onOpenSettings = { navigateTo(GastosDestination.SETTINGS) },
                modifier = modifier
            )

        GastosDestination.SETTINGS ->
            SettingsScreen(
                onOpenSetupWizard = { navigateTo(GastosDestination.SETUP_WIZARD) },
                onOpenBankApps = { navigateTo(GastosDestination.BANK_APPS) },
                onOpenCaptures = { navigateTo(GastosDestination.CAPTURES) },
                onOpenDiagnostics = { navigateTo(GastosDestination.DIAGNOSTICS) },
                onBack = ::navigateBack,
                modifier = modifier
            )

        GastosDestination.SETUP_WIZARD ->
            SetupWizardRoute(
                onOpenBankApps = { navigateTo(GastosDestination.BANK_APPS) },
                onBack = ::navigateBack,
                modifier = modifier
            )

        GastosDestination.BANK_APPS ->
            BankAppsRoute(
                onBack = ::navigateBack,
                modifier = modifier
            )

        GastosDestination.CAPTURES ->
            CapturesRoute(
                onBack = ::navigateBack,
                modifier = modifier
            )

        GastosDestination.DIAGNOSTICS ->
            DiagnosticsRoute(
                onBack = ::navigateBack,
                modifier = modifier
            )
    }
}
