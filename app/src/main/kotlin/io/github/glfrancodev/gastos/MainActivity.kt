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
        if (savedInstanceState == null) appContainer.processingScheduler.ensureDailyBackup()
        enableEdgeToEdge()
        setContent {
            GastosTheme {
                GastosNavigation()
            }
        }
    }

    /**
     * Abrir la app (o volver a ella desde Recientes, como en HiOS con la app bloqueada) es uno de los
     * disparadores del procesamiento (plan, sección 3). Pedirlo de más no apila corridas.
     */
    override fun onStart() {
        super.onStart()
        appContainer.processingScheduler.requestProcessing()
    }
}
