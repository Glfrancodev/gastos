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
    fun displaysAllSixStepsOnSamsungInOrderAndDispatchesEachAction() {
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
                                    enabledBankAppsCount = 0,
                                    deviceManufacturer = "samsung"
                                )
                        ),
                    onStepAction = { triggered.add(it) },
                    onBack = {}
                )
            }
        }

        // Step 1: Accessibility comes before Restricted Settings.
        composeRule.onNodeWithText("1. Accesibilidad").assertIsDisplayed()
        composeRule.onNodeWithText("Abrir Accesibilidad").performClick()

        // Step 2: Restricted settings (instruction without ✓/✗).
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("2. Configuración restringida"))
        composeRule.onNodeWithText("Si Android avisa que la configuración está restringida", substring = true)
            .assertIsDisplayed()
        scrollToAndClick("Abrir info de la app")

        // Step 3: Microphone runtime permission request mentioning "Mientras la app está en uso".
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("3. Micrófono"))
        composeRule.onNodeWithText("Mientras la app está en uso", substring = true).assertIsDisplayed()
        scrollToAndClick("Permitir micrófono")

        // Step 4: Unused app restrictions naming both Android 11-12 and Android 13+ settings.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("4. Revocación automática de permisos"))
        composeRule.onNodeWithText("Quitar permisos y liberar espacio", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Pausar la actividad de la app si no se usa", substring = true)
            .assertIsDisplayed()
        scrollToAndClick("Abrir ajustes de permisos")

        // Step 5: Bank apps with 0 count summary.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Ninguna banca marcada todavía."))
        composeRule.onNodeWithText("Ninguna banca marcada todavía.").assertIsDisplayed()
        scrollToAndClick("Elegir bancas")

        // Step 6: Samsung battery tips with One UI 5+ path and renamed button.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("6. Batería en Samsung"))
        composeRule.onNodeWithText("Batería y cuidado del dispositivo", substring = true).assertIsDisplayed()
        scrollToAndClick("Abrir optimización de batería")

        assertThat(triggered)
            .containsExactly(
                SetupStepAction.OpenAccessibilitySettings,
                SetupStepAction.OpenAppDetails,
                SetupStepAction.RequestMicrophonePermission,
                SetupStepAction.OpenUnusedAppRestrictions,
                SetupStepAction.OpenBankApps,
                SetupStepAction.OpenBatterySettings
            )
    }

    @Test
    fun showsHiosStepsOnTecnoHidesSamsungAndShowsNotAvailableAutoRevokeAsDoneWithoutButton() {
        val clickedActions = mutableListOf<SetupStepAction>()
        composeRule.setContent {
            GastosTheme {
                SetupWizardScreen(
                    state =
                        SetupWizardUiState(
                            steps =
                                buildSetupSteps(
                                    accessibilityEnabled = true,
                                    microphoneState = MicrophonePermissionState.PERMANENTLY_DENIED,
                                    unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.NOT_AVAILABLE,
                                    enabledBankAppsCount = 2,
                                    deviceManufacturer = "TECNO"
                                )
                        ),
                    onStepAction = { clickedActions.add(it) },
                    onBack = {}
                )
            }
        }

        // Restricted settings shows the skipped note when accessibility is already active.
        composeRule.onNodeWithText("podés saltear este paso", substring = true).assertIsDisplayed()

        // Permanently denied microphone prompts App Settings with unified wording.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Abrir ajustes de la app"))
        composeRule.onNodeWithText("Mientras la app está en uso", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Abrir ajustes de la app").performClick()

        // FEATURE_NOT_AVAILABLE is shown as Done (✓) with no action button.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("4. Revocación automática de permisos"))
        composeRule.onNodeWithText("Este celular no quita permisos por falta de uso.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Abrir ajustes de permisos").assertCountEquals(0)

        // Bank summary displays plural count, and Samsung battery step is omitted.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("2 bancas marcadas"))
        composeRule.onNodeWithText("2 bancas marcadas").assertIsDisplayed()
        composeRule.onAllNodesWithText("Batería en Samsung", substring = true).assertCountEquals(0)

        // HiOS / XOS steps (6..9) appear in order with Spanish copy and safe battery intent.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("6. Ahorro de energía (Tecno / HiOS)"))
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Power Saving Management For Apps", substring = true))
        composeRule.onNodeWithText("Power Saving Management For Apps", substring = true).assertIsDisplayed()
        scrollToAndClick("Abrir optimización de batería")

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("7. Inicio automático en Phone Master"))
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Auto-start management", substring = true))
        composeRule.onNodeWithText("Auto-start management", substring = true).assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("8. Bloquear Gastos en Recientes"))
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("candado", substring = true))
        composeRule.onNodeWithText("candado", substring = true).assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("9. Power Marathon y ajustes avanzados"))
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Screen off push block", substring = true))
        composeRule.onNodeWithText("Screen off push block", substring = true).assertIsDisplayed()

        assertThat(clickedActions)
            .containsExactly(
                SetupStepAction.OpenAppDetails,
                SetupStepAction.OpenBatterySettings
            )
    }

    @Test
    fun hidesVendorSpecificStepsOnOtherManufacturers() {
        composeRule.setContent {
            GastosTheme {
                SetupWizardScreen(
                    state =
                        SetupWizardUiState(
                            steps =
                                buildSetupSteps(
                                    accessibilityEnabled = true,
                                    microphoneState = MicrophonePermissionState.GRANTED,
                                    unusedAppRestrictionsStatus = UnusedAppRestrictionsStatus.EXEMPT,
                                    enabledBankAppsCount = 1,
                                    deviceManufacturer = "Google"
                                )
                        ),
                    onStepAction = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("5. Bancas"))
        composeRule.onAllNodesWithText("Batería en Samsung", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Ahorro de energía (Tecno / HiOS)", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Phone Master", substring = true).assertCountEquals(0)
    }

    @Test
    fun settingsScreenExposesAllShortcuts() {
        val opened = mutableListOf<String>()
        composeRule.setContent {
            GastosTheme {
                SettingsScreen(
                    onOpenSetupWizard = { opened.add("setup") },
                    onOpenBankApps = { opened.add("banks") },
                    onOpenCategories = { opened.add("categories") },
                    onOpenCaptures = { opened.add("captures") },
                    onOpenAiSettings = { opened.add("ai") },
                    onOpenExport = { opened.add("export") },
                    onOpenDiagnostics = { opened.add("diagnostics") },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Asistente de instalación").performClick()
        composeRule.onNodeWithText("Bancas").performClick()
        composeRule.onNodeWithText("Categorías").performClick()
        scrollToAndClick("Capturas")
        scrollToAndClick("Inteligencia artificial")
        scrollToAndClick("Exportar capturas")
        scrollToAndClick("Diagnóstico avanzado")

        assertThat(opened).containsExactly("setup", "banks", "categories", "captures", "ai", "export", "diagnostics")
    }

    private fun scrollToAndClick(label: String) {
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(label))
        composeRule.onNodeWithText(label).performClick()
    }
}
