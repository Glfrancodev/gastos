package io.github.glfrancodev.gastos.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.CategoryRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Estado de la pantalla Ajustes → Categorías. */
data class CategoriesSettingsUiState(
    val categories: List<Category> = emptyList(),
    val enabledCount: Int = 0,
    val isLoading: Boolean = true
)

/** Coordina la lista de categorías y su habilitación en Ajustes → Categorías. */
class CategoriesSettingsViewModel(private val categoryRepository: CategoryRepository) : ViewModel() {
    val uiState: StateFlow<CategoriesSettingsUiState> =
        categoryRepository
            .observeAll()
            .map { categories ->
                CategoriesSettingsUiState(
                    categories = categories,
                    enabledCount = categories.count { it.enabled },
                    isLoading = false
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = CategoriesSettingsUiState(isLoading = true)
            )

    /** Habilita o deshabilita una categoría (salvo "Otros", que siempre queda activa). */
    fun onToggleCategory(id: String, enabled: Boolean) {
        if (!enabled && id == Category.OTHER_ID) return
        viewModelScope.launch {
            categoryRepository.setEnabled(id, enabled)
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(categoryRepository: CategoryRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CategoriesSettingsViewModel(categoryRepository = categoryRepository)
            }
        }
    }
}
