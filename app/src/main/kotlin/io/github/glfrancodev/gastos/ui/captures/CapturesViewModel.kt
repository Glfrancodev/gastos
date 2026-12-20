package io.github.glfrancodev.gastos.ui.captures

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.ExpenseRepository
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.data.InvalidCaptureTransitionException
import io.github.glfrancodev.gastos.processing.CaptureProcessor
import io.github.glfrancodev.gastos.processing.ProcessingTrigger
import io.github.glfrancodev.gastos.processing.ReprocessResult
import io.github.glfrancodev.gastos.settings.AppLabelResolver
import io.github.glfrancodev.gastos.settings.KnownBankApps
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val MS_PER_SECOND = 1_000L
private const val HALF_SECOND_MS = 500L

private val CaptureDateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm")

/** Origin of a saved capture shown in Ajustes → Capturas. */
sealed interface CaptureOrigin {
    data object Cash : CaptureOrigin

    data class Bank(val displayName: String) : CaptureOrigin
}

/** Aviso transitorio tras reintentar o reprocesar una captura en Ajustes → Capturas. */
sealed interface CapturesNotice {
    data object QueuedForProcessing : CapturesNotice

    data object ReprocessCompleted : CapturesNotice

    data class ReprocessBlocked(val errorCode: String) : CapturesNotice

    data class ReprocessWillRetry(val errorCode: String?) : CapturesNotice

    data class ReprocessFailed(val errorCode: String?) : CapturesNotice

    data object ReprocessUnavailable : CapturesNotice
}

/** Acciones de procesamiento que usa [CapturesViewModel] (cola normal y reproceso manual). */
class CaptureProcessingActions(
    private val processingTrigger: ProcessingTrigger,
    private val reprocessNow: suspend (String) -> ReprocessResult,
    val reprocessScope: CoroutineScope
) {
    fun requestProcessing() = processingTrigger.requestProcessing()

    suspend fun reprocessWithOverwrite(captureId: String): ReprocessResult = reprocessNow(captureId)
}

/** UI model for a single saved capture row. */
data class CaptureItemUi(
    val id: String,
    val formattedDateTime: String,
    val origin: CaptureOrigin,
    val screenshotFile: String?,
    val hasAudio: Boolean,
    val audioDurationSeconds: Int?,
    val status: CaptureStatus,
    val isPlaying: Boolean,
    val lastError: String? = null,
    val isReprocessing: Boolean = false
)

/** UI state of Ajustes → Capturas. */
data class CapturesUiState(
    val items: List<CaptureItemUi> = emptyList(),
    val isLoading: Boolean = true,
    val playbackError: Boolean = false,
    val pendingOverwriteReprocessId: String? = null,
    val notice: CapturesNotice? = null
)

private data class ReprocessUiState(
    val reprocessingIds: Set<String> = emptySet(),
    val pendingOverwriteId: String? = null,
    val notice: CapturesNotice? = null
)

/**
 * Resolves the human-readable origin of a capture: "Efectivo" when [bankAppId] is null/blank, or
 * the bank app's display name (installed launcher label, known bank fallback, or raw package).
 */
fun resolveCaptureOrigin(bankAppId: String?, installedAppNames: Map<String, String>): CaptureOrigin {
    val packageName = bankAppId?.trim().orEmpty()
    if (packageName.isEmpty()) return CaptureOrigin.Cash
    val resolvedName =
        installedAppNames[packageName]?.trim()?.ifEmpty { null }
            ?: KnownBankApps.displayNameFor(packageName)
            ?: packageName
    return CaptureOrigin.Bank(resolvedName)
}

/** Formats [Capture.createdAtLocal] (always in `America/La_Paz`) for the Capturas list. */
fun formatCaptureDateTime(capture: Capture): String = CaptureDateTimeFormatter.format(capture.createdAtLocal)

/** Rounds a positive audio duration in milliseconds to whole seconds (at least 1 s), or `null`. */
fun formatAudioDurationSeconds(durationMs: Long): Int? {
    if (durationMs <= 0L) return null
    return ((durationMs + HALF_SECOND_MS) / MS_PER_SECOND).coerceAtLeast(1L).toInt()
}

/**
 * Coordinates the saved captures list, per-package bank app name resolution, single-track audio
 * playback, retry/reprocess flows, and cascade deletion for Ajustes → Capturas.
 */
