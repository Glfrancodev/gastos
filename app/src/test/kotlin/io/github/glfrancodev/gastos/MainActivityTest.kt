package io.github.glfrancodev.gastos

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
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke test: launches Home with live status and exercises navigation to all Settings shortcuts
 * (Asistente de instalación, Bancas, Capturas, Diagnóstico avanzado), including Activity
 * recreation while on the Setup Wizard.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsHomeScreenWithLiveStatus() {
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
    fun opensSetupWizardFromSettingsThenBankAppsAndReturnsStepByStep() {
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
    fun opensCapturesFromSettingsAndComesBack() {
        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val capturesTitle = composeRule.activity.getString(R.string.settings_captures_title)
        val emptyCaptures = composeRule.activity.getString(R.string.captures_empty_title)
        val back = composeRule.activity.getString(R.string.settings_back)
        val homeTitle = composeRule.activity.getString(R.string.home_title)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
        composeRule.onNodeWithText(capturesTitle).performClick()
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
        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val settingsTitle = composeRule.activity.getString(R.string.settings_title)
        val exportTitle = composeRule.activity.getString(R.string.settings_export_title)
        val warning = composeRule.activity.getString(R.string.export_privacy_warning_title)
        val back = composeRule.activity.getString(R.string.settings_back)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(exportTitle).performClick()
        composeRule.onNodeWithText(warning).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(settingsTitle).assertIsDisplayed()
    }

    @Test
    fun opensAdvancedDiagnosticsFromSettingsAndComesBack() {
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
}
