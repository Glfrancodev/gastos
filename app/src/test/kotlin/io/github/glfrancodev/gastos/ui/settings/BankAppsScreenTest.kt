package io.github.glfrancodev.gastos.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.settings.BankApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BankAppsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadingState_showsLoadingMessage() {
        composeRule.setContent {
            BankAppsScreen(
                state = BankAppsUiState(isLoading = true),
                onQueryChange = {},
                onToggleBankApp = { _, _ -> },
                onResetToDefaults = {},
                onBack = {}
            )
        }
        composeRule.onNodeWithText("Cargando apps instaladas…").assertIsDisplayed()
    }

    @Test
    fun emptyAndNoMatchesStates_showAppropriateMessage() {
        composeRule.setContent {
            BankAppsScreen(
                state = BankAppsUiState(apps = emptyList(), query = "", enabledCount = 0, isLoading = false),
                onQueryChange = {},
                onToggleBankApp = { _, _ -> },
                onResetToDefaults = {},
                onBack = {}
            )
        }
        composeRule.onNodeWithText("0 bancas marcadas").assertIsDisplayed()
        composeRule.onNodeWithText("No se encontraron apps instaladas.").assertIsDisplayed()
    }

    @Test
    fun noSearchMatches_showsSearchEmptyMessage() {
        composeRule.setContent {
            BankAppsScreen(
                state = BankAppsUiState(apps = emptyList(), query = "xyz", enabledCount = 1, isLoading = false),
                onQueryChange = {},
                onToggleBankApp = { _, _ -> },
                onResetToDefaults = {},
                onBack = {}
            )
        }
        composeRule.onNodeWithText("1 banca marcada").assertIsDisplayed()
        composeRule.onNodeWithText("Ninguna app coincide con la búsqueda.").assertIsDisplayed()
    }

    @Test
    fun displaysAppsAndForwardsToggleSearchResetBack() {
        var toggled: Pair<String, Boolean>? = null
        var lastQuery = ""
        var resetCalled = false
        var backCalled = false

        composeRule.setContent {
            BankAppsScreen(
                state =
                    BankAppsUiState(
                        apps =
                            listOf(
                                BankApp("com.bancosol.altoke", "Altoke", enabled = true),
                                BankApp("com.whatsapp", "WhatsApp", enabled = false)
                            ),
                        query = "",
                        enabledCount = 1,
                        isLoading = false
                    ),
                onQueryChange = { lastQuery = it },
                onToggleBankApp = { pkg, enabled -> toggled = pkg to enabled },
                onResetToDefaults = { resetCalled = true },
                onBack = { backCalled = true }
            )
        }

        composeRule.onNodeWithText("Altoke").assertIsDisplayed().assertIsOn()
        composeRule.onNodeWithText("com.bancosol.altoke").assertIsDisplayed()
        composeRule.onNodeWithText("WhatsApp").assertIsDisplayed().assertIsOff()

        composeRule.onNodeWithText("WhatsApp").performClick()
        assertThat(toggled).isEqualTo("com.whatsapp" to true)

        composeRule.onNodeWithText("Buscar app o paquete").performTextInput("yape")
        assertThat(lastQuery).isEqualTo("yape")

        composeRule.onNodeWithText("Restablecer").performClick()
        assertThat(resetCalled).isTrue()

        composeRule.onNodeWithText("Volver").performClick()
        assertThat(backCalled).isTrue()
    }
}
