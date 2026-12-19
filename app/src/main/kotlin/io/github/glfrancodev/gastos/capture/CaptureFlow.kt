package io.github.glfrancodev.gastos.capture

import android.util.Log
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.recording.FailureReason
import io.github.glfrancodev.gastos.recording.RecordingOutcome
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** La app que estaba en pantalla al tocar el botón. */
interface ScreenSnapshot {
    val packageName: String

    /** Lee el texto de la ventana. Solo se llama si es una banca configurada. */
    fun readText(): String?
}

/** Lo que el flujo necesita del servicio. Lo implementa el servicio con las APIs de Android. */
interface CaptureHost {
    /** La app en pantalla, o `null` si no se encontró. Se llama en el hilo principal. */
    fun foreground(): ScreenSnapshot?

    /** Los paquetes marcados como banca (DataStore). */
    suspend fun bankPackages(): Set<String>

    /**
     * Saca la captura de pantalla y la escribe como [fileName] en `FileKind.SCREENSHOT`.
     *
     * @param onScreenReleased se llama apenas la pantalla ya no hace falta (la captura se tomó o
     *   falló), para abrir la grabación sin esperar a que se escriba el archivo. Puede llamarse más
     *   de una vez.
     * @return `true` si el archivo quedó escrito.
     */
    suspend fun takeScreenshot(fileName: String, onScreenReleased: () -> Unit): Boolean

    /** Abre la grabación (`RecordingActivity`) para [captureId]. Puede lanzar si el sistema no deja. */
    fun startRecording(captureId: String)

    /** Oculta el botón flotante mientras hay un gesto en curso y lo vuelve a mostrar al terminar. */
    fun setBusy(busy: Boolean)
}

/**
 * El gesto completo (plan, sección 3, "Flujo de captura"): toque → (si es banca) texto y captura →
 * grabación → guardado de la `Capture`. Principio 1: tocar y hablar tiene que andar siempre; si falla
 * la captura, sigue con el audio, y solo "Cancelar" descarta.
 *
 * 1. [onTap] oculta el botón ([CaptureHost.setBusy]) y mira qué app hay en pantalla.
 * 2. Si es una banca configurada lee el texto y saca la captura; en efectivo no lee nada.
 * 3. Abre la grabación ([CaptureHost.startRecording]) y espera su resultado, que llega por
 *    [onRecordingOutcome].
 * 4. Decide con [CapturePolicy] y guarda (o borra la imagen). Recién ahí vuelve a mostrar el botón.
 *
 * Un toque a la vez. Si el resultado no llega en [outcomeTimeoutMs] (la grabación no se pudo abrir) o
 * el servicio se cierra mientras se espera, se sigue como si la grabación hubiera fallado: en una
 * banca se guarda la captura sin audio. Si el resultado llega igual más tarde, [onRecordingOutcome] le
 * agrega el audio a esa captura (o, en efectivo, guarda una captura solo con el audio): no se pierde.
 * Los dos guardados son atómicos entre sí ([CaptureRepository.createOrMerge] y
 * [CaptureRepository.attachAudioOrCreate]), así que no importa cuál llegue primero.
 *
 * Si el proceso entero muere en medio del gesto, lo que no se alcanzó a guardar se pierde (puede quedar
 * un archivo suelto); la limpieza de archivos sin captura llega con la retención de F5.
 *
 * Todo se llama desde el hilo principal; [scope] tiene que correr en él.
 */
