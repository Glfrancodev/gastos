package io.github.glfrancodev.gastos.ui.setup

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.DeviceReadinessSnapshot
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.InstalledApp
import io.github.glfrancodev.gastos.settings.InstalledAppsProvider
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.settings.createSettingsDataStore
import java.io.File
import java.io.IOException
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
class SetupWizardViewModelTest {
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
    fun tracksMicrophonePermissionEscalationAndGrant() = runTest(testDispatcher) {
        val dataStore = createSettingsDataStore(backgroundScope) { File(tempFolder.root, "mic.preferences_pb") }
        var snapshot = DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = false)
        val viewModel =
            SetupWizardViewModel(
                dependencies =
                    SetupWizardDependencies(
                        readinessChecker = CaptureReadinessChecker { snapshot },
                        unusedAppRestrictionsChecker =
                            UnusedAppRestrictionsChecker { UnusedAppRestrictionsStatus.RESTRICTED },
                        setupPreferencesStore = SetupPreferencesStore(dataStore),
                        bankAppsRepository = BankAppsRepository(dataStore, knownPackages = emptySet()),
                        installedAppsProvider = fakeInstalledAppsProvider { emptyList() }
                    ),
                serviceConnected = MutableStateFlow(false)
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        // Never asked yet -> RequestPermission even when rationale is false.
        viewModel.refresh(shouldShowMicrophoneRationale = false)
        testScheduler.advanceUntilIdle()
        assertThat(viewModel.uiState.value.step(SetupStepId.MICROPHONE).action)
            .isEqualTo(SetupStepAction.RequestMicrophonePermission)

        // First denial: rationale becomes true -> still uses RequestPermission.
        viewModel.onMicrophonePermissionResult(granted = false, shouldShowMicrophoneRationale = true)
        testScheduler.advanceUntilIdle()
        assertThat(viewModel.uiState.value.step(SetupStepId.MICROPHONE).action)
            .isEqualTo(SetupStepAction.RequestMicrophonePermission)

        // Second denial: rationale becomes false -> permanently denied -> App Details Settings.
        viewModel.onMicrophonePermissionResult(granted = false, shouldShowMicrophoneRationale = false)
        val permanentlyDenied =
            viewModel.uiState.first { state ->
                state.step(SetupStepId.MICROPHONE).action == SetupStepAction.OpenAppDetails
            }
        assertThat(permanentlyDenied.step(SetupStepId.MICROPHONE).detail)
            .isEqualTo(SetupStepDetail.Microphone(MicrophonePermissionState.PERMANENTLY_DENIED))

        // Granted later via App Settings and refreshed on ON_RESUME.
        snapshot = DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = true)
        viewModel.refresh(shouldShowMicrophoneRationale = false)
        val granted =
            viewModel.uiState.first { state ->
                state.step(SetupStepId.MICROPHONE).status == SetupStepStatus.Done
            }
        assertThat(granted.step(SetupStepId.MICROPHONE).action).isNull()

