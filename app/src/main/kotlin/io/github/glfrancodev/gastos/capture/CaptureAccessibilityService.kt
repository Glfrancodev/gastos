package io.github.glfrancodev.gastos.capture

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import io.github.glfrancodev.gastos.capture.FloatingButtonController.HideReason

/**
 * Servicio de accesibilidad de Gastos (ADR 0002): muestra el botón flotante y, solo cuando se lo
 * toca, detecta la app en pantalla, lee su texto y saca una captura.
 *
 * En el spike de F1 captura cualquier app y deja el resultado en [CaptureDiagnostics] (memoria).
 * En F2 el toque pasa a decidir si la app es una banca configurada y abre la grabación.
 *
 * Los eventos de accesibilidad se usan solo para saber si ocultar el botón (Gastos en primer
 * plano); no se lee su contenido. No hace llamadas de red.
 */
class CaptureAccessibilityService : AccessibilityService() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val debouncer = TapDebouncer(clock = SystemClock::elapsedRealtime)
    private val pacer = ScreenshotPacer(clock = SystemClock::elapsedRealtime)
    private var button: FloatingButtonController? = null
    private var screenshots: ScreenshotCapturer? = null
    private var capturing = false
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
        screenshots = ScreenshotCapturer(this)
        button = FloatingButtonController(this, ::onButtonTap).also { it.attach() }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        CaptureDiagnostics.setServiceConnected(true)
        updateButtonVisibility()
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
        mainHandler.removeCallbacksAndMessages(null)
        if (receiverRegistered) {
            unregisterReceiver(screenReceiver)
            receiverRegistered = false
        }
        button?.detach()
        button = null
        screenshots?.close()
        screenshots = null
        capturing = false
        CaptureDiagnostics.setServiceConnected(false)
        super.onDestroy()
    }

    private fun updateButtonVisibility() {
        val controller = button ?: return
        // Mientras se arrastra o se captura, los cambios de ventana los causa el propio botón.
        if (controller.isDragging || capturing) return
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

    private fun onButtonTap() {
        if (capturing || !debouncer.tryAccept()) return
        val controller = button ?: return
        val capturer = screenshots ?: return
        capturing = true

        val atMillis = System.currentTimeMillis()
        val textStart = SystemClock.elapsedRealtime()
        val foreground = findForegroundApp()
        val screenText = foreground?.let { ScreenTextReader.read(it.root) }
        val textReadMs = SystemClock.elapsedRealtime() - textStart

        // Se oculta el botón y se espera a que se redibuje la pantalla para que no salga en la
        // captura (y, si hace falta, a que pase el intervalo mínimo del sistema entre capturas).
        controller.setHidden(HideReason.CAPTURING, true)
        mainHandler.postDelayed(
            {
                pacer.markRequested()
                val shotStart = SystemClock.elapsedRealtime()
                capturer.capture(process = ScreenshotSummary::of) { outcome ->
                    val summary =
                        when (outcome) {
                            is ScreenshotOutcome.Success -> outcome.value
                            is ScreenshotOutcome.Failure -> ScreenshotSummary.Failed(outcome.error, outcome.code)
                        }
                    CaptureDiagnostics.record(
                        CaptureAttempt(
                            id = CaptureDiagnostics.nextId(),
                            atMillis = atMillis,
                            foregroundPackage = foreground?.packageName,
                            screenshot = summary,
                            screenText = screenText,
                            textReadMs = textReadMs,
                            screenshotMs = SystemClock.elapsedRealtime() - shotStart
                        )
                    )
                    capturing = false
                    button?.setHidden(HideReason.CAPTURING, false)
                    updateButtonVisibility()
                }
            },
            pacer.delayBeforeNext(minDelayMs = HIDE_BEFORE_SCREENSHOT_MS)
        )
    }

    private companion object {
        /** Espera entre ocultar el botón y capturar: varios cuadros, también en un celular lento. */
        const val HIDE_BEFORE_SCREENSHOT_MS = 150L
    }
}
