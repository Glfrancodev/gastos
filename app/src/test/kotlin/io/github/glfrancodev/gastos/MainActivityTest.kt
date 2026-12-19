package io.github.glfrancodev.gastos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Prueba de humo: la app arranca en Inicio y navega a Ajustes → Bancas / Capturas / Diagnóstico. */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun showsHomeScreenWithLiveStatus() {
        val title = composeRule.activity.getString(R.string.home_title)
        val missingTitle = composeRule.activity.getString(R.string.home_needs_setup_title_accessibility)
        val primaryAction = composeRule.activity.getString(R.string.home_action_open_accessibility)

        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(missingTitle).assertIsDisplayed()
        composeRule.onNodeWithText(primaryAction).assertIsDisplayed()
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
    fun opensAdvancedDiagnosticsFromSettingsAndComesBack() {
        val openSettings = composeRule.activity.getString(R.string.home_open_settings)
        val open = composeRule.activity.getString(R.string.settings_diagnostics_title)
        val title = composeRule.activity.getString(R.string.diagnostics_title)
        val back = composeRule.activity.getString(R.string.diagnostics_back)

        composeRule.onNodeWithContentDescription(openSettings).performClick()
        composeRule.onNodeWithText(open).performClick()
        composeRule.onNodeWithText(title).assertIsDisplayed()
        composeRule.onNodeWithText(back).performClick()
        composeRule.onNodeWithText(open).assertIsDisplayed()
    }

    /**
     * Solo verifica la navegación (sin tocar toggles ni "Restablecer") para no mutar el DataStore
     * singleton del proceso en Robolectric; la persistencia se prueba aislada en
     * `BankAppsRepositoryTest` y `BankAppsViewModelTest`.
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
}
