package io.github.glfrancodev.gastos.settings

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ButtonPositionStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val file get() = File(tempFolder.root, "settings.preferences_pb")

    @Test
    fun hasNoPositionUntilTheButtonIsMoved() = runTest {
        val store = ButtonPositionStore(createSettingsDataStore(backgroundScope) { file })

        assertThat(store.load()).isNull()
    }

    @Test
    fun remembersTheLastPosition() = runTest {
        val store = ButtonPositionStore(createSettingsDataStore(backgroundScope) { file })

        store.save(ButtonPosition(x = 10, y = 400))
        store.save(ButtonPosition(x = 980, y = 720))

        assertThat(store.load()).isEqualTo(ButtonPosition(x = 980, y = 720))
    }
}
