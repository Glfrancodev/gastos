package io.github.glfrancodev.gastos.ui.expenses

import android.graphics.Bitmap
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.data.PaymentMethod
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExpensesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleItem(
        id: String = "e1",
        screenshotFile: String? = "c1.png",
        hasAudio: Boolean = true,
        transcriptText: String? = "Compré pan y leche en la tienda"
    ) = ExpenseItemUi(
        id = id,
        captureId = "c1",
        amountCents = 2_550L,
        formattedAmount = "Bs 25,50",
        categoryId = "mercado_comida",
        categoryName = "Mercado/comida",
        payee = "Tienda Central",
        formattedDate = "19/12/2026",
        description = "Pan y leche",
        paymentMethod = PaymentMethod.QR,
        editedByUser = true,
        screenshotFile = screenshotFile,
        hasAudio = hasAudio,
        audioDurationSeconds = 5,
        isPlayingAudio = false,
        transcriptText = transcriptText
    )

    @Test
    fun emptyStateShowsHelpfulMessage() {
        composeRule.setContent {
            ExpensesScreen(
                state = ExpensesUiState(items = emptyList(), isLoading = false),
                onTogglePlayAudio = {},
                onDismissPlaybackError = {},
                onStartEdit = {},
                onAmountChange = {},
                onCategorySelect = {},
                onPayeeChange = {},
                onDateChange = {},
                onCalendarDateSelect = {},
                onDescriptionChange = {},
                onSaveEdit = {},
                onCancelEdit = {},
                onDeleteExpense = {},
                onBack = {}
            )
        }
        composeRule.onNodeWithText("Todavía no hay gastos.").assertIsDisplayed()
    }

    @Test
    fun displaysExpenseCardAndOpensCaptureTranscriptAudioAndDeleteConfirmation() {
        var playedId: String? = null
        var editedId: String? = null
        var deletedId: String? = null
        val fakeBitmap = Bitmap.createBitmap(24, 32, Bitmap.Config.ARGB_8888)

        composeRule.setContent {
            ExpensesScreen(
                state = ExpensesUiState(items = listOf(sampleItem()), isLoading = false),
                onTogglePlayAudio = { playedId = it },
                onDismissPlaybackError = {},
                onStartEdit = { editedId = it },
                onAmountChange = {},
                onCategorySelect = {},
                onPayeeChange = {},
                onDateChange = {},
                onCalendarDateSelect = {},
                onDescriptionChange = {},
                onSaveEdit = {},
                onCancelEdit = {},
                onDeleteExpense = { deletedId = it },
                onBack = {},
                loadReceiptImage = { fakeBitmap }
            )
        }

        composeRule.onNodeWithText("Bs 25,50").assertIsDisplayed()
        composeRule.onNodeWithText("Mercado/comida").assertIsDisplayed()
        composeRule.onNodeWithText("Corregido").assertIsDisplayed()
        composeRule.onNodeWithText("Tienda Central").assertIsDisplayed()
        composeRule.onNodeWithText("Pan y leche").assertIsDisplayed()

        // Ver captura
        composeRule.onNodeWithText("Ver captura").performClick()
        composeRule.onNodeWithText("Captura del comprobante").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Imagen del comprobante").assertIsDisplayed()
        composeRule.onNodeWithText("Cerrar").performClick()

        // Qué entendió la IA
        composeRule.onNodeWithText("Qué entendió la IA").performClick()
        composeRule.onNodeWithText("Compré pan y leche en la tienda").assertIsDisplayed()
        composeRule.onNodeWithText("Cerrar").performClick()

        // Escuchar audio
        composeRule.onNodeWithText("Escuchar · 5 s").performClick()
        assertThat(playedId).isEqualTo("e1")

        // Editar
        composeRule.onNodeWithText("Editar").performClick()
        assertThat(editedId).isEqualTo("e1")

        // Borrar con confirmación
        composeRule.onNodeWithText("Borrar").performClick()
        composeRule.onNodeWithText("¿Borrar este gasto?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()
        assertThat(deletedId).isNull()

        composeRule.onNodeWithText("Borrar").performClick()
        composeRule.onAllNodesWithText("Borrar")[1].performClick()
        assertThat(deletedId).isEqualTo("e1")
    }

    @Test
    fun editorShowsFieldsValidationErrorsAndLargeSaveButton() {
        var saveClicked = false
        var cancelClicked = false
        var selectedCategory: String? = null

        composeRule.setContent {
            ExpensesScreen(
                state =
                    ExpensesUiState(
                        items = listOf(sampleItem()),
                        isLoading = false,
                        editor =
                            ExpenseEditorState(
                                expenseId = "e1",
                                originalOccurredAtMs = 1_797_700_000_000L,
                                amountInput = "0",
                                selectedCategoryId = "ropa",
                                originalCategoryName = "Ropa",
                                isOriginalCategoryDisabled = true,
                                selectableCategories = DefaultCategories.ALL.filter { it.id != "ropa" },
                                payeeInput = "Tienda",
                                dateInput = "31/02/2026",
                                descriptionInput = "Compra",
                                amountError = true,
                                dateError = true
                            )
                    ),
                onTogglePlayAudio = {},
                onDismissPlaybackError = {},
                onStartEdit = {},
                onAmountChange = {},
                onCategorySelect = { selectedCategory = it },
                onPayeeChange = {},
                onDateChange = {},
                onCalendarDateSelect = {},
                onDescriptionChange = {},
                onSaveEdit = { saveClicked = true },
                onCancelEdit = { cancelClicked = true },
                onDeleteExpense = {},
                onBack = {}
            )
        }

        composeRule.onNodeWithText("Editar gasto").assertIsDisplayed()
        composeRule.onNodeWithText("Escribí un monto válido", substring = true).performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithText("Categoría actual: Ropa (desactivada)", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Escribí una fecha válida", substring = true).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Casa").performScrollTo().performClick()
        assertThat(selectedCategory).isEqualTo("casa")

        composeRule.onNodeWithText("Guardar cambios")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(64.dp)
            .performClick()
        assertThat(saveClicked).isTrue()

        composeRule.onNodeWithText("Cancelar").performClick()
        assertThat(cancelClicked).isTrue()
    }
}
