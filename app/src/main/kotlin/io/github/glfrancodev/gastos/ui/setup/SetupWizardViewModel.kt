package io.github.glfrancodev.gastos.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.capture.CaptureDiagnostics
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.DeviceReadinessSnapshot
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.InstalledApp
import io.github.glfrancodev.gastos.settings.InstalledAppsProvider
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    val installedAppsProvider: InstalledAppsProvider
)

private data class MicrophoneDecisionInputs(val hasRequestedBefore: Boolean, val shouldShowRationale: Boolean)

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
    private val unusedAppRestrictions = MutableStateFlow(UnusedAppRestrictionsStatus.UNAVAILABLE)
    private val installedApps = MutableStateFlow<List<InstalledApp>?>(null)
    private var refreshJob: Job? = null

    private val microphoneInputs: Flow<MicrophoneDecisionInputs> =
        combine(
            dependencies.setupPreferencesStore.microphonePermissionRequested,
            shouldShowMicRationale
        ) { hasRequested, showRationale ->
            MicrophoneDecisionInputs(
                hasRequestedBefore = hasRequested,
                shouldShowRationale = showRationale
            )
        }

    private val enabledBankAppsCount: Flow<Int?> =
        combine(installedApps, dependencies.bankAppsRepository.enabledPackages) { apps, enabledPackages ->
            apps?.count { it.packageName in enabledPackages }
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
                    micInputs = MicrophoneDecisionInputs(hasRequestedBefore = false, shouldShowRationale = false),
                    restrictionsStatus = UnusedAppRestrictionsStatus.UNAVAILABLE,
                    enabledBankCount = null
                )
        )

    /**
     * Re-queries live permissions, accessibility, unused app restrictions and installed bank apps.
     * Typically invoked on `ON_RESUME` and when returning from system settings.
     */
    // PackageManager may throw non-fatal runtime errors on buggy ROMs; degrade to unknown instead
    // of crashing the wizard.
    @Suppress("TooGenericExceptionCaught")
    fun refresh(shouldShowMicrophoneRationale: Boolean) {
        shouldShowMicRationale.value = shouldShowMicrophoneRationale
        readinessSnapshot.value = dependencies.readinessChecker.check()
        refreshJob?.cancel()
        refreshJob =
            viewModelScope.launch {
                val restrictionsStatus =
                    try {
                        dependencies.unusedAppRestrictionsChecker.check()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        UnusedAppRestrictionsStatus.UNAVAILABLE
                    }
                unusedAppRestrictions.value = restrictionsStatus

                installedApps.value =
                    try {
                        dependencies.installedAppsProvider.loadLauncherApps()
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
            dependencies.setupPreferencesStore.setMicrophonePermissionRequested(!granted)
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
                hasRequestedBefore = micInputs.hasRequestedBefore,
                shouldShowRationale = micInputs.shouldShowRationale
            )
        return SetupWizardUiState(
            steps =
                buildSetupSteps(
                    accessibilityEnabled = accessibilityEnabled,
                    microphoneState = microphoneState,
                    unusedAppRestrictionsStatus = restrictionsStatus,
                    enabledBankAppsCount = enabledBankCount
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
