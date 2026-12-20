package io.github.glfrancodev.gastos.ui.export

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import io.github.glfrancodev.gastos.R
import io.github.glfrancodev.gastos.ui.theme.GastosTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int, vararg args: Any): String =
        ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)

    private fun show(state: ExportUiState, onExport: () -> Unit = {}, onBack: () -> Unit = {}) {
        composeRule.setContent { GastosTheme { ExportScreen(state = state, onExport = onExport, onBack = onBack) } }
    }

    @Test
    fun showsCountWarningAndAnEnabledBigButton() {
        var clicks = 0
        show(ExportUiState(captureCount = 3), onExport = { clicks += 1 })

        composeRule.onNodeWithText(text(R.string.export_count, 3)).assertExists()
        composeRule.onNodeWithText(text(R.string.export_privacy_warning_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.export_privacy_warning)).assertExists()
        composeRule.onNodeWithText(text(R.string.export_action)).assertIsEnabled().assertHeightIsAtLeast(48.dp)
            .performClick()
        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun whileLoadingTheCountShowsLoadingAndTheButtonIsDisabled() {
        show(ExportUiState(captureCount = null))

        composeRule.onNodeWithText(text(R.string.export_loading)).assertExists()
        composeRule.onNodeWithText(text(R.string.export_action)).assertIsNotEnabled()
    }

    @Test
    fun backButtonCallsOnBackAndIsAtLeast48dp() {
        var backs = 0
        show(ExportUiState(captureCount = 1), onBack = { backs += 1 })

        composeRule.onNodeWithText(text(R.string.settings_back)).assertHeightIsAtLeast(48.dp).performClick()
        assertThat(backs).isEqualTo(1)
    }

    @Test
    fun readyToShareAndSharingDisableTheButton() {
        show(ExportUiState(captureCount = 3, phase = ExportPhase.Sharing(java.io.File("x.zip"))))

        composeRule.onNodeWithText(text(R.string.export_action)).assertIsNotEnabled()
    }

    @Test
    fun emptyListDisablesTheButton() {
        show(ExportUiState(captureCount = 0))

        composeRule.onNodeWithText(text(R.string.export_empty)).assertExists()
        composeRule.onNodeWithText(text(R.string.export_action)).assertIsNotEnabled()
    }

    @Test
    fun exportingShowsProgressAndDisablesTheButton() {
        show(ExportUiState(captureCount = 3, phase = ExportPhase.Exporting()))

        composeRule.onNodeWithText(text(R.string.export_in_progress)).assertIsNotEnabled()
    }

    @Test
    fun exportingWithOcrShowsReceiptProgressAndDisablesTheButton() {
        show(ExportUiState(captureCount = 80, phase = ExportPhase.Exporting(ocrCurrent = 3, ocrTotal = 80)))

        composeRule.onNodeWithText(text(R.string.export_ocr_progress, 3, 80)).assertIsNotEnabled()
    }

    @Test
    fun failureAndOmittedFilesShowTheirMessages() {
        show(ExportUiState(captureCount = 3, phase = ExportPhase.Failed, omittedFiles = 2))

        composeRule.onNodeWithText(text(R.string.export_error)).assertExists()
        composeRule.onNodeWithText(
            ApplicationProvider.getApplicationContext<android.content.Context>()
                .resources.getQuantityString(R.plurals.export_omitted, 2, 2)
        ).assertExists()
        composeRule.onNodeWithText(text(R.string.export_action)).assertIsEnabled()
    }
}
