package io.github.glfrancodev.gastos.settings

import assertk.assertThat
import assertk.assertions.isEqualTo
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiSettingsStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `defaults are the documented ones`() = runTest {
        val store =
            AiSettingsStore(createSettingsDataStore(backgroundScope) { File(tempFolder.root, "a.preferences_pb") })

        assertThat(store.settings.first()).isEqualTo(AiSettings("gpt-6-luna", "gpt-transcribe", "low"))
    }

    @Test
    fun `saves models and effort and blank values go back to the defaults`() = runTest {
        val store =
            AiSettingsStore(createSettingsDataStore(backgroundScope) { File(tempFolder.root, "b.preferences_pb") })

        store.setModels(" gpt-5-mini ", "gpt-4o-mini-transcribe")
        store.setReasoningEffort("medium")
        assertThat(store.settings.first()).isEqualTo(AiSettings("gpt-5-mini", "gpt-4o-mini-transcribe", "medium"))

        store.setModels("", "  ")
        store.setReasoningEffort("")
        assertThat(store.settings.first()).isEqualTo(AiSettings())
    }
}
