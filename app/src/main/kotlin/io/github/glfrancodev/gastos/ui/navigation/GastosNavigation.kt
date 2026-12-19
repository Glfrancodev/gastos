package io.github.glfrancodev.gastos.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.glfrancodev.gastos.ui.captures.CapturesRoute
import io.github.glfrancodev.gastos.ui.diagnostics.DiagnosticsRoute
import io.github.glfrancodev.gastos.ui.home.HomeRoute
import io.github.glfrancodev.gastos.ui.settings.BankAppsRoute
import io.github.glfrancodev.gastos.ui.settings.SettingsScreen

/**
 * Top-level destinations of the app. A flat enum with explicit [parent] links keeps navigation
 * simple and dependency-free (YAGNI, plan principle 5) while supporting the full Inicio / Ajustes
 * hierarchy.
 */
private enum class GastosDestination(val parent: GastosDestination?) {
    HOME(parent = null),
    SETTINGS(parent = HOME),
    BANK_APPS(parent = SETTINGS),
    CAPTURES(parent = SETTINGS),
    DIAGNOSTICS(parent = SETTINGS)
}

/**
 * Root navigation graph for Inicio and Ajustes (Bancas, Capturas, Diagnóstico avanzado).
 */
@Composable
fun GastosNavigation(modifier: Modifier = Modifier) {
    var destination by rememberSaveable { mutableStateOf(GastosDestination.HOME) }
    val parent = destination.parent
    if (parent != null) {
        BackHandler { destination = parent }
    }

    when (destination) {
        GastosDestination.HOME ->
            HomeRoute(
                onOpenSettings = { destination = GastosDestination.SETTINGS },
                modifier = modifier
            )

        GastosDestination.SETTINGS ->
            SettingsScreen(
                onOpenBankApps = { destination = GastosDestination.BANK_APPS },
                onOpenCaptures = { destination = GastosDestination.CAPTURES },
                onOpenDiagnostics = { destination = GastosDestination.DIAGNOSTICS },
                onBack = { destination = GastosDestination.HOME },
                modifier = modifier
            )

        GastosDestination.BANK_APPS ->
            BankAppsRoute(
                onBack = { destination = GastosDestination.SETTINGS },
                modifier = modifier
            )

        GastosDestination.CAPTURES ->
            CapturesRoute(
                onBack = { destination = GastosDestination.SETTINGS },
                modifier = modifier
            )

        GastosDestination.DIAGNOSTICS ->
            DiagnosticsRoute(
                onBack = { destination = GastosDestination.SETTINGS },
                modifier = modifier
            )
    }
}
