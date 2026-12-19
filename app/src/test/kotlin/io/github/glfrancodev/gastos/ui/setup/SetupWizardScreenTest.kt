package io.github.glfrancodev.gastos.ui.setup

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import io.github.glfrancodev.gastos.ui.settings.SettingsScreen
import io.github.glfrancodev.gastos.ui.theme.GastosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupWizardScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysAllSixStepsAndDispatchesEachAction() {
        val triggered = mutableListOf<SetupStepAction>()
        composeRule.setContent {
            GastosTheme {
                SetupWizardScreen(
                    state =
                        SetupWizardUiState(
                            steps =
                                buildSetupSteps(
                                    accessibilityEnabled = false,
                                    microphoneState = MicrophonePermissionState.CAN_REQUEST,
                                    unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.RESTRICTED,
                                    enabledBankAppsCount = 0
                                )
                        ),
                    onStepAction = { triggered.add(it) },
                    onBack = {}
                )
            }
        }

        // Step 1: Restricted settings (no ✓/✗).
        composeRule.onNodeWithText("1. Configuración restringida").assertIsDisplayed()
        composeRule.onNodeWithText("Abrir info de la app").performClick()

        // Step 2: Accessibility.
        scrollToAndClick("Abrir Accesibilidad")

        // Step 3: Microphone runtime permission request.
        scrollToAndClick("Permitir micrófono")

        // Step 4: Unused app restrictions.
        scrollToAndClick("Abrir ajustes de permisos")

        // Step 5: Bank apps with 0 count summary.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Ninguna banca marcada todavía."))
        composeRule.onNodeWithText("Ninguna banca marcada todavía.").assertIsDisplayed()
        scrollToAndClick("Elegir bancas")

        // Step 6: Samsung battery tips.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("6. Batería en Samsung"))
        composeRule.onNodeWithText("Apps que nunca se suspenden", substring = true).assertIsDisplayed()
        scrollToAndClick("Abrir ajustes de batería")

        assertThat(triggered)
            .containsExactly(
                SetupStepAction.OpenAppDetails,
                SetupStepAction.OpenAccessibilitySettings,
                SetupStepAction.RequestMicrophonePermission,
                SetupStepAction.OpenUnusedAppRestrictions,
                SetupStepAction.OpenBankApps,
                SetupStepAction.OpenBatterySettings
            )
    }

    @Test
    fun showsPermanentlyDeniedMicrophoneAndUnavailableAutoRevokeWithoutBadge() {
        var clickedAction: SetupStepAction? = null
        composeRule.setContent {
            GastosTheme {
                SetupWizardScreen(
                    state =
                        SetupWizardUiState(
                            steps =
                                buildSetupSteps(
                                    accessibilityEnabled = true,
                                    microphoneState = MicrophonePermissionState.PERMANENTLY_DENIED,
                                    unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.UNAVAILABLE,
                                    enabledBankAppsCount = 2
                                )
                        ),
                    onStepAction = { clickedAction = it },
                    onBack = {}
                )
            }
        }

        // Restricted settings shows the skipped note when accessibility is already active.
        composeRule.onNodeWithText("podés saltear este paso", substring = true).assertIsDisplayed()

        // Permanently denied microphone prompts App Settings.
        scrollToAndClick("Abrir ajustes de la app")
        assertThat(clickedAction).isEqualTo(SetupStepAction.OpenAppDetails)

        // Unavailable auto-revoke shows manual instruction instead of a ✓/✗ badge.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("4. Revocación automática de permisos"))
        composeRule.onNodeWithText("No se pudo consultar automáticamente", substring = true).assertIsDisplayed()
        // Only microphone is Pending; restricted settings, unavailable auto-revoke and Samsung are Instruction.
        composeRule.onAllNodesWithText("Falta ✗").assertCountEquals(1)

        // Bank summary displays plural count.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("2 bancas marcadas"))
        composeRule.onNodeWithText("2 bancas marcadas").assertIsDisplayed()
    }

    @Test
    fun settingsScreenExposesAllFourShortcuts() {
        val opened = mutableListOf<String>()
        composeRule.setContent {
            GastosTheme {
                SettingsScreen(
                    onOpenSetupWizard = { opened.add("setup") },
                    onOpenBankApps = { opened.add("banks") },
                    onOpenCaptures = { opened.add("captures") },
                    onOpenDiagnostics = { opened.add("diagnostics") },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Asistente de instalación").performClick()
        composeRule.onNodeWithText("Bancas").performClick()
        composeRule.onNodeWithText("Capturas").performClick()
        composeRule.onNodeWithText("Diagnóstico avanzado").performClick()

        assertThat(opened).containsExactly("setup", "banks", "captures", "diagnostics")
    }

    private fun scrollToAndClick(label: String) {
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        composeRule.onNodeWithText(label).performClick()
    }
}
