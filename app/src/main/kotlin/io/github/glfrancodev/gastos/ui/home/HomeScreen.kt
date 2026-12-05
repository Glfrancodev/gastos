package io.github.glfrancodev.gastos.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.ui.theme.GastosTheme

/**
 * Pantalla de inicio. Por ahora presenta la app y lleva al diagnóstico de captura (spike de F1);
 * desde F2 muestra el estado del botón y desde F5, cuánto se gastó en la semana.
 */
@Composable
fun HomeScreen(onOpenDiagnostics: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(modifier = modifier) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.displayMedium
            )
            Text(
                text = stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            TextButton(onClick = onOpenDiagnostics) {
                Text(stringResource(R.string.home_open_diagnostics))
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    GastosTheme {
        HomeScreen(onOpenDiagnostics = {})
    }
}