class CapturesViewModel(
    private val captureRepository: CaptureRepository,
    private val expenseRepository: ExpenseRepository,
    private val fileStore: FileStore,
    private val appLabelResolver: AppLabelResolver,
    private val processingActions: CaptureProcessingActions,
    private val audioPlayer: CaptureAudioPlayer = MediaPlayerCaptureAudioPlayer()
) : ViewModel() {
    private val resolvedAppNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val attemptedPackages = mutableSetOf<String>()
    private val playingCaptureId = MutableStateFlow<String?>(null)
    private val playbackError = MutableStateFlow(false)
    private val reprocessState = MutableStateFlow(ReprocessUiState())
    private var latestCapturesById: Map<String, Capture> = emptyMap()

    val uiState: StateFlow<CapturesUiState> =
        combine(
            captureRepository.observeAll().onEach(::onCapturesChanged),
            resolvedAppNames,
            playingCaptureId,
            playbackError,
            reprocessState
        ) { captures, appNames, playingId, hasError, reprocess ->
            CapturesUiState(
                items =
                    captures.map { capture ->
                        CaptureItemUi(
                            id = capture.id,
                            formattedDateTime = formatCaptureDateTime(capture),
                            origin = resolveCaptureOrigin(capture.bankAppId, appNames),
                            screenshotFile = capture.screenshotFile,
                            hasAudio = capture.audioFile != null,
                            audioDurationSeconds = formatAudioDurationSeconds(capture.audioDurationMs),
                            status = capture.status,
                            isPlaying = playingId == capture.id,
                            lastError = capture.lastError,
                            isReprocessing = capture.id in reprocess.reprocessingIds
                        )
                    },
                isLoading = false,
                playbackError = hasError,
                pendingOverwriteReprocessId = reprocess.pendingOverwriteId,
                notice = reprocess.notice
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = CapturesUiState(isLoading = true)
        )

    /** Toggles playback for [captureId]: stops if already playing, or switches to its audio. */
    fun onTogglePlayAudio(captureId: String) {
        playbackError.value = false
        if (playingCaptureId.value == captureId) {
            stopAudio()
            return
        }
        val audioFileName = latestCapturesById[captureId]?.audioFile
        if (audioFileName == null) {
            stopAudio()
            playbackError.value = true
            return
        }
        val file =
            try {
                fileStore.resolve(FileKind.AUDIO, audioFileName)
            } catch (_: IllegalArgumentException) {
                stopAudio()
                playbackError.value = true
                return
            }
        playingCaptureId.value = captureId
        val started =
            audioPlayer.play(
                file = file,
                onCompletion = {
                    if (playingCaptureId.value == captureId) {
                        playingCaptureId.value = null
                    }
                },
                onError = {
                    if (playingCaptureId.value == captureId) {
                        playingCaptureId.value = null
                        playbackError.value = true
                    }
                }
            )
        if (!started && playingCaptureId.value == captureId) {
            playingCaptureId.value = null
            playbackError.value = true
        }
    }

    /** Stops and releases the current audio playback, if any. */
    fun stopAudio() {
        playingCaptureId.value = null
        audioPlayer.stop()
    }

    fun onDismissPlaybackError() {
        playbackError.value = false
    }

    fun onDismissNotice() {
        reprocessState.update { it.copy(notice = null) }
    }

    /** Reintenta una captura en `FAILED`: reinicia sus intentos y encola la cola de procesamiento. */
    fun onRetryCapture(captureId: String) {
        viewModelScope.launch {
            requeueAndRequestProcessing(captureId)
        }
    }

    /**
     * Inicia el reproceso de una captura en `DONE`. Si no tiene gastos editados ni borrados por la
     * usuaria, la vuelve a encolar directo; si tiene cambios, pide confirmación primero.
     */
    fun onRequestReprocess(captureId: String) {
        if (captureId in reprocessState.value.reprocessingIds) return
        viewModelScope.launch {
            if (expenseRepository.hasUserChanges(captureId)) {
                reprocessState.update { it.copy(pendingOverwriteId = captureId) }
            } else {
                requeueAndRequestProcessing(captureId)
            }
        }
    }

    fun onDismissReprocessConfirmation() {
        reprocessState.update { it.copy(pendingOverwriteId = null) }
    }

    /**
     * Reprocesa manualmente una captura confirmada por la usuaria (sobrescribiendo los gastos no
     * editados y conservando los corregidos). Corre en el scope de proceso para no cortarse si se
     * sale de la pantalla. Si no se puede ahora, la usuaria tiene que volver a pedirlo: el worker
     * cierra la captura sin pisar sus correcciones.
     */
    fun onConfirmReprocessWithOverwrite(captureId: String) {
        if (captureId in reprocessState.value.reprocessingIds) return
        reprocessState.update {
            it.copy(
                pendingOverwriteId = null,
                reprocessingIds = it.reprocessingIds + captureId,
                notice = null
            )
        }
        processingActions.reprocessScope.launch {
            val result =
                try {
                    processingActions.reprocessWithOverwrite(captureId)
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception
                ) {
                    // Corre en el scope de la app: un error inesperado (por ejemplo, SQLite sin espacio)
                    // no puede cerrar la app. Solo se registra el tipo, sin datos personales.
                    Log.w(TAG, "Manual reprocess failed: ${e.javaClass.simpleName}")
                    ReprocessResult.Failed(CaptureProcessor.INTERNAL_ERROR)
                } finally {
                    reprocessState.update { it.copy(reprocessingIds = it.reprocessingIds - captureId) }
                }
            if (result is ReprocessResult.WillRetry) {
                processingActions.requestProcessing()
            }
            reprocessState.update { it.copy(notice = result.toNotice()) }
        }
    }

    /** Deletes [captureId] and its files in cascade, stopping playback first if it was active. */
    fun onDeleteCapture(captureId: String) {
        if (playingCaptureId.value == captureId) {
            stopAudio()
        }
        if (reprocessState.value.pendingOverwriteId == captureId) {
            reprocessState.update { it.copy(pendingOverwriteId = null) }
        }
        viewModelScope.launch {
            captureRepository.delete(captureId)
        }
    }

    override fun onCleared() {
        stopAudio()
        super.onCleared()
    }

    private suspend fun requeueAndRequestProcessing(captureId: String) {
        val requeued =
            try {
                captureRepository.requeue(captureId)
                true
            } catch (_: NoSuchElementException) {
                false
            } catch (_: InvalidCaptureTransitionException) {
                // Doble toque: la primera ya la puso en cola.
                captureRepository.get(captureId)?.status.let {
                    it == CaptureStatus.PENDING || it == CaptureStatus.PROCESSING
                }
            }
        if (requeued) {
            processingActions.requestProcessing()
            reprocessState.update { it.copy(notice = CapturesNotice.QueuedForProcessing) }
        } else {
            reprocessState.update { it.copy(notice = CapturesNotice.ReprocessUnavailable) }
        }
    }

    private fun ReprocessResult.toNotice(): CapturesNotice = when (this) {
        ReprocessResult.Completed -> CapturesNotice.ReprocessCompleted
        is ReprocessResult.Blocked -> CapturesNotice.ReprocessBlocked(code)
        is ReprocessResult.WillRetry -> CapturesNotice.ReprocessWillRetry(code)
        is ReprocessResult.Failed -> CapturesNotice.ReprocessFailed(code)
        ReprocessResult.Unavailable -> CapturesNotice.ReprocessUnavailable
    }

    private fun onCapturesChanged(captures: List<Capture>) {
        val byId = captures.associateBy { it.id }
        latestCapturesById = byId
        val currentPlaying = playingCaptureId.value
        if (currentPlaying != null && currentPlaying !in byId) {
            stopAudio()
        }
        resolveMissingBankLabels(captures)
    }

    // PackageManager can throw non-fatal RuntimeException/DeadSystemException: falling back per
    // package ensures the captures list stays usable even if labels cannot be resolved.
    @Suppress("TooGenericExceptionCaught")
    private fun resolveMissingBankLabels(captures: List<Capture>) {
        val packagesToResolve =
            captures
                .mapNotNull { it.bankAppId?.trim()?.ifEmpty { null } }
                .distinct()
                .filter { it !in attemptedPackages }
        if (packagesToResolve.isEmpty()) return
        attemptedPackages.addAll(packagesToResolve)
        viewModelScope.launch {
            val resolved =
                buildMap {
                    for (pkg in packagesToResolve) {
                        val label =
                            try {
                                appLabelResolver.resolveLabel(pkg)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        if (!label.isNullOrBlank()) {
                            put(pkg, label)
                        }
                    }
                }
            if (resolved.isNotEmpty()) {
                resolvedAppNames.update { it + resolved }
            }
        }
    }

    companion object {
        private const val TAG = "CapturesViewModel"
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            captureRepository: CaptureRepository,
            expenseRepository: ExpenseRepository,
            fileStore: FileStore,
            appLabelResolver: AppLabelResolver,
            processingActions: CaptureProcessingActions
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CapturesViewModel(
                    captureRepository = captureRepository,
                    expenseRepository = expenseRepository,
                    fileStore = fileStore,
                    appLabelResolver = appLabelResolver,
                    processingActions = processingActions
                )
            }
        }
    }
}
