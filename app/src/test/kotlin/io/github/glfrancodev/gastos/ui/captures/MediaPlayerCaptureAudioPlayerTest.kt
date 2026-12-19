package io.github.glfrancodev.gastos.ui.captures

import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaPlayerCaptureAudioPlayerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun missingFileInvokesOnErrorAndReturnsFalse() {
        val player = MediaPlayerCaptureAudioPlayer()
        var errorCalled = false

        val started =
            player.play(
                file = File(tempFolder.root, "missing.m4a"),
                onCompletion = {},
                onError = { errorCalled = true }
            )

        assertThat(started).isFalse()
        assertThat(errorCalled).isTrue()
        // Calling stop repeatedly when idle is a safe no-op.
        player.stop()
        player.stop()
    }
}
