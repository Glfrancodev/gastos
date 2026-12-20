package io.github.glfrancodev.gastos.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.capture.CaptureDiagnostics
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.DeviceReadinessSnapshot
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/** Estado de UI de la pantalla de Inicio. */
data class HomeUiState(val readiness: HomeReadiness, val needsCategoriesOnboarding: Boolean = false)

private data class ReadinessInputs(
    val snapshot: DeviceReadinessSnapshot,
    val serviceConnected: Boolean,
    val accessibilityWasEverEnabled: Boolean,
    val categoriesOnboardingCompleted: Boolean
)

/**
 * Expone el estado en vivo del botón flotante para [HomeScreen]:
 * - arranca en [HomeReadiness.Loading] hasta leer las marcas de [SetupPreferencesStore] (sin
 *   parpadeo);
 * - si la usuaria todavía no eligió sus categorías iniciales (`categoriesOnboardingCompleted` en
 *   `false`), emite `needsCategoriesOnboarding = true` en [HomeReadiness.Loading] para que Inicio
 *   redirija a la pantalla de categorías antes de mostrar avisos;
 * - refresca al volver a la pantalla (`ON_RESUME`) y reacciona a [CaptureDiagnostics.serviceConnected];
 * - si el servicio figura habilitado en Ajustes pero no conecta dentro de [serviceConnectionGraceMs],
 *   muestra [HomeReadiness.ServiceTurnedOff] (caso típico cuando HiOS mata el proceso sin apagar el
 *   interruptor); durante la gracia queda en [HomeReadiness.Loading].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val readinessChecker: CaptureReadinessChecker,
    private val setupPreferencesStore: SetupPreferencesStore,
    serviceConnected: Flow<Boolean> = CaptureDiagnostics.serviceConnected,
    private val serviceConnectionGraceMs: Long = DEFAULT_SERVICE_CONNECTION_GRACE_MS
) : ViewModel() {
    private val refreshCounter = MutableStateFlow(0)

    val uiState: StateFlow<HomeUiState> =
        combine(
            refreshCounter,
            serviceConnected,
            setupPreferencesStore.accessibilityWasEverEnabled,
            setupPreferencesStore.categoriesOnboardingCompleted
        ) { _, connected, wasEverEnabled, categoriesCompleted ->
            ReadinessInputs(
                snapshot = readinessChecker.check(),
                serviceConnected = connected,
                accessibilityWasEverEnabled = wasEverEnabled,
                categoriesOnboardingCompleted = categoriesCompleted
            )
        }.flatMapLatest { inputs ->
            flow {
                if (!inputs.categoriesOnboardingCompleted) {
                    emit(HomeUiState(readiness = HomeReadiness.Loading, needsCategoriesOnboarding = true))
                } else if (inputs.snapshot.accessibilityEnabled && !inputs.serviceConnected) {
                    // Mientras dura la gracia no se sabe si el servicio va a conectar: no se muestra
                    // "Todo listo ✓" para no pasar después a "El botón se apagó".
                    emit(HomeUiState(readiness = HomeReadiness.Loading))
                    delay(serviceConnectionGraceMs)
                    emit(buildState(inputs, serviceConnectionGraceExpired = true))
                } else {
                    emit(buildState(inputs, serviceConnectionGraceExpired = false))
                }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS, replayExpirationMillis = 0L),
            initialValue = HomeUiState(readiness = HomeReadiness.Loading)
        )

    /** Vuelve a consultar los permisos y el servicio de accesibilidad (típico en `ON_RESUME`). */
    fun refresh() {
        refreshCounter.value += 1
    }

    private fun buildState(inputs: ReadinessInputs, serviceConnectionGraceExpired: Boolean): HomeUiState = HomeUiState(
        readiness =
            evaluateHomeReadiness(
                accessibilityEnabled = inputs.snapshot.accessibilityEnabled,
                serviceConnected = inputs.serviceConnected,
                microphoneGranted = inputs.snapshot.microphoneGranted,
                accessibilityWasEverEnabled = inputs.accessibilityWasEverEnabled,
                serviceConnectionGraceExpired = serviceConnectionGraceExpired
            )
    )

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        /** Tiempo de gracia para que Android reconecte el servicio al volver a primer plano. */
        const val DEFAULT_SERVICE_CONNECTION_GRACE_MS = 3_000L

        fun factory(
            readinessChecker: CaptureReadinessChecker,
            setupPreferencesStore: SetupPreferencesStore,
            serviceConnected: Flow<Boolean> = CaptureDiagnostics.serviceConnected,
            serviceConnectionGraceMs: Long = DEFAULT_SERVICE_CONNECTION_GRACE_MS
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    readinessChecker = readinessChecker,
                    setupPreferencesStore = setupPreferencesStore,
                    serviceConnected = serviceConnected,
                    serviceConnectionGraceMs = serviceConnectionGraceMs
                )
            }
        }
    }
}
