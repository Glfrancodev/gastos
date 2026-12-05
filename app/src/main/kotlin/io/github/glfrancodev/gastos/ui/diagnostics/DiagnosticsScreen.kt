package io.github.glfrancodev.gastos.ui.diagnostics

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.capture.CaptureAttempt
import io.github.glfrancodev.gastos.capture.CaptureDiagnostics
import io.github.glfrancodev.gastos.capture.ScreenshotError
import io.github.glfrancodev.gastos.capture.ScreenshotSummary
import io.github.glfrancodev.gastos.ui.theme.GastosTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Cuántos caracteres del texto leído se muestran antes de expandirlo. */
private const val TEXT_SAMPLE_CHARS = 300

private const val PERCENT = 100

private val TimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

/** Diagnóstico de captura (spike de F1) conectado al registro en memoria. */
@Composable
fun DiagnosticsRoute(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val attempts by CaptureDiagnostics.attempts.collectAsStateWithLifecycle()
    val serviceConnected by CaptureDiagnostics.serviceConnected.collectAsStateWithLifecycle()
    val context = LocalContext.current
    DiagnosticsScreen(
        attempts = attempts,
        serviceConnected = serviceConnected,
        onOpenAccessibilitySettings = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        },
        onClear = CaptureDiagnostics::clear,
        onBack = onBack,
        modifier = modifier
    )
}

/**
 * Lista de los últimos intentos de captura: app en pantalla, resultado de la captura con su
 * miniatura y texto leído. Sin diseño: es una herramienta para medir.
 */
@Composable
fun DiagnosticsScreen(
    attempts: List<CaptureAttempt>,
    serviceConnected: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(modifier = modifier) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.diagnostics_title),
                    style = MaterialTheme.typography.headlineSmall
                )
            }
            item {
                Text(
                    text =
                        if (serviceConnected) {
                            stringResource(R.string.diagnostics_service_on, CaptureDiagnostics.MAX_ATTEMPTS)
                        } else {
                            stringResource(R.string.diagnostics_service_off)
                        }
                )
            }
            item {
                Button(onClick = onOpenAccessibilitySettings) {
                    Text(stringResource(R.string.diagnostics_open_settings))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.diagnostics_back)) }
                    TextButton(onClick = onClear) { Text(stringResource(R.string.diagnostics_clear)) }
                }
            }
            if (attempts.isEmpty()) {
                item { Text(stringResource(R.string.diagnostics_empty)) }
            }
            items(attempts, key = { it.id }) { attempt ->
                HorizontalDivider()
                AttemptItem(attempt)
            }
        }
    }
}

@Composable
private fun AttemptItem(attempt: CaptureAttempt, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val time = TimeFormat.format(Instant.ofEpochMilli(attempt.atMillis).atZone(ZoneId.systemDefault()))
        val app = attempt.foregroundPackage ?: stringResource(R.string.diagnostics_no_app)
        Text(text = "$time · $app", style = MaterialTheme.typography.titleSmall)
        ScreenshotLine(attempt.screenshot, attempt.screenshotMs)
        val screenshot = attempt.screenshot
        if (screenshot is ScreenshotSummary.Captured) {
            val image = remember(screenshot) { screenshot.thumbnail.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = stringResource(R.string.diagnostics_thumbnail),
                modifier = Modifier.height(240.dp)
            )
        }
        ScreenTextBlock(attempt.screenText, attempt.textReadMs)
    }
}

@Composable
private fun ScreenshotLine(screenshot: ScreenshotSummary, elapsedMs: Long, modifier: Modifier = Modifier) {
    val ms = elapsedMs.toInt()
    val text =
        when (screenshot) {
            is ScreenshotSummary.Captured ->
                stringResource(
                    R.string.diagnostics_screenshot_ok,
                    screenshot.width,
                    screenshot.height,
                    (screenshot.blackRatio * PERCENT).roundToInt(),
                    ms
                )

            is ScreenshotSummary.Failed -> {
                val code =
                    screenshot.code?.let { stringResource(R.string.diagnostics_code, it) }
                        ?: stringResource(R.string.diagnostics_no_code)
                val format =
                    when (screenshot.error) {
                        ScreenshotError.SECURE_WINDOW -> R.string.diagnostics_screenshot_secure
                        ScreenshotError.INTERVAL_TOO_SHORT -> R.string.diagnostics_screenshot_interval
                        ScreenshotError.OTHER -> R.string.diagnostics_screenshot_other
                    }
                stringResource(format, code, ms)
            }
        }
    Text(text = text, modifier = modifier)
}

@Composable
private fun ScreenTextBlock(screenText: String?, elapsedMs: Long, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (screenText == null) {
            Text(stringResource(R.string.diagnostics_text_none))
            return@Column
        }
        Text(
            pluralStringResource(
                R.plurals.diagnostics_text_count,
                screenText.length,
                screenText.length,
                elapsedMs.toInt()
            )
        )
        if (screenText.isEmpty()) return@Column
        var expanded by rememberSaveable { mutableStateOf(false) }
        val isLong = screenText.length > TEXT_SAMPLE_CHARS
        if (isLong && !expanded) {
            Text(
                text = stringResource(R.string.diagnostics_text_expand),
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            text = if (isLong && !expanded) screenText.take(TEXT_SAMPLE_CHARS) + "…" else screenText,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.clickable(enabled = isLong) { expanded = !expanded }
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DiagnosticsScreenPreview() {
    GastosTheme {
        DiagnosticsScreen(
            attempts =
                listOf(
                    CaptureAttempt(
                        id = 1,
                        atMillis = 0,
                        foregroundPackage = "com.ejemplo.banca",
                        screenshot = ScreenshotSummary.Failed(ScreenshotError.INTERVAL_TOO_SHORT, 3),
                        screenText = "Pago realizado\nBs 25,50\nDestinatario: Tienda",
                        textReadMs = 40,
                        screenshotMs = 5
                    )
                ),
            serviceConnected = true,
            onOpenAccessibilitySettings = {},
            onClear = {},
            onBack = {}
        )
    }
}
