package io.github.glfrancodev.gastos.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.capture.CaptureDiagnostics
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Estado de UI de la pantalla de Inicio. */
data class HomeUiState(val readiness: HomeReadiness)

/**
 * Expone el estado en vivo del botón flotante para [HomeScreen], refrescando al volver a la
 * pantalla, reaccionando a los cambios de conexión del servicio en el proceso y guardando en
 * [SetupPreferencesStore] cuando el servicio se ve activo para avisar si después se apaga.
 */
class HomeViewModel(
    private val readinessChecker: CaptureReadinessChecker,
    private val setupPreferencesStore: SetupPreferencesStore,
    serviceConnected: Flow<Boolean> = CaptureDiagnostics.serviceConnected,
    initialServiceConnected: Boolean = CaptureDiagnostics.serviceConnected.value
) : ViewModel() {
    private val refreshCounter = MutableStateFlow(0)
    private var markEnabledJob: Job? = null

    val uiState: StateFlow<HomeUiState> =
        combine(
            refreshCounter,
            serviceConnected,
            setupPreferencesStore.accessibilityWasEverEnabled
        ) { _, connected, wasEverEnabled ->
            computeState(
                serviceConnected = connected,
                accessibilityWasEverEnabled = wasEverEnabled,
                persistIfEnabled = true
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue =
                computeState(
                    serviceConnected = initialServiceConnected,
                    accessibilityWasEverEnabled = false,
                    persistIfEnabled = false
                )
        )

    /** Vuelve a consultar los permisos y el servicio de accesibilidad (típico en `ON_RESUME`). */
    fun refresh() {
        refreshCounter.value += 1
    }

    private fun computeState(
        serviceConnected: Boolean,
        accessibilityWasEverEnabled: Boolean,
        persistIfEnabled: Boolean
    ): HomeUiState {
        val snapshot = readinessChecker.check()
        val accessibilityEnabled = snapshot.accessibilityEnabled || serviceConnected
        if (persistIfEnabled && accessibilityEnabled && !accessibilityWasEverEnabled) {
            recordAccessibilityEnabled()
        }
        return HomeUiState(
            readiness =
                evaluateHomeReadiness(
                    accessibilityEnabled = accessibilityEnabled,
                    microphoneGranted = snapshot.microphoneGranted,
                    accessibilityWasEverEnabled = accessibilityWasEverEnabled
                )
        )
    }

    private fun recordAccessibilityEnabled() {
        if (markEnabledJob?.isActive == true) return
        markEnabledJob =
            viewModelScope.launch {
                try {
                    setupPreferencesStore.markAccessibilityEnabled()
                } catch (_: IOException) {
                    // Se reintenta en el próximo refresco si falló la escritura en disco.
                }
            }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            readinessChecker: CaptureReadinessChecker,
            setupPreferencesStore: SetupPreferencesStore,
            serviceConnected: Flow<Boolean> = CaptureDiagnostics.serviceConnected,
            initialServiceConnected: Boolean = CaptureDiagnostics.serviceConnected.value
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    readinessChecker = readinessChecker,
                    setupPreferencesStore = setupPreferencesStore,
                    serviceConnected = serviceConnected,
                    initialServiceConnected = initialServiceConnected
                )
            }
        }
    }
}
