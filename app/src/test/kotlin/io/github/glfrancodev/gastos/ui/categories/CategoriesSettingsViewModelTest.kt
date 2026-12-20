package io.github.glfrancodev.gastos.ui.categories

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.data.GastosDatabase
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
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CategoriesSettingsViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var database: GastosDatabase
    private lateinit var repository: CategoryRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = GastosDatabase.inMemoryBuilder(context).allowMainThreadQueries().build()
        repository = CategoryRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun observesCategoriesUpdatesEnabledCountAndProtectsOther() = runTest(testDispatcher) {
        val viewModel = CategoriesSettingsViewModel(repository)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val initial = viewModel.uiState.first { !it.isLoading }
        assertThat(initial.categories).isEqualTo(DefaultCategories.ALL)
        assertThat(initial.enabledCount).isEqualTo(DefaultCategories.ALL.size)

        viewModel.onToggleCategory("transporte", false)
        advanceUntilIdle()

        val afterDisable = viewModel.uiState.first { it.enabledCount == DefaultCategories.ALL.size - 1 }
        assertThat(afterDisable.categories.first { it.id == "transporte" }.enabled).isFalse()

        // Intentar deshabilitar "Otros" no cambia nada.
        viewModel.onToggleCategory(Category.OTHER_ID, false)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.enabledCount).isEqualTo(DefaultCategories.ALL.size - 1)
        assertThat(viewModel.uiState.value.categories.first { it.id == Category.OTHER_ID }.enabled).isTrue()

        // Volver a habilitar "Transporte" restaura el conteo.
        viewModel.onToggleCategory("transporte", true)
        advanceUntilIdle()
        val restored = viewModel.uiState.first { it.enabledCount == DefaultCategories.ALL.size }
        assertThat(restored.categories.first { it.id == "transporte" }.enabled).isTrue()

        collector.cancel()
    }
}
