package io.github.glfrancodev.gastos.ui.captures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.settings.AppLabelResolver
import io.github.glfrancodev.gastos.settings.KnownBankApps
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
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

/** UI model for a single saved capture row. */
data class CaptureItemUi(
    val id: String,
    val formattedDateTime: String,
    val origin: CaptureOrigin,
    val screenshotFile: String?,
    val hasAudio: Boolean,
    val audioDurationSeconds: Int?,
    val status: CaptureStatus,
    val isPlaying: Boolean
)

/** UI state of Ajustes → Capturas. */
data class CapturesUiState(
    val items: List<CaptureItemUi> = emptyList(),
    val isLoading: Boolean = true,
    val playbackError: Boolean = false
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
 * playback and cascade deletion for Ajustes → Capturas.
 */
class CapturesViewModel(
    private val captureRepository: CaptureRepository,
    private val fileStore: FileStore,
    private val appLabelResolver: AppLabelResolver,
    private val audioPlayer: CaptureAudioPlayer
) : ViewModel() {
    private val resolvedAppNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val attemptedPackages = mutableSetOf<String>()
    private val playingCaptureId = MutableStateFlow<String?>(null)
    private val playbackError = MutableStateFlow(false)
    private var latestCapturesById: Map<String, Capture> = emptyMap()

    val uiState: StateFlow<CapturesUiState> =
        combine(
            captureRepository.observeAll().onEach(::onCapturesChanged),
            resolvedAppNames,
            playingCaptureId,
            playbackError
        ) { captures, appNames, playingId, hasError ->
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
                            isPlaying = playingId == capture.id
                        )
                    },
                isLoading = false,
                playbackError = hasError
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

    /** Deletes [captureId] and its files in cascade, stopping playback first if it was active. */
    fun onDeleteCapture(captureId: String) {
        if (playingCaptureId.value == captureId) {
            stopAudio()
        }
        viewModelScope.launch {
            captureRepository.delete(captureId)
        }
    }

    override fun onCleared() {
        stopAudio()
        super.onCleared()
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
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            captureRepository: CaptureRepository,
            fileStore: FileStore,
            appLabelResolver: AppLabelResolver,
            audioPlayer: CaptureAudioPlayer = MediaPlayerCaptureAudioPlayer()
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CapturesViewModel(
                    captureRepository = captureRepository,
                    fileStore = fileStore,
                    appLabelResolver = appLabelResolver,
                    audioPlayer = audioPlayer
                )
            }
        }
    }
}
