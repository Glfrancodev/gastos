package io.github.glfrancodev.gastos.ui.captures

import android.media.MediaPlayer
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

@RunWith(AndroidJUnit4::class)
class MediaPlayerCaptureAudioPlayerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val createdShadows = mutableListOf<ShadowMediaPlayer>()

    @Before
    fun setUp() {
        createdShadows.clear()
        ShadowMediaPlayer.setCreateListener { _, shadow -> createdShadows += shadow }
    }

    @After
    fun tearDown() {
        ShadowMediaPlayer.setCreateListener(null)
    }

    private fun createAudioFile(name: String, preparationDelayMs: Int = 50): File {
        val file = File(tempFolder.root, name).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(file.absolutePath),
            ShadowMediaPlayer.MediaInfo(5_000, preparationDelayMs)
        )
        return file
    }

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
        player.stop()
        player.stop()
    }

    @Test
    fun prepareAsyncStartsPlaybackAndCompletionReleasesPlayer() {
        val file = createAudioFile("a1.m4a", preparationDelayMs = 50)
        val player = MediaPlayerCaptureAudioPlayer()
        var completed = false
        var errored = false

        assertThat(player.play(file, onCompletion = { completed = true }, onError = { errored = true })).isTrue()
        assertThat(createdShadows).hasSize(1)
        val shadow = createdShadows[0]
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.PREPARING)

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.STARTED)

        shadow.invokeCompletionListener()
        assertThat(completed).isTrue()
        assertThat(errored).isFalse()
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.END)
    }

    @Test
    fun errorCallbackReleasesPlayerAndNotifiesCaller() {
        val file = createAudioFile("a2.m4a", preparationDelayMs = 50)
        val player = MediaPlayerCaptureAudioPlayer()
        var completed = false
        var errored = false

        assertThat(player.play(file, onCompletion = { completed = true }, onError = { errored = true })).isTrue()
        val shadow = createdShadows[0]
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.STARTED)

        shadow.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertThat(errored).isTrue()
        assertThat(completed).isFalse()
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.END)
    }

    @Test
    fun switchingAudioReleasesPreviousAndDiscardsStaleCallbacks() {
        val file1 = createAudioFile("first.m4a", preparationDelayMs = 50)
        val file2 = createAudioFile("second.m4a", preparationDelayMs = 50)
        val player = MediaPlayerCaptureAudioPlayer()
        var firstCompleted = false
        var firstErrored = false
        var secondCompleted = false

        assertThat(
            player.play(file1, onCompletion = { firstCompleted = true }, onError = { firstErrored = true })
        ).isTrue()
        val firstShadow = createdShadows[0]
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertThat(firstShadow.state).isEqualTo(ShadowMediaPlayer.State.STARTED)

        assertThat(player.play(file2, onCompletion = { secondCompleted = true }, onError = {})).isTrue()
        assertThat(createdShadows).hasSize(2)
        val secondShadow = createdShadows[1]
        assertThat(firstShadow.state).isEqualTo(ShadowMediaPlayer.State.END)

        // Firing stale callbacks on the first player must not notify caller or affect the second player.
        firstShadow.invokeCompletionListener()
        firstShadow.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertThat(firstCompleted).isFalse()
        assertThat(firstErrored).isFalse()

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        assertThat(secondShadow.state).isEqualTo(ShadowMediaPlayer.State.STARTED)

        secondShadow.invokeCompletionListener()
        assertThat(secondCompleted).isTrue()
        assertThat(secondShadow.state).isEqualTo(ShadowMediaPlayer.State.END)
    }

    @Test
    fun stopDuringPrepareAsyncPreventsPlaybackFromStarting() {
        val file = createAudioFile("pending.m4a", preparationDelayMs = 200)
        val player = MediaPlayerCaptureAudioPlayer()
        var completed = false
        var errored = false

        assertThat(player.play(file, onCompletion = { completed = true }, onError = { errored = true })).isTrue()
        val shadow = createdShadows[0]
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.PREPARING)

        player.stop()
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.END)

        // Advancing past the original preparation delay must not start or fire callbacks.
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertThat(shadow.state).isEqualTo(ShadowMediaPlayer.State.END)
        assertThat(completed).isFalse()
        assertThat(errored).isFalse()
    }
}
