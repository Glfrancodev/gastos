package io.github.glfrancodev.gastos.ui.setup

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.capture.CaptureDiagnostics
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.DeviceReadinessSnapshot
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.InstalledAppsProvider
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** UI state of the installation setup wizard. */
data class SetupWizardUiState(val steps: List<SetupStep> = emptyList())

/** Collaborators needed by [SetupWizardViewModel]. */
data class SetupWizardDependencies(
    val readinessChecker: CaptureReadinessChecker,
    val unusedAppRestrictionsChecker: UnusedAppRestrictionsChecker,
    val setupPreferencesStore: SetupPreferencesStore,
    val bankAppsRepository: BankAppsRepository,
    val installedAppsProvider: InstalledAppsProvider,
    val deviceManufacturer: String = Build.MANUFACTURER.orEmpty()
)

private data class MicrophoneDecisionInputs(val previouslyDenied: Boolean, val shouldShowRationale: Boolean)

/**
 * Coordinates live system checks (accessibility, microphone, unused app restrictions) and app
 * configuration (installed bank apps count) for [SetupWizardScreen].
 */
class SetupWizardViewModel(
    private val dependencies: SetupWizardDependencies,
    serviceConnected: StateFlow<Boolean> = CaptureDiagnostics.serviceConnected
) : ViewModel() {
    private val initialSnapshot = dependencies.readinessChecker.check()
    private val readinessSnapshot = MutableStateFlow(initialSnapshot)
    private val shouldShowMicRationale = MutableStateFlow(false)
    private val unusedAppRestrictions = MutableStateFlow(UnusedAppRestrictionsStatus.UNKNOWN)
    private val installedPackages = MutableStateFlow<Set<String>?>(null)
    private var refreshJob: Job? = null

    private val microphoneInputs: Flow<MicrophoneDecisionInputs> =
        combine(
            dependencies.setupPreferencesStore.microphoneDenied,
            shouldShowMicRationale
        ) { previouslyDenied, showRationale ->
            MicrophoneDecisionInputs(
                previouslyDenied = previouslyDenied,
                shouldShowRationale = showRationale
            )
        }

    private val enabledBankAppsCount: Flow<Int?> =
        combine(installedPackages, dependencies.bankAppsRepository.enabledPackages) { packages, enabledPackages ->
            packages?.count { it in enabledPackages }
        }

    val uiState: StateFlow<SetupWizardUiState> =
        combine(
            readinessSnapshot,
            serviceConnected,
            microphoneInputs,
            unusedAppRestrictions,
            enabledBankAppsCount
        ) { snapshot, connected, micInputs, restrictionsStatus, bankCount ->
            buildState(
                snapshot = snapshot,
                serviceConnected = connected,
                micInputs = micInputs,
                restrictionsStatus = restrictionsStatus,
                enabledBankCount = bankCount
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue =
                buildState(
                    snapshot = initialSnapshot,
                    serviceConnected = serviceConnected.value,
                    micInputs = MicrophoneDecisionInputs(previouslyDenied = false, shouldShowRationale = false),
                    restrictionsStatus = UnusedAppRestrictionsStatus.UNKNOWN,
                    enabledBankCount = null
                )
        )

    /**
     * Re-queries live permissions, accessibility, unused app restrictions and installed bank
     * packages (without loading app labels). Typically invoked on `ON_RESUME`.
     */
    // PackageManager may throw non-fatal runtime errors on buggy ROMs; degrade to unknown instead
    // of crashing the wizard.
    @Suppress("TooGenericExceptionCaught")
    fun refresh(shouldShowMicrophoneRationale: Boolean) {
        shouldShowMicRationale.value = shouldShowMicrophoneRationale
        val currentSnapshot = dependencies.readinessChecker.check()
        readinessSnapshot.value = currentSnapshot
        refreshJob?.cancel()
        refreshJob =
            viewModelScope.launch {
                if (currentSnapshot.accessibilityEnabled) {
                    try {
                        dependencies.setupPreferencesStore.markAccessibilityEnabled()
                    } catch (_: IOException) {
                        // Se reintenta en el próximo refresco si falló la escritura en disco.
                    }
                }
                if (currentSnapshot.microphoneGranted && dependencies.setupPreferencesStore.microphoneDenied.first()) {
                    dependencies.setupPreferencesStore.setMicrophoneDenied(false)
                }

                val restrictionsStatus =
                    try {
                        dependencies.unusedAppRestrictionsChecker.check()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        UnusedAppRestrictionsStatus.UNKNOWN
                    }
                unusedAppRestrictions.value = restrictionsStatus

                installedPackages.value =
                    try {
                        dependencies.installedAppsProvider.loadLauncherPackages()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
            }
    }

    /**
     * Handles the result of `ActivityResultContracts.RequestPermission` for `RECORD_AUDIO`.
     */
    fun onMicrophonePermissionResult(granted: Boolean, shouldShowMicrophoneRationale: Boolean) {
        shouldShowMicRationale.value = shouldShowMicrophoneRationale
        readinessSnapshot.value = dependencies.readinessChecker.check()
        viewModelScope.launch {
            dependencies.setupPreferencesStore.setMicrophoneDenied(!granted)
        }
    }

    private fun buildState(
        snapshot: DeviceReadinessSnapshot,
        serviceConnected: Boolean,
        micInputs: MicrophoneDecisionInputs,
        restrictionsStatus: UnusedAppRestrictionsStatus,
        enabledBankCount: Int?
    ): SetupWizardUiState {
        val accessibilityEnabled = snapshot.accessibilityEnabled || serviceConnected
        val microphoneState =
            evaluateMicrophonePermissionState(
                granted = snapshot.microphoneGranted,
                previouslyDenied = micInputs.previouslyDenied,
                shouldShowRationale = micInputs.shouldShowRationale
            )
        return SetupWizardUiState(
            steps =
                buildSetupSteps(
                    accessibilityEnabled = accessibilityEnabled,
                    microphoneState = microphoneState,
                    unusedAppRestrictionsStatus = restrictionsStatus,
                    enabledBankAppsCount = enabledBankCount,
                    deviceManufacturer = dependencies.deviceManufacturer
                )
        )
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            dependencies: SetupWizardDependencies,
            serviceConnected: StateFlow<Boolean> = CaptureDiagnostics.serviceConnected
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SetupWizardViewModel(
                    dependencies = dependencies,
                    serviceConnected = serviceConnected
                )
            }
        }
    }
}
