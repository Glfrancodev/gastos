package io.github.glfrancodev.gastos.ui.categories

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.ui.theme.GastosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryOnboardingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysDefaultCategoriesTogglesNonFixedKeepsOtherFixedWithSemanticsAndLargeDoneButton() {
        val toggled = mutableListOf<Pair<String, Boolean>>()
        var confirmed = false

        composeRule.setContent {
            GastosTheme {
                CategoryOnboardingScreen(
                    state =
                        CategoryOnboardingUiState(
                            categories = DefaultCategories.ALL,
                            isLoading = false
                        ),
                    onToggleCategory = { id, enabled -> toggled.add(id to enabled) },
                    onConfirm = { confirmed = true }
                )
            }
        }

        composeRule.onNodeWithText("Elegí tus categorías").assertIsDisplayed()
        composeRule.onNodeWithText("Mercado/comida").assertHeightIsAtLeast(64.dp).performClick()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Otros"))
        composeRule
            .onNodeWithText("Otros")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Siempre activa"))
        composeRule.onNodeWithText("✓ Siempre activa").assertIsDisplayed()
        composeRule.onNodeWithText("Para gastos que no encajen en las demás").assertIsDisplayed()
        composeRule.onNodeWithText("Otros").performClick()

        composeRule
            .onNodeWithText("Listo")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(64.dp)
            .performClick()

        assertThat(toggled).containsExactly("mercado_comida" to false)
        assertThat(confirmed).isTrue()
    }

    @Test
    fun disablesConfirmWhileLoadingAndShowsSaveError() {
        composeRule.setContent {
            GastosTheme {
                CategoryOnboardingScreen(
                    state =
                        CategoryOnboardingUiState(
                            categories = emptyList(),
                            isLoading = true,
                            saveError = true
                        ),
                    onToggleCategory = { _, _ -> },
                    onConfirm = {}
                )
            }
        }

        composeRule.onNodeWithText("Cargando categorías…").assertIsDisplayed()
        composeRule.onNodeWithText("No se pudieron guardar tus categorías. Probá de nuevo.").assertIsDisplayed()
        composeRule.onNodeWithText("Listo").assertIsNotEnabled()
    }
}
