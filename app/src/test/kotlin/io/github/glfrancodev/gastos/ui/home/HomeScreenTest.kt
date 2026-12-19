package io.github.glfrancodev.gastos.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun readyStateShowsTodoListoAndSettingsGear() {
        var settingsOpened = false
        composeRule.setContent {
            HomeScreen(
                state = HomeUiState(readiness = HomeReadiness.Ready),
                onOpenSetupWizard = {},
                onOpenSettings = { settingsOpened = true }
            )
        }

        composeRule.onNodeWithText("Todo listo ✓").assertIsDisplayed()
        composeRule.onNodeWithText("El botón está activo", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        assertThat(settingsOpened).isTrue()
    }

    @Test
    fun missingBothShowsSimpleMessagesAndOpensSetupWizard() {
        var wizardOpened = false
        composeRule.setContent {
            HomeScreen(
                state =
                    HomeUiState(
                        readiness =
                            HomeReadiness.NeedsAttention(
                                missing =
                                    listOf(
                                        MissingRequirement.ACCESSIBILITY_SERVICE,
                                        MissingRequirement.MICROPHONE_PERMISSION
                                    )
                            )
                    ),
                onOpenSetupWizard = { wizardOpened = true },
                onOpenSettings = {}
            )
        }

        composeRule.onNodeWithText("El botón todavía no está listo").assertIsDisplayed()
        composeRule.onNodeWithText("Activá Gastos en Accesibilidad", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Permití el micrófono", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Configurar Gastos").performClick()
        assertThat(wizardOpened).isTrue()
    }

    @Test
    fun missingOnlyMicrophoneShowsMicrophoneMessageAndOpensSetupWizard() {
        var wizardOpened = false
        composeRule.setContent {
            HomeScreen(
                state =
                    HomeUiState(
                        readiness =
                            HomeReadiness.NeedsAttention(
                                missing = listOf(MissingRequirement.MICROPHONE_PERMISSION)
                            )
                    ),
                onOpenSetupWizard = { wizardOpened = true },
                onOpenSettings = {}
            )
        }

        composeRule.onNodeWithText("El botón todavía no está listo").assertIsDisplayed()
        composeRule.onNodeWithText("Permití el micrófono", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Configurar Gastos").performClick()
        assertThat(wizardOpened).isTrue()
    }
}