        collector.cancel()
    }

    @Test
    fun tracksAccessibilityAutoRevokeAndInstalledBankCount() = runTest(testDispatcher) {
        val dataStore = createSettingsDataStore(backgroundScope) { File(tempFolder.root, "wizard.preferences_pb") }
        val bankAppsRepository = BankAppsRepository(dataStore, knownPackages = setOf("bo.bank.union", "bo.bank.altoke"))
        var restrictionsStatus = UnusedAppRestrictionsStatus.RESTRICTED
        val installedApps =
            listOf(
                InstalledApp(packageName = "bo.bank.union", displayName = "Banco Unión"),
                InstalledApp(packageName = "com.whatsapp", displayName = "WhatsApp")
            )
        val serviceConnected = MutableStateFlow(false)

        val viewModel =
            SetupWizardViewModel(
                dependencies =
                    SetupWizardDependencies(
                        readinessChecker =
                            CaptureReadinessChecker {
                                DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = true)
                            },
                        unusedAppRestrictionsChecker = UnusedAppRestrictionsChecker { restrictionsStatus },
                        setupPreferencesStore = SetupPreferencesStore(dataStore),
                        bankAppsRepository = bankAppsRepository,
                        installedAppsProvider = fakeInstalledAppsProvider { installedApps }
                    ),
                serviceConnected = serviceConnected
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.refresh(shouldShowMicrophoneRationale = false)
        val initial =
            viewModel.uiState.first { state ->
                state.step(SetupStepId.BANK_APPS).detail == SetupStepDetail.BankApps(enabledInstalledCount = 1)
            }
        assertThat(initial.step(SetupStepId.ACCESSIBILITY).status).isEqualTo(SetupStepStatus.Pending)
        assertThat(initial.step(SetupStepId.UNUSED_APP_RESTRICTIONS).status).isEqualTo(SetupStepStatus.Pending)

        // Service connects reactively -> accessibility Done and restricted settings notes it.
        serviceConnected.value = true
        val accessibilityDone =
            viewModel.uiState.first { state ->
                state.step(SetupStepId.ACCESSIBILITY).status == SetupStepStatus.Done
            }
        assertThat(accessibilityDone.step(SetupStepId.RESTRICTED_SETTINGS).detail)
            .isEqualTo(SetupStepDetail.RestrictedSettings(accessibilityAlreadyEnabled = true))

        // Exempting auto-revoke and enabling a second installed app updates both steps.
        restrictionsStatus = UnusedAppRestrictionsStatus.EXEMPT
        bankAppsRepository.setEnabled("com.whatsapp", enabled = true)
        viewModel.refresh(shouldShowMicrophoneRationale = false)

        val updated =
            viewModel.uiState.first { state ->
                state.step(SetupStepId.UNUSED_APP_RESTRICTIONS).status == SetupStepStatus.Done &&
                    state.step(SetupStepId.BANK_APPS).detail == SetupStepDetail.BankApps(enabledInstalledCount = 2)
            }
        assertThat(updated.step(SetupStepId.UNUSED_APP_RESTRICTIONS).action).isNull()

        collector.cancel()
    }

    @Test
    fun degradesGracefullyWhenCheckersThrow() = runTest(testDispatcher) {
        val dataStore = createSettingsDataStore(backgroundScope) { File(tempFolder.root, "errors.preferences_pb") }
        val viewModel =
            SetupWizardViewModel(
                dependencies =
                    SetupWizardDependencies(
                        readinessChecker =
                            CaptureReadinessChecker {
                                DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = false)
                            },
                        unusedAppRestrictionsChecker =
                            UnusedAppRestrictionsChecker { throw IOException("unavailable") },
                        setupPreferencesStore = SetupPreferencesStore(dataStore),
                        bankAppsRepository = BankAppsRepository(dataStore, knownPackages = emptySet()),
                        installedAppsProvider = fakeInstalledAppsProvider { throw IllegalStateException("pm failed") }
                    ),
                serviceConnected = MutableStateFlow(false)
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.refresh(shouldShowMicrophoneRationale = false)
        testScheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.step(SetupStepId.UNUSED_APP_RESTRICTIONS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(state.step(SetupStepId.BANK_APPS).status).isEqualTo(SetupStepStatus.Instruction)
        assertThat(state.step(SetupStepId.BANK_APPS).detail)
            .isEqualTo(SetupStepDetail.BankApps(enabledInstalledCount = null))

        collector.cancel()
    }

    private fun SetupWizardUiState.step(id: SetupStepId): SetupStep = steps.first { it.id == id }

    private fun fakeInstalledAppsProvider(loader: () -> List<InstalledApp>): InstalledAppsProvider =
        object : InstalledAppsProvider {
            override suspend fun loadLauncherApps(): List<InstalledApp> = loader()
        }
}
