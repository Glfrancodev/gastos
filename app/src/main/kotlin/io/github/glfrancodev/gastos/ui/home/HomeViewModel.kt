package io.github.glfrancodev.gastos.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.capture.CaptureDiagnostics
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** UI state of the Home screen. */
data class HomeUiState(val readiness: HomeReadiness)

/**
 * Exposes live readiness of the floating button for [HomeScreen], refreshing when returning to the
 * screen and reacting to in-process accessibility service connection changes.
 */
class HomeViewModel(
    private val readinessChecker: CaptureReadinessChecker,
    serviceConnected: Flow<Boolean> = CaptureDiagnostics.serviceConnected,
    initialServiceConnected: Boolean = CaptureDiagnostics.serviceConnected.value
) : ViewModel() {
    private val refreshCounter = MutableStateFlow(0)

    val uiState: StateFlow<HomeUiState> =
        combine(refreshCounter, serviceConnected) { _, connected ->
            computeState(connected)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = computeState(initialServiceConnected)
        )

    /** Re-queries live system permissions and accessibility state (typically on `ON_RESUME`). */
    fun refresh() {
        refreshCounter.value += 1
    }

    private fun computeState(serviceConnected: Boolean): HomeUiState {
        val snapshot = readinessChecker.check()
        return HomeUiState(
            readiness =
                evaluateHomeReadiness(
                    accessibilityEnabled = snapshot.accessibilityEnabled || serviceConnected,
                    microphoneGranted = snapshot.microphoneGranted
                )
        )
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            readinessChecker: CaptureReadinessChecker,
            serviceConnected: Flow<Boolean> = CaptureDiagnostics.serviceConnected,
            initialServiceConnected: Boolean = CaptureDiagnostics.serviceConnected.value
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    readinessChecker = readinessChecker,
                    serviceConnected = serviceConnected,
                    initialServiceConnected = initialServiceConnected
                )
            }
        }
    }
}
