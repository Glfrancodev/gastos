package io.github.glfrancodev.gastos.ui.home

import assertk.assertThat
import assertk.assertions.isEqualTo
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.DeviceReadinessSnapshot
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
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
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
    fun refreshesStatusOnResumeAndReactsToServiceConnection() = runTest(testDispatcher) {
        var snapshot = DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = false)
        val checker = CaptureReadinessChecker { snapshot }
        val serviceConnected = MutableStateFlow(false)

        val viewModel = HomeViewModel(checker, serviceConnected, initialServiceConnected = false)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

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

        // Enabling accessibility via serviceConnected updates immediately without needing refresh().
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

        // Returning from Android Settings with mic granted + accessibility enabled turns it Ready.
        snapshot = DeviceReadinessSnapshot(accessibilityEnabled = true, microphoneGranted = true)
        serviceConnected.value = false
        viewModel.refresh()
        val ready = viewModel.uiState.first { it.readiness == HomeReadiness.Ready }
        assertThat(ready.readiness).isEqualTo(HomeReadiness.Ready)

        collector.cancel()
    }
}
