package io.github.glfrancodev.gastos

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/**
 * Smoke test: verifica la redirección inicial a categorías, el estado en vivo de Inicio y la
 * navegación a todos los accesos directos de Ajustes (Asistente de instalación, Bancas,
 * Categorías, Capturas, Inteligencia artificial, Exportar capturas, Diagnóstico avanzado),
 * incluida la recreación de la Activity.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    private val composeRule = createAndroidComposeRule<MainActivity>()

    /**
     * Restablece la marca de onboarding en el DataStore único del proceso antes de lanzar
     * [MainActivity] para que cada test empiece desde un estado determinístico.
     */
    private val resetOnboardingRule =
        object : TestWatcher() {
            override fun starting(description: Description) {
                runBlocking {
                    val context = ApplicationProvider.getApplicationContext<Context>()
                    context.appContainer.setupPreferencesStore.setCategoriesOnboardingCompleted(false)
                }
            }
        }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(resetOnboardingRule).around(composeRule)

    private fun completeCategoriesOnboarding() {
        val onboardingTitle = composeRule.activity.getString(R.string.categories_onboarding_title)
        val doneLabel = composeRule.activity.getString(R.string.categories_onboarding_done)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(onboardingTitle).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(doneLabel).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(homeTitle).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun firstOpenRedirectsToCategoriesOnboardingAndDoneLeadsToHomeAcrossRecreation() {
        val onboardingTitle = composeRule.activity.getString(R.string.categories_onboarding_title)
        val doneLabel = composeRule.activity.getString(R.string.categories_onboarding_done)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(onboardingTitle).fetchSemanticsNodes().isNotEmpty()
        }
        EXPECTED_D12_CATEGORY_NAMES.forEach { categoryName ->
            composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(categoryName))
            composeRule.onNodeWithText(categoryName).assertIsDisplayed()
        }
        composeRule.onNodeWithText(doneLabel).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(homeTitle).fetchSemanticsNodes().isNotEmpty()
        }

        // Al recrear la Activity no debe volver al onboarding de categorías.
        composeRule.activityRule.scenario.recreate()
        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
    }

    @Test
    fun showsHomeScreenWithLiveStatus() {
        completeCategoriesOnboarding()

        val title = composeRule.activity.getString(R.string.home_title)
        val missingTitle = composeRule.activity.getString(R.string.home_needs_setup_title)
        val primaryAction = composeRule.activity.getString(R.string.home_action_open_accessibility)

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(missingTitle).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(missingTitle).assertIsDisplayed()
        composeRule.onNodeWithText(primaryAction).assertIsDisplayed()
    }

    @Test
    fun opensExpensesFromHomeAndComesBack() {
        completeCategoriesOnboarding()

        val openExpenses = composeRule.activity.getString(R.string.home_action_open_expenses)
        val expensesTitle = composeRule.activity.getString(R.string.expenses_title)
        val emptyExpenses = composeRule.activity.getString(R.string.expenses_empty_title)
        val back = composeRule.activity.getString(R.string.settings_back)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(openExpenses).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(openExpenses).performScrollTo().performClick()
        composeRule.onNodeWithText(expensesTitle).assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(emptyExpenses).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(emptyExpenses).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
    }

    @Test
    fun opensSetupWizardFromSettingsThenBankAppsAndReturnsStepByStep() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val setupShortcut = composeRule.activity.getString(R.string.settings_setup_title)
        val setupTitle = composeRule.activity.getString(R.string.setup_title)
        val chooseBanksAction = composeRule.activity.getString(R.string.setup_step_bank_apps_action)
        val bankAppsReset = composeRule.activity.getString(R.string.bank_apps_reset)
        val back = composeRule.activity.getString(R.string.settings_back)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText(setupShortcut).performClick()
        composeRule.onNodeWithText(setupTitle).assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(chooseBanksAction))
        composeRule.onNodeWithText(chooseBanksAction).performClick()
        composeRule.onNodeWithText(bankAppsReset).assertIsDisplayed()

        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(setupTitle).assertIsDisplayed()

        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()

        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
    }

    @Test
    fun staysOnSetupWizardAfterActivityRecreation() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val setupShortcut = composeRule.activity.getString(R.string.settings_setup_title)
        val setupTitle = composeRule.activity.getString(R.string.setup_title)
        val setupIntro = composeRule.activity.getString(R.string.setup_intro)
        val back = composeRule.activity.getString(R.string.settings_back)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(setupShortcut).performClick()
        composeRule.onNodeWithText(setupTitle).assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()

        composeRule.onNodeWithText(setupTitle).assertIsDisplayed()
        composeRule.onNodeWithText(setupIntro).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
    }

    @Test
    fun opensCategoriesFromSettingsAndComesBack() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val categoriesShortcut = composeRule.activity.getString(R.string.settings_categories_title)
        val categoriesSubtitle = composeRule.activity.getString(R.string.categories_settings_subtitle)
        val back = composeRule.activity.getString(R.string.settings_back)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(categoriesShortcut).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(categoriesSubtitle).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Mercado/comida").assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
    }

    @Test
    fun opensCapturesFromSettingsAndComesBack() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val capturesTitle = composeRule.activity.getString(R.string.settings_captures_title)
        val emptyCaptures = composeRule.activity.getString(R.string.captures_empty_title)
        val back = composeRule.activity.getString(R.string.settings_back)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText(capturesTitle).performScrollTo().performClick()
        composeRule.onNodeWithText(capturesTitle).assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText(emptyCaptures).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(emptyCaptures).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
    }

    @Test
    fun opensExportFromSettingsAndComesBack() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val exportTitle = composeRule.activity.getString(R.string.settings_export_title)
        val warning = composeRule.activity.getString(R.string.export_privacy_warning_title)
        val back = composeRule.activity.getString(R.string.settings_back)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(exportTitle).performScrollTo().performClick()
        composeRule.onNodeWithText(warning).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
    }

    @Test
    fun opensAdvancedDiagnosticsFromSettingsAndComesBack() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val open = composeRule.activity.getString(R.string.settings_diagnostics_title)
        val title = composeRule.activity.getString(R.string.diagnostics_title)
        val back = composeRule.activity.getString(R.string.diagnostics_back)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(open).performScrollTo().performClick()
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(open).performScrollTo().assertIsDisplayed()
    }

    /**
     * Only verifies navigation (without touching toggles or Reset) so the process-wide DataStore
     * singleton is not mutated in Robolectric; persistence is tested in isolation in
     * `BankAppsRepositoryTest` and `BankAppsViewModelTest`.
     */
    @Test
    fun opensSettingsAndBankAppsAndComesBack() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val bankAppsTitle = composeRule.activity.getString(R.string.settings_bank_apps_title)
        val bankAppsReset = composeRule.activity.getString(R.string.bank_apps_reset)
        val back = composeRule.activity.getString(R.string.settings_back)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText(bankAppsTitle).performClick()
        composeRule.onNodeWithText(bankAppsReset).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(homeTitle).assertIsDisplayed()
    }

    @Test
    fun opensArtificialIntelligenceFromSettingsAndComesBack() {
        completeCategoriesOnboarding()

        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val aiShortcut = composeRule.activity.getString(R.string.settings_ai_title)
        val keyTitle = composeRule.activity.getString(R.string.ai_settings_key_title)
        val back = composeRule.activity.getString(R.string.settings_back)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(aiShortcut).performScrollTo().performClick()
        composeRule.onNodeWithText(keyTitle).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
    }

    companion object {
        private val EXPECTED_D12_CATEGORY_NAMES =
            listOf(
                "Mercado/comida",
                "Casa",
                "Transporte",
                "Salud",
                "Servicios (luz, agua, internet)",
                "Ropa",
                "Otros"
            )
    }
}
