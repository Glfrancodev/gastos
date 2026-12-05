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

/** Navegación mínima: Inicio y el diagnóstico de captura. Se reemplaza cuando haya más pantallas. */
@Composable
private fun GastosNavigation() {
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    if (showDiagnostics) {
        BackHandler { showDiagnostics = false }
        DiagnosticsRoute(onBack = { showDiagnostics = false })
    } else {
        HomeScreen(onOpenDiagnostics = { showDiagnostics = true })
    }
}
