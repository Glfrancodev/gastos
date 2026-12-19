package io.github.glfrancodev.gastos.recording

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.FileNames
import io.github.glfrancodev.gastos.ui.theme.GastosTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pantallita translúcida que graba apenas se abre (plan, sección 3: "Flujo de captura").
 *
 * **Cómo la abre el flujo de captura (F2 tarea 4):** desde el servicio, con
 * `startActivity(RecordingActivity.createIntent(context, captureId))`. `captureId` es el id de la
 * `Capture` (un nombre simple, sin separadores): el audio queda en `FileStore` como
 * [RecordingFiles.audioFileName]. Antes de abrirla hay que ocultar el botón flotante, y no se debe
 * abrir otra mientras haya una grabando (un segundo intent con la actividad ya abierta se ignora).
 *
 * **Cómo recibe el resultado:** registrando un oyente en [RecordingResultHub.shared] **antes** de
 * abrirla; recibe un único [RecordingOutcome] por `captureId` (ver su KDoc para qué guardar en cada
 * caso).
 *
 * No pide el permiso de micrófono: sin él termina con `Failed(MIC_PERMISSION_DENIED)` y avisa. Lo
 * pide el asistente de instalación (F2 tarea 6).
 *
 * Casos borde: Atrás, Home, bloqueo, llamada (`onStop` y foco de audio) y el tope de 30 s guardan lo
 * grabado; solo "Cancelar" lo descarta. Se declara con `excludeFromRecents`, `noHistory` y
 * `taskAffinity` propia en el manifiesto.
 */
class RecordingActivity : ComponentActivity() {
    private var controller: RecordingController? = null
    private var focusMonitor: AudioFocusMonitor? = null
    private var scope: CoroutineScope? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val captureId = intent.getStringExtra(EXTRA_CAPTURE_ID)?.takeIf { isValidCaptureId(it) }
        if (captureId == null) {
            finish()
            return
        }

        // Scope propio (no `lifecycleScope`) para que el borrado de un audio descartado y el tope
        // de duración no se corten si la actividad se destruye; se cancela en onDestroy.
        val recordingScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = recordingScope
        val recordingController =
            RecordingController(
                request = RecordingRequest(captureId),
                recorder = MediaRecorderAudioRecorder(applicationContext),
                fileStore = DiskFileStore(filesDir),
                scope = recordingScope,
                clock = SystemClock::elapsedRealtime,
                onOutcome = RecordingResultHub.shared::publish
            )
        controller = recordingController
        focusMonitor = AudioFocusMonitor(this) { recordingController.onEvent(RecordingEvent.AUDIO_FOCUS_LOST) }

        setContent {
            GastosTheme {
                RecordingRoute(
                    controller = recordingController,
                    onFinish = ::onRecordingFinished
                )
            }
        }

        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        lifecycleScope.launch {
            if (granted) focusMonitor?.start()
            recordingController.start(granted)
        }
    }

    /** Home, bloqueo de pantalla, llamada u otra app encima: se guarda lo grabado. */
    override fun onStop() {
        super.onStop()
        controller?.onEvent(RecordingEvent.LEFT_SCREEN)
    }

    override fun onDestroy() {
        // Por si la actividad muere sin pasar por onStop: nunca se queda un grabador abierto.
        controller?.onEvent(RecordingEvent.LEFT_SCREEN)
        focusMonitor?.stop()
        scope?.cancel()
        super.onDestroy()
    }

    /** Vibración de confirmación solo cuando la usuaria terminó (Listo o tope), no al salir. */
    private fun onRecordingFinished(outcome: RecordingOutcome) {
        focusMonitor?.stop()
        if (outcome is RecordingOutcome.Saved &&
            (outcome.reason == EndReason.DONE || outcome.reason == EndReason.TIME_LIMIT)
        ) {
            vibrate()
        }
    }

    private fun vibrate() {
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createOneShot(VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    @Composable
    private fun RecordingRoute(controller: RecordingController, onFinish: (RecordingOutcome) -> Unit) {
        val state by controller.state.collectAsState()
        val currentOnFinished by rememberUpdatedState(onFinish)
        var elapsedMs by remember { mutableLongStateOf(0L) }

        BackHandler { controller.onEvent(RecordingEvent.BACK) }
        LaunchedEffect(Unit) {
            while (true) {
                elapsedMs = controller.elapsedMs()
                delay(TICK_MS)
            }
        }
        val finished = state as? RecordingState.Finished
        LaunchedEffect(finished) {
            if (finished != null) {
                currentOnFinished(finished.outcome)
                // Se muestra "Anotado ✓" un instante; el aviso de error queda hasta que se cierre.
                when (val outcome = finished.outcome) {
                    is RecordingOutcome.Saved -> {
                        if (outcome.reason != EndReason.LEFT_SCREEN) delay(SAVED_FLASH_MS)
                        finish()
                    }

                    is RecordingOutcome.Cancelled -> finish()

                    is RecordingOutcome.Failed -> {
                        delay(ERROR_VISIBLE_MS)
                        finish()
                    }
                }
            }
        }
        RecordingScreen(
            state = screenState(state, elapsedMs, controller.maxDurationMs),
            onDone = { controller.onEvent(RecordingEvent.DONE) },
            onCancel = { controller.onEvent(RecordingEvent.CANCEL) },
            onClose = { finish() }
        )
    }

    companion object {
        /** Id de la `Capture` (obligatorio): también da el nombre del audio. */
        const val EXTRA_CAPTURE_ID = "io.github.glfrancodev.gastos.extra.CAPTURE_ID"

        private const val VIBRATION_MS = 80L
        private const val TICK_MS = 250L
        private const val SAVED_FLASH_MS = 700L
        private const val ERROR_VISIBLE_MS = 4_000L

        /** Intent para abrir la grabación desde el servicio (tarea propia, sin tocar la de la banca). */
        fun createIntent(context: Context, captureId: String): Intent = Intent(context, RecordingActivity::class.java)
            .putExtra(EXTRA_CAPTURE_ID, captureId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

        /** El id se usa como nombre de archivo, así que tiene que ser un nombre simple. */
        fun isValidCaptureId(captureId: String): Boolean =
            captureId.isNotBlank() && FileNames.isValid(RecordingFiles.audioFileName(captureId))
    }
}

/** Qué pantalla corresponde a cada estado de la grabación. */
internal fun screenState(state: RecordingState, elapsedMs: Long, maxMs: Long): RecordingScreenState = when (state) {
    RecordingState.Idle, is RecordingState.Recording -> RecordingScreenState.Recording(elapsedMs, maxMs)

    is RecordingState.Finished ->
        when (val outcome = state.outcome) {
            is RecordingOutcome.Saved -> RecordingScreenState.Saved

            is RecordingOutcome.Cancelled -> RecordingScreenState.Closed

            is RecordingOutcome.Failed ->
                when (outcome.reason) {
                    FailureReason.MIC_PERMISSION_DENIED -> RecordingScreenState.MicPermissionMissing
                    FailureReason.RECORDER_ERROR -> RecordingScreenState.RecorderFailed
                }
        }
}
