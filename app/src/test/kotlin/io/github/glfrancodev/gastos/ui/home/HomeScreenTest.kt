package io.github.glfrancodev.gastos.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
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
                onPrimaryAction = {},
                onOpenSettings = { settingsOpened = true }
            )
        }

        composeRule.onNodeWithText("Todo listo ✓").assertIsDisplayed()
        composeRule.onNodeWithText("El botón está activo", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Ajustes").performClick()
        assertThat(settingsOpened).isTrue()
    }

    @Test
    fun missingBothShowsSimpleMessagesAndAccessibilityPrimaryAction() {
        var clickedAction: HomePrimaryAction? = null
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
                                    ),
                                primaryAction = HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS
                            )
                    ),
                onPrimaryAction = { clickedAction = it },
                onOpenSettings = {}
            )
        }

        composeRule.onNodeWithText("El botón todavía no está listo").assertIsDisplayed()
        composeRule.onNodeWithText("Activá Gastos en Accesibilidad", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Permití el micrófono", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Activar botón").performClick()
        assertThat(clickedAction).isEqualTo(HomePrimaryAction.OPEN_ACCESSIBILITY_SETTINGS)
    }

    @Test
    fun missingOnlyMicrophoneShowsMicrophonePrimaryAction() {
        var clickedAction: HomePrimaryAction? = null
        composeRule.setContent {
            HomeScreen(
                state =
                    HomeUiState(
                        readiness =
                            HomeReadiness.NeedsAttention(
                                missing = listOf(MissingRequirement.MICROPHONE_PERMISSION),
                                primaryAction = HomePrimaryAction.OPEN_APP_SETTINGS
                            )
                    ),
                onPrimaryAction = { clickedAction = it },
                onOpenSettings = {}
            )
        }

        composeRule.onNodeWithText("El botón todavía no está listo").assertIsDisplayed()
        composeRule.onNodeWithText("Permití el micrófono", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Permitir micrófono").performClick()
        assertThat(clickedAction).isEqualTo(HomePrimaryAction.OPEN_APP_SETTINGS)
    }
}
