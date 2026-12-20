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
class CategoriesSettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun togglesNonFixedCategoriesProtectsOtherWithSemanticsAndNavigatesBack() {
        val toggled = mutableListOf<Pair<String, Boolean>>()
        var backClicked = false
        val categories =
            DefaultCategories.ALL.map { category ->
                if (category.id == "ropa") category.copy(enabled = false) else category
            }

        composeRule.setContent {
            GastosTheme {
                CategoriesSettingsScreen(
                    state =
                        CategoriesSettingsUiState(
                            categories = categories,
                            enabledCount = categories.count { it.enabled },
                            isLoading = false
                        ),
                    onToggleCategory = { id, enabled -> toggled.add(id to enabled) },
                    onBack = { backClicked = true }
                )
            }
        }

        composeRule.onNodeWithText("Categorías").assertIsDisplayed()
        composeRule.onNodeWithText("6 categorías activas").assertIsDisplayed()

        composeRule.onNodeWithText("Casa").performClick()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Ropa"))
        composeRule.onNodeWithText("Ropa").performClick()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Otros"))
        composeRule
            .onNodeWithText("Otros")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Siempre activa"))
        composeRule.onNodeWithText("✓ Siempre activa").assertIsDisplayed()
        composeRule
            .onNodeWithText("Se usa cuando un gasto no encaja en las demás.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Otros").performClick()

        composeRule
            .onNodeWithText("Volver")
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertThat(toggled).containsExactly("casa" to false, "ropa" to true)
        assertThat(backClicked).isTrue()
    }
}
