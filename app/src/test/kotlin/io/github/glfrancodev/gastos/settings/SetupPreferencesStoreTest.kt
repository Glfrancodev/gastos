package io.github.glfrancodev.gastos.settings

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SetupPreferencesStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultsToFalseAndPersistsUpdates() = runTest {
        val file = File(tempFolder.root, "setup_prefs.preferences_pb")
        val store = SetupPreferencesStore(createSettingsDataStore(backgroundScope) { file })

        assertThat(store.microphoneDenied.first()).isFalse()
        assertThat(store.accessibilityWasEverEnabled.first()).isFalse()

        store.setMicrophoneDenied(true)
        assertThat(store.microphoneDenied.first()).isTrue()

        store.setMicrophoneDenied(false)
        assertThat(store.microphoneDenied.first()).isFalse()

        store.markAccessibilityEnabled()
        assertThat(store.accessibilityWasEverEnabled.first()).isTrue()

        // Idempotente en llamadas repetidas.
        store.markAccessibilityEnabled()
        assertThat(store.accessibilityWasEverEnabled.first()).isTrue()
    }

    @Test
    fun accessibilityMarkerPersistsAcrossStoreReopenAndResetsWhenFileIsCleared() = runTest {
        val file = File(tempFolder.root, "accessibility_marker.preferences_pb")

        val firstScope = CoroutineScope(backgroundScope.coroutineContext + Job())
        val firstStore = SetupPreferencesStore(createSettingsDataStore(firstScope) { file })
        firstStore.markAccessibilityEnabled()
        assertThat(firstStore.accessibilityWasEverEnabled.first()).isTrue()
        firstScope.cancel()
        advanceUntilIdle()

        // Reabrir el mismo archivo simula un reinicio de proceso: la marca sigue presente.
        val secondScope = CoroutineScope(backgroundScope.coroutineContext + Job())
        val secondStore = SetupPreferencesStore(createSettingsDataStore(secondScope) { file })
        assertThat(secondStore.accessibilityWasEverEnabled.first()).isTrue()
        secondScope.cancel()
        advanceUntilIdle()

        // Borrar el archivo simula borrar datos o reinstalar: vuelve a false.
        assertThat(file.delete()).isTrue()
        val freshStore = SetupPreferencesStore(createSettingsDataStore(backgroundScope) { file })
        assertThat(freshStore.accessibilityWasEverEnabled.first()).isFalse()
    }

    @Test
    fun recoversFromCorruptFileByResettingToFalse() = runTest {
        val file = File(tempFolder.root, "corrupt_setup.preferences_pb")
        file.writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x7f, 0x55))

        val store = SetupPreferencesStore(createSettingsDataStore(backgroundScope) { file })

        assertThat(store.microphoneDenied.first()).isFalse()
        assertThat(store.accessibilityWasEverEnabled.first()).isFalse()
    }
}
