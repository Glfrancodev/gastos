package io.github.glfrancodev.gastos.ui.categories

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.processing.ProcessingTrigger
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Estado de la pantalla inicial de elección de categorías (D6 y D12). */
data class CategoryOnboardingUiState(
    val categories: List<Category> = emptyList(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val saveError: Boolean = false,
    val completed: Boolean = false
)

/**
 * Coordina la elección inicial de categorías para la usuaria principal: observa las categorías
 * sembradas desde [CategoryRepository], persiste cada cambio sin borrar ninguna y, al confirmar
 * con "Listo", marca el onboarding como completado en [SetupPreferencesStore].
 */
class CategoryOnboardingViewModel(
    private val categoryRepository: CategoryRepository,
    private val setupPreferencesStore: SetupPreferencesStore,
    private val processingTrigger: ProcessingTrigger = ProcessingTrigger {}
) : ViewModel() {
    private val saving = MutableStateFlow(false)
    private val saveError = MutableStateFlow(false)
    private val completed = MutableStateFlow(false)
    private val writeMutex = Mutex()

    private val loadedCategories: StateFlow<List<Category>?> =
        categoryRepository
            .observeAll()
            .map<List<Category>, List<Category>?> { it }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = null
            )

    val uiState: StateFlow<CategoryOnboardingUiState> =
        combine(loadedCategories, saving, saveError, completed) { categories, isSaving, hasError, isCompleted ->
            CategoryOnboardingUiState(
                categories = categories.orEmpty(),
                isLoading = categories == null,
                isSaving = isSaving,
                saveError = hasError,
                completed = isCompleted
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = CategoryOnboardingUiState(isLoading = true)
        )

    /**
     * Habilita o deshabilita una categoría (la protección de "Otros" vive en el DAO y el
     * repositorio). [writeMutex] es FIFO, así que cualquier toque encolado antes de tocar "Listo"
     * se completa antes de que [onConfirm] cierre el onboarding.
     */
    fun onToggleCategory(id: String, enabled: Boolean) {
        if (saving.value || completed.value) return
        saveError.value = false
        viewModelScope.launch {
            writeMutex.withLock {
                try {
                    categoryRepository.setEnabled(id, enabled)
                } catch (_: SQLiteException) {
                    saveError.value = true
                }
            }
        }
    }

    /**
     * Espera a que terminen los cambios pendientes en Room y marca el onboarding de categorías
     * como completado y encola el procesamiento (las capturas esperaban las categorías).
     */
    fun onConfirm() {
        if (saving.value || completed.value) return
        saving.value = true
        saveError.value = false
        viewModelScope.launch {
            try {
                writeMutex.withLock {
                    setupPreferencesStore.markCategoriesOnboardingCompleted()
                }
                completed.value = true
                processingTrigger.requestProcessing()
            } catch (_: IOException) {
                saveError.value = true
            } finally {
                saving.value = false
            }
        }
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L

        fun factory(
            categoryRepository: CategoryRepository,
            setupPreferencesStore: SetupPreferencesStore,
            processingTrigger: ProcessingTrigger = ProcessingTrigger {}
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CategoryOnboardingViewModel(
                    categoryRepository = categoryRepository,
                    setupPreferencesStore = setupPreferencesStore,
                    processingTrigger = processingTrigger
                )
            }
        }
    }
}
