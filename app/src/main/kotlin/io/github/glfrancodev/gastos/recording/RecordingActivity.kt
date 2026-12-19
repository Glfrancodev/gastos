package io.github.glfrancodev.gastos.recording

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.compose.runtime.setValue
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
 * [RecordingFiles.audioFileName]. Antes de abrirla hay que ocultar el botón flotante.
 *
 * **Cómo recibe el resultado:** registrando un oyente en [RecordingResultHub.shared] **antes** de
 * abrirla y quitándolo en el `onDestroy()` del servicio (ver el hub). Recibe un único
 * [RecordingOutcome] por `captureId`, en el hilo principal (ver su KDoc para qué guardar en cada
 * caso).
 *
 * **Una sola grabación a la vez:** si llega otro `captureId` con la Activity todavía abierta (grabando
 * o mostrando "Anotado ✓"), no se graba y se publica `Failed(RECORDER_BUSY)` para ese id. El mismo id
 * de nuevo se ignora.
 *
 * **Recreación:** si el sistema recrea la Activity (restauración tras matar el proceso) se cierra sin
 * grabar ni publicar nada; la grabación original ya terminó con su resultado al irse de pantalla.
 *
 * No pide el permiso de micrófono: sin él termina con `Failed(MIC_PERMISSION_DENIED)` y avisa. Lo
 * pide el asistente de instalación (F2 tarea 6).
 *
 * Casos borde: Atrás, Home, bloqueo, llamada (`onStop` y foco de audio) y el tope de 30 s guardan lo
 * grabado; solo "Cancelar" lo descarta. Se declara con `excludeFromRecents`, `noHistory` y
 * `taskAffinity` propia en el manifiesto.
 */
class RecordingActivity : ComponentActivity() {
    private var captureId: String? = null
    private var controller: RecordingController? = null
    private var focusMonitor: AudioFocusMonitor? = null
    private var scope: CoroutineScope? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requestedId = intent.getStringExtra(EXTRA_CAPTURE_ID)?.takeIf { isValidCaptureId(it) }
        if (savedInstanceState != null || requestedId == null) {
            // Recreada por el sistema o sin id: nada que grabar (y nada que publicar).
            finish()
            return
        }
        captureId = requestedId

        // Un solo alcance para arrancar, el tope de duración y el corte. Se cancela en onDestroy; el
        // corte del grabador y la entrega del resultado corren sin cancelación (ver el controlador).
        val recordingScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = recordingScope
        val recordingController =
            RecordingController(
                request = RecordingRequest(requestedId),
                recorder = MediaRecorderAudioRecorder(applicationContext),
                fileStore = DiskFileStore(filesDir),
                environment = RecordingEnvironment(recordingScope, SystemClock::elapsedRealtime),
                onOutcome = ::deliverOutcome
            )
        controller = recordingController
        focusMonitor = AudioFocusMonitor(this) { recordingController.onEvent(RecordingEvent.AUDIO_FOCUS_LOST) }

        setContent {
            GastosTheme {
                RecordingRoute(controller = recordingController)
            }
        }

        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        recordingScope.launch {
            if (granted) focusMonitor?.start()
            recordingController.start(granted)
        }
    }

    /** Otra captura mientras ésta sigue abierta: no se graba; se avisa con `Failed(RECORDER_BUSY)`. */
    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val newId = intent.getStringExtra(EXTRA_CAPTURE_ID)?.takeIf { isValidCaptureId(it) }
        if (newId != null && newId != captureId) {
            RecordingResultHub.shared.publish(RecordingOutcome.Failed(newId, FailureReason.RECORDER_BUSY))
        }
    }

    /**
     * Home, bloqueo de pantalla, llamada u otra app encima: se guarda lo grabado y se cierra. En
     * algunos celulares (Samsung, HiOS) el bloqueo llega a `onStop` sin `onDestroy`, así que acá se
     * libera todo.
     */
    override fun onStop() {
        super.onStop()
        controller?.onEvent(RecordingEvent.LEFT_SCREEN)
        focusMonitor?.stop()
        if (!isFinishing) finish()
    }

    override fun onDestroy() {
        // Por si la actividad muere sin pasar por onStop: nunca se queda un grabador abierto.
        controller?.onEvent(RecordingEvent.LEFT_SCREEN)
        focusMonitor?.stop()
        scope?.cancel()
        super.onDestroy()
    }

    /**
     * Llamado por el controlador desde un hilo de fondo: pasa al hilo principal, suelta el foco,
     * vibra solo si terminó la usuaria ("Listo" o tope) y entrega el resultado.
     */
    private fun deliverOutcome(outcome: RecordingOutcome) {
        val action = {
            focusMonitor?.stop()
            if (outcome is RecordingOutcome.Saved &&
                (outcome.reason == EndReason.DONE || outcome.reason == EndReason.TIME_LIMIT)
            ) {
                vibrate()
            }
            RecordingResultHub.shared.publish(outcome)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post(action)
    }

    private fun vibrate() {
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createOneShot(VIBRATION_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    @Composable
    private fun RecordingRoute(controller: RecordingController) {
        val state by controller.state.collectAsState()
        var elapsedMs by remember { mutableLongStateOf(0L) }

        // Con la grabación en curso, Atrás guarda; con un aviso ya terminado, Atrás lo cierra (el
        // comportamiento por defecto de la Activity).
        BackHandler(enabled = state !is RecordingState.Finished) { controller.onEvent(RecordingEvent.BACK) }
        LaunchedEffect(Unit) {
            while (true) {
                elapsedMs = controller.elapsedMs()
                delay(TICK_MS)
            }
        }
        val finished = state as? RecordingState.Finished
        LaunchedEffect(finished) {
            // Se muestra "Anotado ✓" un instante; el aviso de error queda unos segundos.
            when (val outcome = finished?.outcome) {
                is RecordingOutcome.Saved -> {
                    if (outcome.reason != EndReason.LEFT_SCREEN) delay(SAVED_FLASH_MS)
                    finish()
                }

                is RecordingOutcome.Cancelled -> finish()

                is RecordingOutcome.Failed -> {
                    delay(ERROR_VISIBLE_MS)
                    finish()
                }

                null -> Unit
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

                    FailureReason.RECORDER_ERROR,
                    FailureReason.INTERRUPTED,
                    FailureReason.RECORDER_BUSY -> RecordingScreenState.RecorderFailed
                }
        }
}
