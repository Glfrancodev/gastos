package io.github.glfrancodev.gastos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.settings.BankApp
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.InstalledApp
import io.github.glfrancodev.gastos.settings.InstalledAppsProvider
import io.github.glfrancodev.gastos.settings.buildBankAppList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Estado de la pantalla Ajustes → Bancas. */
data class BankAppsUiState(
    val apps: List<BankApp> = emptyList(),
    val query: String = "",
    val enabledCount: Int = 0,
    val isLoading: Boolean = true
)

/**
 * Coordina la lista de apps instaladas con las bancas guardadas en [BankAppsRepository].
 */
class BankAppsViewModel(
    private val repository: BankAppsRepository,
    private val installedAppsProvider: InstalledAppsProvider
) : ViewModel() {
    private val installedApps = MutableStateFlow<List<InstalledApp>?>(null)
    private val searchQuery = MutableStateFlow("")

    val uiState: StateFlow<BankAppsUiState> =
        combine(installedApps, repository.enabledPackages, searchQuery) { installed, enabled, query ->
            if (installed == null) {
                BankAppsUiState(query = query, isLoading = true)
            } else {
                val filtered = buildBankAppList(installed, enabled, query)
                val enabledInstalledCount = installed.count { it.packageName in enabled }
                BankAppsUiState(
                    apps = filtered,
                    query = query,
                    enabledCount = enabledInstalledCount,
                    isLoading = false
                )
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = BankAppsUiState(isLoading = true)
        )

    init {
        refreshInstalledApps()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch {
            installedApps.value = installedAppsProvider.loadLauncherApps()
        }
    }

    fun onQueryChange(newQuery: String) {
        searchQuery.value = newQuery
    }

    fun onToggleBankApp(packageName: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setEnabled(packageName, enabled)
        }
    }

    fun onResetToDefaults() {
        viewModelScope.launch {
            repository.resetToDefaults()
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            repository: BankAppsRepository,
            installedAppsProvider: InstalledAppsProvider
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                BankAppsViewModel(
                    repository = repository,
                    installedAppsProvider = installedAppsProvider
                )
            }
        }
    }
}
