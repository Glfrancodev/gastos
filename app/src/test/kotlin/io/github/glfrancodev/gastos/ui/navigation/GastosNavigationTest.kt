package io.github.glfrancodev.gastos.ui.navigation

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.DeviceReadinessSnapshot
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.ui.theme.GastosTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GastosNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: GastosDatabase
    private lateinit var categoryRepository: CategoryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = GastosDatabase.inMemoryBuilder(context).allowMainThreadQueries().build()
        categoryRepository = CategoryRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun onboardingCompletedInSessionGuardPreventsBounceWithStaleFalseState() {
        // DataStore que sigue emitiendo preferencias vacías (false) incluso tras updateData,
        // simulando un estado viejo en HomeViewModel al volver a Inicio tras tocar "Listo".
        val staleDataStore =
            object : DataStore<Preferences> {
                override val data: Flow<Preferences> = flowOf(emptyPreferences())

                override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                    transform(emptyPreferences())
            }
        val setupStore = SetupPreferencesStore(staleDataStore)

        composeRule.setContent {
            GastosTheme {
                GastosNavigationHost(
                    readinessChecker =
                        CaptureReadinessChecker {
                            DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = false)
                        },
                    setupPreferencesStore = setupStore,
                    categoryRepository = categoryRepository
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Elegí tus categorías").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Listo").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Gastos").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Gastos").assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithText("Elegí tus categorías").fetchSemanticsNodes()).isEmpty()
    }

    @Test
    fun backPressOnCategoryOnboardingFallsThroughInsteadOfLoopingToHome() {
        var fellThroughToActivity = false
        val rootBackCallback =
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    fellThroughToActivity = true
                }
            }
        composeRule.activity.onBackPressedDispatcher.addCallback(composeRule.activity, rootBackCallback)

        val neverCompletedDataStore =
            object : DataStore<Preferences> {
                override val data: Flow<Preferences> = flowOf(emptyPreferences())

                override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                    transform(emptyPreferences())
            }

        composeRule.setContent {
            GastosTheme {
                GastosNavigationHost(
                    readinessChecker =
                        CaptureReadinessChecker {
                            DeviceReadinessSnapshot(accessibilityEnabled = false, microphoneGranted = false)
                        },
                    setupPreferencesStore = SetupPreferencesStore(neverCompletedDataStore),
                    categoryRepository = categoryRepository
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Elegí tus categorías").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertThat(fellThroughToActivity).isTrue()
        composeRule.onNodeWithText("Elegí tus categorías").assertIsDisplayed()
        assertThat(composeRule.onAllNodesWithText("Gastos").fetchSemanticsNodes()).isEmpty()
    }
}
