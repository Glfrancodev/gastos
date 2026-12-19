package io.github.glfrancodev.gastos.settings

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SetupPreferencesStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultsToFalseAndPersistsUpdates() = runTest {
        val file = File(tempFolder.root, "setup_prefs.preferences_pb")
        val store = SetupPreferencesStore(createSettingsDataStore(backgroundScope) { file })

        assertThat(store.microphonePermissionRequested.first()).isFalse()

        store.setMicrophonePermissionRequested(true)
        assertThat(store.microphonePermissionRequested.first()).isTrue()

        store.setMicrophonePermissionRequested(false)
        assertThat(store.microphonePermissionRequested.first()).isFalse()
    }

    @Test
    fun recoversFromCorruptFileByResettingToFalse() = runTest {
        val file = File(tempFolder.root, "corrupt_setup.preferences_pb")
        file.writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x7f, 0x55))

        val store = SetupPreferencesStore(createSettingsDataStore(backgroundScope) { file })

        assertThat(store.microphonePermissionRequested.first()).isFalse()
    }
}
