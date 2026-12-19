package io.github.glfrancodev.gastos.ui.home

import assertk.assertThat
import assertk.assertions.isEqualTo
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
import kotlinx.coroutines.test.resetMain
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
    fun refreshesStatusOnResumePersistsMarkerAndDetectsServiceTurnedOff() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "home.preferences_pb") }
            )
        var snapshot = DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = false)
        val checker = CaptureReadinessChecker { snapshot }
        val serviceConnected = MutableStateFlow(false)

        val viewModel =
            HomeViewModel(
                readinessChecker = checker,
                setupPreferencesStore = store,
                serviceConnected = serviceConnected,
                initialServiceConnected = false
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        // Nunca configurado: muestra NeedsAttention.
        assertThat(viewModel.uiState.value.readiness)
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

        // Al conectarse el servicio actualiza al instante y persiste la marca en DataStore.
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
        assertThat(store.accessibilityWasEverEnabled.first { it }).isTrue()

        // Al conceder el micrófono y volver (ON_RESUME) pasa a Ready.
        snapshot = DeviceReadinessSnapshot(accessibilityEnabled = true, microphoneGranted = true)
        serviceConnected.value = false
        viewModel.refresh()
        val ready = viewModel.uiState.first { it.readiness == HomeReadiness.Ready }
        assertThat(ready.readiness).isEqualTo(HomeReadiness.Ready)

        // Si después el sistema apaga el servicio, muestra ServiceTurnedOff en lugar de "nunca configurado".
        snapshot = DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = true)
        viewModel.refresh()
        val turnedOff =
            viewModel.uiState.first {
                it.readiness == HomeReadiness.ServiceTurnedOff(microphoneAlsoMissing = false)
            }
        assertThat(turnedOff.readiness).isEqualTo(HomeReadiness.ServiceTurnedOff(microphoneAlsoMissing = false))

        collector.cancel()
    }

    @Test
    fun showsServiceTurnedOffImmediatelyWhenMarkerWasPersistedBeforeProcessRestart() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "persisted.preferences_pb") }
            )
        store.markAccessibilityEnabled()

        val viewModel =
            HomeViewModel(
                readinessChecker =
                    CaptureReadinessChecker {
                        DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = true)
                    },
                setupPreferencesStore = store,
                serviceConnected = MutableStateFlow(false),
                initialServiceConnected = false
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val state =
            viewModel.uiState.first {
                it.readiness == HomeReadiness.ServiceTurnedOff(microphoneAlsoMissing = false)
            }
        assertThat(state.readiness).isEqualTo(HomeReadiness.ServiceTurnedOff(microphoneAlsoMissing = false))

        collector.cancel()
    }
}
