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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    val isLoading: Boolean = true,
    val loadError: Boolean = false
)

private sealed interface InstalledAppsLoadState {
    data object Loading : InstalledAppsLoadState

    data class Loaded(val apps: List<InstalledApp>) : InstalledAppsLoadState

    data object Error : InstalledAppsLoadState
}

/**
 * Coordina la lista de apps instaladas con las bancas guardadas en [BankAppsRepository].
 */
class BankAppsViewModel(
    private val repository: BankAppsRepository,
    private val installedAppsProvider: InstalledAppsProvider
) : ViewModel() {
    private val loadState = MutableStateFlow<InstalledAppsLoadState>(InstalledAppsLoadState.Loading)
    private val searchQuery = MutableStateFlow("")
    private var refreshJob: Job? = null

    val uiState: StateFlow<BankAppsUiState> =
        combine(loadState, repository.enabledPackages, searchQuery) { currentLoad, enabled, query ->
            when (currentLoad) {
                InstalledAppsLoadState.Loading ->
                    BankAppsUiState(query = query, isLoading = true, loadError = false)

                InstalledAppsLoadState.Error ->
                    BankAppsUiState(query = query, isLoading = false, loadError = true)

                is InstalledAppsLoadState.Loaded -> {
                    val filtered = buildBankAppList(currentLoad.apps, enabled, query)
                    val enabledInstalledCount = currentLoad.apps.count { it.packageName in enabled }
                    BankAppsUiState(
                        apps = filtered,
                        query = query,
                        enabledCount = enabledInstalledCount,
                        isLoading = false,
                        loadError = false
                    )
                }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = BankAppsUiState(isLoading = true)
        )

    init {
        refreshInstalledApps()
    }

    /** Recarga las apps instaladas; si falla con una excepción no fatal muestra estado de error. */
    // PackageManager puede lanzar RuntimeException/SecurityException/DeadSystemException:
    // capturamos excepciones no fatales para que la pantalla no quede colgada en carga.
    @Suppress("TooGenericExceptionCaught")
    fun refreshInstalledApps() {
        refreshJob?.cancel()
        if (loadState.value is InstalledAppsLoadState.Error) {
            loadState.value = InstalledAppsLoadState.Loading
        }
        refreshJob =
            viewModelScope.launch {
                loadState.value =
                    try {
                        InstalledAppsLoadState.Loaded(installedAppsProvider.loadLauncherApps())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        InstalledAppsLoadState.Error
                    }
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
