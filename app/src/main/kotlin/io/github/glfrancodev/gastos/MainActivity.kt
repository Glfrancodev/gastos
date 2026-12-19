package io.github.glfrancodev.gastos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.glfrancodev.gastos.ui.diagnostics.DiagnosticsRoute
import io.github.glfrancodev.gastos.ui.home.HomeScreen
import io.github.glfrancodev.gastos.ui.settings.BankAppsRoute
import io.github.glfrancodev.gastos.ui.settings.SettingsScreen
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

/** Única actividad de la app: aloja la UI en Compose. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GastosTheme {
                GastosNavigation()
            }
        }
    }
}

private enum class Destination {
    HOME,
    DIAGNOSTICS,
    SETTINGS,
    BANK_APPS
}

/**
 * Navegación mínima: Inicio, Ajustes (con Bancas) y el diagnóstico de captura. Se reemplaza con la
 * navegación completa en F2 tarea 5.
 */
@Composable
private fun GastosNavigation() {
    var destination by rememberSaveable { mutableStateOf(Destination.HOME) }
    when (destination) {
        Destination.HOME ->
            HomeScreen(
                onOpenDiagnostics = { destination = Destination.DIAGNOSTICS },
                onOpenSettings = { destination = Destination.SETTINGS }
            )

        Destination.DIAGNOSTICS -> {
            BackHandler { destination = Destination.HOME }
            DiagnosticsRoute(onBack = { destination = Destination.HOME })
        }

        Destination.SETTINGS -> {
            BackHandler { destination = Destination.HOME }
            SettingsScreen(
                onOpenBankApps = { destination = Destination.BANK_APPS },
                onBack = { destination = Destination.HOME }
            )
        }

        Destination.BANK_APPS -> {
            BackHandler { destination = Destination.SETTINGS }
            BankAppsRoute(onBack = { destination = Destination.SETTINGS })
        }
    }
}
