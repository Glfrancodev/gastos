package io.github.glfrancodev.gastos.ui.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import io.github.glfrancodev.gastos.settings.BankApp
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.InstalledApp
import io.github.glfrancodev.gastos.settings.InstalledAppsProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class BankAppsViewModelTest {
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
    fun loadsInstalledAppsWithKnownBanksEnabledAndSupportsToggleSearchReset() = runTest(testDispatcher) {
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { File(tempFolder.root, "vm_settings.preferences_pb") }
            )
        val repository = BankAppsRepository(dataStore)
        val fakeProvider =
            object : InstalledAppsProvider {
                override suspend fun loadLauncherApps(): List<InstalledApp> = listOf(
                    InstalledApp("com.bancosol.altoke", "Altoke"),
                    InstalledApp("com.bcp.bo.wallet", "Yape Bolivia"),
                    InstalledApp("com.whatsapp", "WhatsApp")
                )
            }
        val viewModel = BankAppsViewModel(repository, fakeProvider)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        advanceUntilIdle()
        val initial = viewModel.uiState.first { !it.isLoading }
        assertThat(initial.isLoading).isFalse()
        assertThat(initial.enabledCount).isEqualTo(2)
        assertThat(initial.apps)
            .containsExactly(
                BankApp("com.bancosol.altoke", "Altoke", enabled = true),
                BankApp("com.bcp.bo.wallet", "Yape Bolivia", enabled = true),
                BankApp("com.whatsapp", "WhatsApp", enabled = false)
            )

        viewModel.onToggleBankApp("com.whatsapp", enabled = true)
        viewModel.onToggleBankApp("com.bcp.bo.wallet", enabled = false)
        val toggled =
            viewModel.uiState.first { state ->
                state.apps.any { it.packageName == "com.whatsapp" && it.enabled } &&
                    state.apps.any { it.packageName == "com.bcp.bo.wallet" && !it.enabled }
            }
        assertThat(toggled.enabledCount).isEqualTo(2)
        assertThat(toggled.apps)
            .containsExactly(
                BankApp("com.bancosol.altoke", "Altoke", enabled = true),
                BankApp("com.whatsapp", "WhatsApp", enabled = true),
                BankApp("com.bcp.bo.wallet", "Yape Bolivia", enabled = false)
            )

        viewModel.onQueryChange("yape")
        val filtered = viewModel.uiState.first { it.query == "yape" }
        assertThat(filtered.enabledCount).isEqualTo(2)
        assertThat(filtered.apps)
            .containsExactly(BankApp("com.bcp.bo.wallet", "Yape Bolivia", enabled = false))

        viewModel.onQueryChange("")
        viewModel.onResetToDefaults()
        val reset =
            viewModel.uiState.first { state ->
                state.query.isEmpty() &&
                    state.apps.any { it.packageName == "com.bcp.bo.wallet" && it.enabled } &&
                    state.apps.any { it.packageName == "com.whatsapp" && !it.enabled }
            }
        assertThat(reset.apps)
            .containsExactly(
                BankApp("com.bancosol.altoke", "Altoke", enabled = true),
                BankApp("com.bcp.bo.wallet", "Yape Bolivia", enabled = true),
                BankApp("com.whatsapp", "WhatsApp", enabled = false)
            )

        collector.cancel()
    }
}
