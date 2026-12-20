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
import io.github.glfrancodev.gastos.processing.ProcessingTrigger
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
        var processingRequests = 0
        val viewModel = CategoryOnboardingViewModel(repository, store, ProcessingTrigger { processingRequests++ })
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
        assertThat(processingRequests, name = "procesamiento pedido al elegir las categorías").isEqualTo(1)

        // Después de confirmar, un toque tardío no cambia la selección guardada.
        viewModel.onToggleCategory("casa", false)
        advanceUntilIdle()
        val categories = repository.observeAll().first()
        assertThat(categories.first { it.id == "casa" }.enabled).isTrue()

        collector.cancel()
    }

    @Test
    fun rapidDoubleTapFollowedByConfirmPersistsQueuedTogglesInOrder() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "rapid_taps.preferences_pb") }
            )
        val viewModel = CategoryOnboardingViewModel(repository, store)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.uiState.first { !it.isLoading }

        // Dos toques seguidos y confirmación inmediata sin esperar a que drenen las corrutinas.
        viewModel.onToggleCategory("ropa", false)
        viewModel.onToggleCategory("casa", false)
        viewModel.onToggleCategory("salud", false)
        viewModel.onToggleCategory("salud", true)
        viewModel.onConfirm()

        val finished = viewModel.uiState.first { it.completed }
        assertThat(finished.completed).isTrue()
        assertThat(store.categoriesOnboardingCompleted.first()).isTrue()
        val persisted = repository.observeAll().first().associateBy { it.id }
        assertThat(persisted.getValue("ropa").enabled).isFalse()
        assertThat(persisted.getValue("casa").enabled).isFalse()
        assertThat(persisted.getValue("salud").enabled).isTrue()

        collector.cancel()
    }

    @Test
    fun showsSaveErrorWithoutCrashingWhenSqliteFailsOnToggle() = runTest(testDispatcher) {
        val store =
            SetupPreferencesStore(
                createSettingsDataStore(backgroundScope) { File(tempFolder.root, "sqlite_error.preferences_pb") }
            )
        val viewModel = CategoryOnboardingViewModel(repository, store)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.uiState.first { !it.isLoading }

        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER fail_category_update
            BEFORE UPDATE ON categories
            BEGIN
                SELECT RAISE(ABORT, 'simulated sqlite error');
            END
            """.trimIndent()
        )

        viewModel.onToggleCategory("ropa", false)
        advanceUntilIdle()

        val errorState = viewModel.uiState.first { it.saveError }
        assertThat(errorState.saveError).isTrue()
        assertThat(errorState.completed).isFalse()

        // Al desaparecer la falla, un nuevo toque limpia el error y guarda.
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_category_update")
        viewModel.onToggleCategory("ropa", false)
        advanceUntilIdle()

        val recovered = viewModel.uiState.first { !it.saveError }
        assertThat(recovered.saveError).isFalse()
        assertThat(repository.observeAll().first().first { it.id == "ropa" }.enabled).isFalse()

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
