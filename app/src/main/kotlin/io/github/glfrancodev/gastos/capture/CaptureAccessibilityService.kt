package io.github.glfrancodev.gastos.capture

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Point
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import io.github.glfrancodev.gastos.appContainer
import io.github.glfrancodev.gastos.capture.FloatingButtonController.HideReason
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.recording.RecordingActivity
import io.github.glfrancodev.gastos.recording.RecordingOutcome
import io.github.glfrancodev.gastos.recording.RecordingResultHub
import io.github.glfrancodev.gastos.settings.ButtonPosition
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Servicio de accesibilidad de Gastos (ADR 0002): muestra el botón flotante y, solo cuando se lo
 * toca, arma el gesto con [CaptureFlow]: si la app en pantalla es una banca configurada lee su texto
 * y saca la captura; después abre la grabación y guarda la `Capture`.
 *
 * Los eventos de accesibilidad se usan solo para saber si ocultar el botón (Gastos en primer
 * plano); no se lee su contenido. El texto y la imagen se leen únicamente al tocar el botón sobre una
 * banca configurada. No hace llamadas de red.
 */
class CaptureAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val debouncer = TapDebouncer(clock = SystemClock::elapsedRealtime)
    private val pacer = ScreenshotPacer(clock = SystemClock::elapsedRealtime)

    // El hub llama con su candado tomado: se pasa al hilo principal (sin inmediato) y se vuelve enseguida.
    private val outcomeListener: (RecordingOutcome) -> Unit = { outcome ->
        scope.launch(Dispatchers.Main) { flow?.onRecordingOutcome(outcome) }
    }
    private var button: FloatingButtonController? = null
    private var screenshots: ScreenshotCapturer? = null
    private var flow: CaptureFlow? = null
    private var receiverRegistered = false

    private val screenReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) {
                    button?.setHidden(HideReason.KEYGUARD, true)
                } else {
                    updateButtonVisibility()
                }
            }
        }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val container = appContainer
        screenshots = ScreenshotCapturer(this)
        flow =
            CaptureFlow(
                scope = scope,
                repository = container.captureRepository,
                fileStore = container.fileStore,
                host = ServiceCaptureHost()
            )
        // Después de crear el flujo: entrega también los resultados que quedaron esperando.
        RecordingResultHub.shared.setListener(outcomeListener)
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        CaptureDiagnostics.setServiceConnected(true)
        scope.launch {
            try {
                container.setupPreferencesStore.markAccessibilityEnabled()
            } catch (e: IOException) {
                Log.w(TAG, "Could not persist accessibility enabled marker", e)
            }
        }
        scope.launch {
            val saved = container.buttonPositionStore.load()
            button =
                FloatingButtonController(this@CaptureAccessibilityService, ::onButtonTap, ::onButtonMoved).also {
                    it.attach(saved?.let { position -> Point(position.x, position.y) })
                }
            updateButtonVisibility()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Los tipos de evento los filtra la configuración (cambios de ventana).
        updateButtonVisibility()
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        button?.onScreenChanged()
    }

    override fun onDestroy() {
        RecordingResultHub.shared.clearListener(outcomeListener)
        // Si había un gesto en curso, el flujo guarda lo que tenga antes de terminar (ver CaptureFlow).
        scope.cancel()
        if (receiverRegistered) {
            unregisterReceiver(screenReceiver)
            receiverRegistered = false
        }
        button?.detach()
        button = null
        screenshots?.close()
        screenshots = null
        flow = null
        CaptureDiagnostics.setServiceConnected(false)
        super.onDestroy()
    }

    private fun onButtonTap() {
        if (!debouncer.tryAccept()) return
        flow?.onTap()
    }

    private fun onButtonMoved(position: Point) {
        scope.launch {
            try {
                appContainer.buttonPositionStore.save(ButtonPosition(position.x, position.y))
            } catch (e: IOException) {
                Log.w(TAG, "Could not save the button position", e)
            }
        }
    }

    private fun updateButtonVisibility() {
        val controller = button ?: return
        // Mientras se arrastra o hay un gesto en curso, los cambios de ventana los causa el propio
        // botón o la grabación.
        if (controller.isDragging || flow?.isBusy == true) return
        // Pantalla apagada (o Always On Display) o bloqueada. Con el bloqueo demorado, la pantalla se
        // apaga antes de que el celular quede bloqueado.
        val locked =
            !getSystemService(PowerManager::class.java).isInteractive ||
                getSystemService(KeyguardManager::class.java).isKeyguardLocked
        controller.setHidden(HideReason.KEYGUARD, locked)
        if (!locked) {
            controller.setHidden(HideReason.OWN_APP_IN_FOREGROUND, findForegroundApp()?.packageName == packageName)
        }
    }

    /** La app en pantalla, con lo que se midió para el diagnóstico avanzado. */
    private class AppSnapshot(private val app: ForegroundApp, val atMillis: Long) : ScreenSnapshot {
        override val packageName: String = app.packageName
        var text: String? = null
            private set
        var textReadMs: Long = 0
            private set

        override fun readText(): String? {
            val start = SystemClock.elapsedRealtime()
            text = ScreenTextReader.read(app.root)
            textReadMs = SystemClock.elapsedRealtime() - start
            return text
        }
    }

    /** Lo que se guarda de una captura: la imagen completa en PNG y el resumen del diagnóstico. */
    private class BankScreenshot(val png: ByteArray, val summary: ScreenshotSummary.Captured)

    private inner class ServiceCaptureHost : CaptureHost {
        /** El último toque: el flujo atiende uno a la vez. */
        private var current: AppSnapshot? = null

        override fun foreground(): ScreenSnapshot? =
            findForegroundApp()?.let { AppSnapshot(it, System.currentTimeMillis()) }.also { current = it }

        override suspend fun bankPackages(): Set<String> = appContainer.bankAppsRepository.currentEnabledPackages()

        override fun startRecording(captureId: String) {
            startActivity(RecordingActivity.createIntent(this@CaptureAccessibilityService, captureId))
        }

        override fun setBusy(busy: Boolean) {
            if (!busy) {
                current = null
                // Primero los otros motivos (la grabación todavía en pantalla es Gastos): sin parpadeo.
                updateButtonVisibility()
            }
            button?.setHidden(HideReason.CAPTURING, busy)
        }

        override suspend fun takeScreenshot(fileName: String, onScreenReleased: () -> Unit): Boolean {
            val capturer = screenshots ?: return false
            // El botón ya está oculto: se espera a que se redibuje la pantalla para que no salga en la
            // captura (y, si hace falta, a que pase el intervalo mínimo del sistema entre capturas).
            delay(pacer.delayBeforeNext(minDelayMs = HIDE_BEFORE_SCREENSHOT_MS))
            pacer.markRequested()
            val start = SystemClock.elapsedRealtime()
            val outcome = capturer.awaitCapture(onTaken = onScreenReleased) { bitmap -> toBankScreenshot(bitmap) }
            onScreenReleased()
            val saved = outcome is ScreenshotOutcome.Success && write(fileName, outcome.value.png)
            recordDiagnostics(outcome, SystemClock.elapsedRealtime() - start)
            return saved
        }

        private suspend fun write(fileName: String, png: ByteArray): Boolean = try {
            appContainer.fileStore.write(FileKind.SCREENSHOT, fileName, png)
            true
        } catch (e: IOException) {
            Log.w(TAG, "Could not save the screenshot", e)
            false
        }

        private fun recordDiagnostics(outcome: ScreenshotOutcome<BankScreenshot>, screenshotMs: Long) {
            val snapshot = current ?: return
            val summary =
                when (outcome) {
                    is ScreenshotOutcome.Success -> outcome.value.summary
                    is ScreenshotOutcome.Failure -> ScreenshotSummary.Failed(outcome.error, outcome.code)
                }
            CaptureDiagnostics.record(
                CaptureAttempt(
                    id = CaptureDiagnostics.nextId(),
                    atMillis = snapshot.atMillis,
                    foregroundPackage = snapshot.packageName,
                    screenshot = summary,
                    screenText = snapshot.text,
                    textReadMs = snapshot.textReadMs,
                    screenshotMs = screenshotMs
                )
            )
        }
    }

    private companion object {
        const val TAG = "CaptureService"

        /** Espera entre ocultar el botón y capturar: varios cuadros, también en un celular lento. */
        const val HIDE_BEFORE_SCREENSHOT_MS = 150L

        /** PNG sin pérdida (la calidad se ignora): el OCR de F4 lee mejor los montos chicos. */
        const val PNG_QUALITY = 100

        /** Corre en el hilo del capturador. */
        fun toBankScreenshot(bitmap: Bitmap): BankScreenshot {
            val png =
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)
                    out.toByteArray()
                }
            return BankScreenshot(png, ScreenshotSummary.of(bitmap))
        }
    }
}
