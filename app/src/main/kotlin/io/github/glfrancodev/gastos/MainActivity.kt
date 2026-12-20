package io.github.glfrancodev.gastos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.glfrancodev.gastos.ui.navigation.GastosNavigation
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

/** Única actividad de la app: aloja la UI en Compose. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Abrir la app es uno de los disparadores del procesamiento (plan, sección 3); rotar no cuenta.
        if (savedInstanceState == null) {
            appContainer.processingScheduler.run {
                ensureDailyBackup()
                requestProcessing()
            }
        }
        enableEdgeToEdge()
        setContent {
            GastosTheme {
                GastosNavigation()
            }
        }
    }
}
