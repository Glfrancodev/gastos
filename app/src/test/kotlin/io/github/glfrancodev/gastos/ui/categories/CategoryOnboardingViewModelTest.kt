package io.github.glfrancodev.gastos.ui.categories

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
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
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.settings.createSettingsDataStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CategoryOnboardingViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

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
    fun loadsDefaultCategoriesTogglesSelectionKeepsOtherFixedAndCompletesOnboarding() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "onboarding.preferences_pb") }
            )
        val viewModel = CategoryOnboardingViewModel(repository, store)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val loaded = viewModel.uiState.first { !it.isLoading }
        assertThat(loaded.categories).isEqualTo(DefaultCategories.ALL)
        assertThat(loaded.completed).isFalse()

        viewModel.onToggleCategory("ropa", false)
        viewModel.onToggleCategory(Category.OTHER_ID, false)
        advanceUntilIdle()

        val afterToggle = viewModel.uiState.first { state -> state.categories.any { it.id == "ropa" && !it.enabled } }
        assertThat(afterToggle.categories.first { it.id == "ropa" }.enabled).isFalse()
        assertThat(afterToggle.categories.first { it.id == Category.OTHER_ID }.enabled).isTrue()

        viewModel.onConfirm()
        advanceUntilIdle()

        val finished = viewModel.uiState.first { it.completed }
        assertThat(finished.completed).isTrue()
        assertThat(finished.isSaving).isFalse()
        assertThat(finished.saveError).isFalse()
        assertThat(store.categoriesOnboardingCompleted.first()).isTrue()

        // Después de confirmar, un toque tardío no cambia la selección guardada.
        viewModel.onToggleCategory("casa", false)
        advanceUntilIdle()
        assertThat(repository.get("casa")?.enabled).isEqualTo(true)

        collector.cancel()
    }

    @Test
    fun exposesSaveErrorAndAllowsRetryWhenPreferencesWriteFails() = runTest(testDispatcher) {
        var shouldFail = true
        val flakyDataStore =
            object : DataStore<Preferences> {
                override val data: Flow<Preferences> = flowOf(emptyPreferences())

                override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                    if (shouldFail) throw IOException("disk full")
                    return transform(emptyPreferences())
                }
            }
        val viewModel = CategoryOnboardingViewModel(repository, SetupPreferencesStore(flakyDataStore))
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.uiState.first { !it.isLoading }

        viewModel.onConfirm()
        advanceUntilIdle()
        val errorState = viewModel.uiState.first { it.saveError }
        assertThat(errorState.completed).isFalse()
        assertThat(errorState.isSaving).isFalse()

        shouldFail = false
        viewModel.onConfirm()
        advanceUntilIdle()
        val recovered = viewModel.uiState.first { it.completed }
        assertThat(recovered.saveError).isFalse()
        assertThat(recovered.completed).isTrue()

        collector.cancel()
    }
}
