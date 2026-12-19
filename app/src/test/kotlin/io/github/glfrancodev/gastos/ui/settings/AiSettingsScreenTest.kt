package io.github.glfrancodev.gastos.ui.settings

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import io.github.glfrancodev.gastos.settings.ApiKeyStatus
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiSettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(
        state: AiSettingsUiState,
        onSaveKey: (String) -> Unit = {},
        onDeleteKey: () -> Unit = {},
        onTest: () -> Unit = {}
    ) {
        composeRule.setContent {
            AiSettingsScreen(
                state = state,
                onSaveKey = onSaveKey,
                onDeleteKey = onDeleteKey,
                onSaveModels = { _, _ -> },
                onSelectEffort = {},
                onTestConnection = onTest,
                onBack = {}
            )
        }
    }

    private fun button(label: String) = composeRule.onNode(hasText(label).and(hasClickAction()))

    private fun scrollTo(text: String) {
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        ).performScrollToNode(hasText(text))
    }

    @Test
    fun `key field is a password and the typed key is cleared after saving`() {
        val saved = mutableListOf<String>()
        show(AiSettingsUiState(), onSaveKey = { saved += it })

        val field = composeRule.onNode(hasText("Pegá la API key"))
        field.assertIsDisplayed()
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)).assertIsDisplayed()

        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
            .performTextInput("sk-test-1234")
        button("Guardar key").performClick()

        assertThat(saved).containsExactly("sk-test-1234")
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)).assertIsDisplayed()
        button("Guardar key").assertIsNotEnabled()
    }

    @Test
    fun `loaded key shows only the last four characters and can be deleted`() {
        var deleted = false
        show(AiSettingsUiState(apiKey = ApiKeyStatus(true, "abcd")), onDeleteKey = { deleted = true })

        composeRule.onNodeWithText("Key cargada: …abcd").assertIsDisplayed()
        button("Borrar key").performClick()

        assertThat(deleted).isEqualTo(true)
    }

    @Test
    fun `main buttons are at least 48dp tall`() {
        show(AiSettingsUiState(apiKey = ApiKeyStatus(true, "abcd")))

        listOf("Borrar key", "Guardar key", "Guardar modelos", "Probar conexión").forEach { label ->
            scrollTo(label)
            button(label).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun `test connection needs a key and shows the failure text`() {
        var tested = false
        show(
            AiSettingsUiState(
                apiKey = ApiKeyStatus(true, "abcd"),
                connection = ConnectionState.Failure(ConnectionFailure.QUOTA_EXCEEDED)
            ),
            onTest = { tested = true }
        )

        scrollTo("Se acabó el crédito o el tope de gasto de la cuenta de OpenAI.")
        composeRule.onNodeWithText("Se acabó el crédito o el tope de gasto de la cuenta de OpenAI.").assertIsDisplayed()
        scrollTo("Probar conexión")
        button("Probar conexión").assertIsEnabled().performClick()
        assertThat(tested).isEqualTo(true)
    }

    @Test
    fun `test connection is disabled without a key`() {
        show(AiSettingsUiState())

        scrollTo("Probar conexión")
        button("Probar conexión").assertIsNotEnabled()
    }

    @Test
    fun `typed key does not survive state restoration`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            AiSettingsScreen(
                state = AiSettingsUiState(isLoaded = true),
                onSaveKey = {},
                onDeleteKey = {},
                onSaveModels = { _, _ -> },
                onSelectEffort = {},
                onTestConnection = {},
                onBack = {}
            )
        }
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
            .performTextInput("sk-test-1234")
        button("Guardar key").assertIsEnabled()

        restoration.emulateSavedInstanceStateRestore()

        button("Guardar key").assertIsNotEnabled()
    }

    @Test
    fun `missing key text waits until the state is loaded`() {
        show(AiSettingsUiState(isLoaded = false))
        composeRule.onNodeWithText("Todavía no hay una key cargada.").assertDoesNotExist()
    }

    @Test
    fun `missing key text shows once loaded`() {
        show(AiSettingsUiState(isLoaded = true))
        composeRule.onNodeWithText("Todavía no hay una key cargada.").assertIsDisplayed()
    }

    @Test
    fun `emptying a model and saving restores its default in the field`() {
        val saved = mutableListOf<Pair<String, String>>()
        composeRule.setContent {
            AiSettingsScreen(
                state = AiSettingsUiState(isLoaded = true),
                onSaveKey = {},
                onDeleteKey = {},
                onSaveModels = { e, t -> saved += e to t },
                onSelectEffort = {},
                onTestConnection = {},
                onBack = {}
            )
        }
        scrollTo("Guardar modelos")
        composeRule.onNode(hasText("Modelo de extracción").and(hasSetTextAction())).performTextClearance()
        button("Guardar modelos").performClick()

        assertThat(saved).containsExactly("gpt-6-luna" to "gpt-transcribe")
        composeRule.onNode(hasText("gpt-6-luna").and(hasSetTextAction())).assertExists()
    }
}