class CaptureFlow(
    private val scope: CoroutineScope,
    private val repository: CaptureRepository,
    private val fileStore: FileStore,
    private val host: CaptureHost,
    private val clock: () -> Long = System::currentTimeMillis,
    private val outcomeTimeoutMs: Long = OUTCOME_TIMEOUT_MS
) {
    private val waiting = mutableMapOf<String, CompletableDeferred<RecordingOutcome>>()

    /** `true` desde el toque hasta que se guardó (o descartó) la captura. */
    var isBusy: Boolean = false
        private set

    /**
     * Empieza el gesto. @return `false` si ya había uno en curso (el toque se ignora).
     */
    fun onTap(): Boolean {
        if (isBusy || !scope.isActive) return false
        isBusy = true
        host.setBusy(true)
        val createdAtMs = clock()
        // En el hilo principal (Main.immediate) arranca enseguida: la app en pantalla se toma en el
        // instante del toque, y cualquier error termina en el finally que devuelve el botón.
        scope.launch {
            try {
                run(createdAtMs)
            } finally {
                isBusy = false
                host.setBusy(false)
            }
        }
        return true
    }

    /**
     * Resultado de una grabación (desde `RecordingResultHub`). Si nadie lo espera (llegó tarde), un
     * audio guardado se agrega a su captura o se guarda como efectivo.
     */
    fun onRecordingOutcome(outcome: RecordingOutcome) {
        val waiter = waiting[outcome.captureId]
        if (waiter != null) {
            waiter.complete(outcome)
        } else if (outcome is RecordingOutcome.Saved) {
            scope.launch { withContext(NonCancellable) { saveLateAudio(outcome) } }
        }
    }

    // El gesto no puede romper el servicio: un error al guardar (disco lleno, base dañada) se anota y
    // el botón vuelve a quedar disponible.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun run(createdAtMs: Long) = coroutineScope {
        val tap = readTap(createdAtMs)
        val screenshot = if (tap.bankAppId != null) startScreenshot(tap.captureId) else null
        val outcome =
            try {
                awaitRecording(tap.captureId)
            } catch (e: CancellationException) {
                // El servicio se cerró mientras se grababa: se guarda lo que haya, sin audio.
                persistSafely(tap, screenshot?.completedOrNull(), RecordingOutcome.Failed(tap.captureId, INTERRUPTED))
                throw e
            }
        val screenshotFile =
            try {
                screenshot?.await()
            } catch (e: CancellationException) {
                // El servicio se cerró mientras se escribía la imagen: el resultado ya llegó y no se pierde.
                persistSafely(tap, screenshot?.completedOrNull(), outcome)
                throw e
            }
        persistSafely(tap, screenshotFile, outcome)
    }

    /**
     * Lo que se sabe del toque. Si falla la app en pantalla, se trata como efectivo; si falla el
     * texto de una banca, sigue siendo banca (con captura y audio).
     */
    // Leer ventanas y nodos de accesibilidad puede fallar de muchas formas en plena transición.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun readTap(createdAtMs: Long): TapContext {
        val snapshot =
            try {
                host.foreground()
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not find the app on screen", e)
                null
            }
        val banks =
            try {
                host.bankPackages()
            } catch (e: IOException) {
                Log.w(TAG, "Could not read the bank apps", e)
                emptySet()
            }
        val bankAppId = BankAppDetector.detectBankAppId(snapshot?.packageName, banks)
        val screenText =
            if (bankAppId == null) {
                null
            } else {
                try {
                    snapshot?.readText()
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Could not read the screen text", e)
                    null
                }
            }
        return TapContext(repository.newCaptureId(), createdAtMs, snapshot?.packageName, bankAppId, screenText)
    }

    /** Empieza la captura y vuelve cuando la pantalla ya no hace falta; el archivo se termina aparte. */
    @Suppress("TooGenericExceptionCaught") // Ver run(): si falla la captura, sigue con el audio.
    private suspend fun CoroutineScope.startScreenshot(captureId: String): Deferred<String?> {
        val released = CompletableDeferred<Unit>()
        val fileName = repository.screenshotFileName(captureId)
        val job =
            async {
                try {
                    if (host.takeScreenshot(fileName) { released.complete(Unit) }) fileName else null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Screenshot failed", e)
                    null
                } finally {
                    released.complete(Unit)
                }
            }
        released.await()
        return job
    }

    // El sistema puede negarse a abrir la actividad con distintas excepciones (no encontrada,
    // seguridad, estado): cualquiera sigue el gesto sin audio.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun awaitRecording(captureId: String): RecordingOutcome {
        val deferred = CompletableDeferred<RecordingOutcome>()
        waiting[captureId] = deferred
        try {
            try {
                host.startRecording(captureId)
            } catch (e: RuntimeException) {
                // Por ejemplo, el sistema no deja abrir la actividad: el gesto sigue sin audio.
                Log.w(TAG, "Could not open the recording", e)
                return RecordingOutcome.Failed(captureId, FailureReason.RECORDER_ERROR)
            }
            return withTimeoutOrNull(outcomeTimeoutMs) { deferred.await() }
                ?: RecordingOutcome.Failed(captureId, INTERRUPTED)
        } finally {
            waiting.remove(captureId)
        }
    }

    @Suppress("TooGenericExceptionCaught") // Ver run().
    private suspend fun persistSafely(tap: TapContext, screenshotFile: String?, outcome: RecordingOutcome) {
        withContext(NonCancellable) {
            try {
                persist(tap, screenshotFile, outcome)
            } catch (e: Exception) {
                Log.e(TAG, "Could not save the capture", e)
            }
        }
    }

    private suspend fun persist(tap: TapContext, screenshotFile: String?, outcome: RecordingOutcome) {
        when (val decision = CapturePolicy.decide(tap, screenshotFile, outcome)) {
            is CaptureDecision.Save -> repository.createOrMerge(decision.draft)
            is CaptureDecision.Discard -> decision.screenshotFile?.let { deleteScreenshot(it) }
        }
    }

    private suspend fun deleteScreenshot(fileName: String) {
        try {
            fileStore.delete(FileKind.SCREENSHOT, fileName)
        } catch (e: IOException) {
            Log.w(TAG, "Could not delete a discarded screenshot", e)
        }
    }

    @Suppress("TooGenericExceptionCaught") // Ver run().
    private suspend fun saveLateAudio(outcome: RecordingOutcome.Saved) {
        try {
            val saved = repository.attachAudioOrCreate(outcome.captureId, outcome.audioFileName, outcome.durationMs)
            if (saved == null) Log.w(TAG, "A late recording arrived for a capture that already had audio")
        } catch (e: Exception) {
            Log.e(TAG, "Could not save a late recording", e)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Deferred<String?>.completedOrNull(): String? = if (isCompleted && !isCancelled) getCompleted() else null

    companion object {
        private const val TAG = "CaptureFlow"
        private val INTERRUPTED = FailureReason.INTERRUPTED

        /** Tope de 30 s de la grabación, más el aviso de error (4 s) y margen para abrirla. */
        const val OUTCOME_TIMEOUT_MS = 60_000L
    }
}
