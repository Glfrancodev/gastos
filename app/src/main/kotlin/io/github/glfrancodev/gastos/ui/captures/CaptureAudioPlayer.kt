package io.github.glfrancodev.gastos.ui.captures

import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File
import java.io.IOException

/**
 * Simple single-track audio player for saved captures. Only one audio plays at a time.
 */
interface CaptureAudioPlayer {
    /**
     * Stops any previous playback and starts playing [file].
     *
     * @return `true` if playback preparation started; `false` if it failed immediately (in which
     *   case [onError] is not guaranteed to have been invoked twice; callers should treat `false` as
     *   immediate failure).
     */
    fun play(file: File, onCompletion: () -> Unit, onError: () -> Unit): Boolean

    /** Stops and releases any active player. Safe to call repeatedly. */
    fun stop()
}

/**
 * [CaptureAudioPlayer] backed by Android's [MediaPlayer]. Releases the underlying player whenever
 * playback finishes, errors, switches to another file, or [stop] is called.
 */
class MediaPlayerCaptureAudioPlayer : CaptureAudioPlayer {
    private var currentPlayer: MediaPlayer? = null

    override fun play(file: File, onCompletion: () -> Unit, onError: () -> Unit): Boolean {
        stop()
        if (!file.isFile) {
            onError()
            return false
        }
        val mediaPlayer = createConfiguredPlayer(onCompletion, onError)
        return try {
            currentPlayer = mediaPlayer
            mediaPlayer.setDataSource(file.absolutePath)
            mediaPlayer.prepareAsync()
            true
        } catch (_: IOException) {
            failStart(mediaPlayer, onError)
        } catch (_: IllegalStateException) {
            failStart(mediaPlayer, onError)
        } catch (_: SecurityException) {
            failStart(mediaPlayer, onError)
        } catch (_: IllegalArgumentException) {
            failStart(mediaPlayer, onError)
        }
    }

    private fun createConfiguredPlayer(onCompletion: () -> Unit, onError: () -> Unit): MediaPlayer =
        MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            setOnPreparedListener { prepared ->
                if (currentPlayer === prepared) {
                    try {
                        prepared.start()
                    } catch (_: IllegalStateException) {
                        failStart(prepared, onError)
                    }
                } else {
                    releaseSafely(prepared)
                }
            }
            setOnCompletionListener { completed ->
                if (currentPlayer === completed) {
                    currentPlayer = null
                    releaseSafely(completed)
                    onCompletion()
                } else {
                    releaseSafely(completed)
                }
            }
            setOnErrorListener { failed, _, _ ->
                if (currentPlayer === failed) {
                    failStart(failed, onError)
                } else {
                    releaseSafely(failed)
                }
                true
            }
        }

    override fun stop() {
        val player = currentPlayer ?: return
        currentPlayer = null
        releaseSafely(player)
    }

    private fun failStart(mediaPlayer: MediaPlayer, onError: () -> Unit): Boolean {
        if (currentPlayer === mediaPlayer) {
            currentPlayer = null
        }
        releaseSafely(mediaPlayer)
        onError()
        return false
    }

    private fun releaseSafely(mediaPlayer: MediaPlayer) {
        mediaPlayer.setOnPreparedListener(null)
        mediaPlayer.setOnCompletionListener(null)
        mediaPlayer.setOnErrorListener(null)
        try {
            if (mediaPlayer.isPlaying) {
                mediaPlayer.stop()
            }
        } catch (_: IllegalStateException) {
            // Player was not started or already stopped.
        }
        try {
            mediaPlayer.release()
        } catch (_: IllegalStateException) {
            // Player was already released.
        }
    }
}
