package io.github.glfrancodev.gastos.ui.home

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.DeviceReadinessSnapshot
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.settings.createSettingsDataStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun redirectsToCategoriesOnboardingUntilCompletedWithoutFlashingReadiness() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "onboarding_redirect.preferences_pb") }
            )
        // Aunque el servicio figure activo (actualización desde F3), falta elegir categorías.
        store.markAccessibilityEnabled()
        val viewModel =
            HomeViewModel(
                readinessChecker =
                    CaptureReadinessChecker {
                        DeviceReadinessSnapshot(accessibilityEnabled = true, microphoneGranted = true)
                    },
                setupPreferencesStore = store,
                serviceConnected = MutableStateFlow(true)
            )
        assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Loading)
        assertThat(viewModel.uiState.value.needsCategoriesOnboarding).isFalse()

        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val redirectState = viewModel.uiState.first { it.needsCategoriesOnboarding }
        assertThat(redirectState.needsCategoriesOnboarding).isTrue()
        assertThat(redirectState.readiness).isEqualTo(HomeReadiness.Loading)

        // Al completar la elección de categorías, Inicio muestra el estado real sin redirigir.
        store.markCategoriesOnboardingCompleted()
        val readyState = viewModel.uiState.first { it.readiness == HomeReadiness.Ready }
        assertThat(readyState.needsCategoriesOnboarding).isFalse()
        assertThat(readyState.readiness).isEqualTo(HomeReadiness.Ready)

        collector.cancel()
    }

    @Test
    fun startsInLoadingThenShowsNeedsAttentionAndReactsToServiceConnectionWithoutWritingStore() =
        runTest(testDispatcher) {
            val store =
                SetupPreferencesStore(
                    createSettingsDataStore(backgroundScope) { File(tempFolder.root, "home.preferences_pb") }
                )
            store.markCategoriesOnboardingCompleted()
            var snapshot = DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = false)
            val serviceConnected = MutableStateFlow(false)

            val viewModel =
                HomeViewModel(
                    readinessChecker = CaptureReadinessChecker { snapshot },
                    setupPreferencesStore = store,
                    serviceConnected = serviceConnected
                )
            // Antes de leer DataStore arranca en Loading (sin parpadeo).
            assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Loading)

            val collector = backgroundScope.launch { viewModel.uiState.collect {} }

            val needsBoth =
                viewModel.uiState.first { it.readiness != HomeReadiness.Loading }
            assertThat(needsBoth.readiness)
                .isEqualTo(
                    HomeReadiness.NeedsAttention(
                        missing =
                            listOf(
                                MissingRequirement.ACCESSIBILITY_SERVICE,
                                MissingRequirement.MICROPHONE_PERMISSION
                            ),
                        primaryAction = HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
                    )
                )

            // Al conectarse el servicio actualiza al instante y no escribe la marca desde el ViewModel.
            serviceConnected.value = true
            val needsMic =
                viewModel.uiState.first { state ->
                    state.readiness ==
                        HomeReadiness.NeedsAttention(
                            missing = listOf(MissingRequirement.MICROPHONE_PERMISSION),
                            primaryAction = HomePrimaryAction.OPEN_APP_SETTINGS
                        )
                }
            assertThat(needsMic.readiness)
                .isEqualTo(
                    HomeReadiness.NeedsAttention(
                        missing = listOf(MissingRequirement.MICROPHONE_PERMISSION),
                        primaryAction = HomePrimaryAction.OPEN_APP_SETTINGS
                    )
                )
            assertThat(store.accessibilityWasEverEnabled.first()).isFalse()

            // Al conceder el micrófono y volver (ON_RESUME) pasa a Ready.
            snapshot = DeviceReadinessSnapshot(accessibilityEnabled = true, microphoneGranted = true)
            viewModel.refresh()
            val ready = viewModel.uiState.first { it.readiness == HomeReadiness.Ready }
            assertThat(ready.readiness).isEqualTo(HomeReadiness.Ready)

            collector.cancel()
        }

    @Test
    fun showsServiceTurnedOffImmediatelyWhenMarkerWasPersistedAndToggleIsOff() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "persisted.preferences_pb") }
            )
        store.markCategoriesOnboardingCompleted()
        store.markAccessibilityEnabled()

        val viewModel =
            HomeViewModel(
                readinessChecker =
                    CaptureReadinessChecker {
                        DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = true)
                    },
                setupPreferencesStore = store,
                serviceConnected = MutableStateFlow(false)
            )
        assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Loading)

        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val state = viewModel.uiState.first { it.readiness != HomeReadiness.Loading }
        assertThat(state.readiness).isEqualTo(HomeReadiness.ServiceTurnedOff)

        collector.cancel()
    }

    @Test
    fun gracePeriodStaysReadyWhenServiceConnectsInTime() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "grace_ok.preferences_pb") }
            )
        store.markCategoriesOnboardingCompleted()
        val serviceConnected = MutableStateFlow(false)
        val viewModel =
            HomeViewModel(
                readinessChecker =
                    CaptureReadinessChecker {
                        DeviceReadinessSnapshot(accessibilityEnabled = true, microphoneGranted = true)
                    },
                setupPreferencesStore = store,
                serviceConnected = serviceConnected,
                serviceConnectionGraceMs = 3_000L
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        // Durante la gracia queda en Loading: no promete "Todo listo ✓" antes de saber si conecta.
        runCurrent()
        assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Loading)

        // El servicio reconecta a los 1,5 s (antes de los 3 s de gracia).
        advanceTimeBy(1_500L)
        runCurrent()
        assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Loading)

        serviceConnected.value = true
        runCurrent()
        assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Ready)

        // Pasados los 3 s sigue Ready porque el servicio ya conectó.
        advanceTimeBy(5_000L)
        runCurrent()
        assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Ready)

        collector.cancel()
    }

    @Test
    fun gracePeriodShowsServiceTurnedOffWhenEnabledInSettingsButNeverConnectsAndRecoversOnConnect() =
        runTest(testDispatcher) {
            val store =
                SetupPreferencesStore(
                    createSettingsDataStore(backgroundScope) { File(tempFolder.root, "grace_expired.preferences_pb") }
                )
            store.markCategoriesOnboardingCompleted()
            val serviceConnected = MutableStateFlow(false)
            val viewModel =
                HomeViewModel(
                    readinessChecker =
                        CaptureReadinessChecker {
                            DeviceReadinessSnapshot(accessibilityEnabled = true, microphoneGranted = true)
                        },
                    setupPreferencesStore = store,
                    serviceConnected = serviceConnected,
                    serviceConnectionGraceMs = 3_000L
                )
            val collector = backgroundScope.launch { viewModel.uiState.collect {} }

            // Durante la gracia no muestra ni el aviso ni "Todo listo ✓".
            runCurrent()
            assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Loading)

            advanceTimeBy(2_999L)
            runCurrent()
            assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Loading)

            // Al cumplirse los 3 s sin conexión, muestra el aviso de servicio apagado.
            advanceTimeBy(1L)
            runCurrent()
            assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.ServiceTurnedOff)

            // Si el servicio se conecta después del aviso, vuelve al instante a Ready.
            serviceConnected.value = true
            runCurrent()
            assertThat(viewModel.uiState.value.readiness).isEqualTo(HomeReadiness.Ready)

            collector.cancel()
        }
}
