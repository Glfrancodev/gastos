package io.github.glfrancodev.gastos.recording

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * Avisa cuando otra app toma el audio (por ejemplo, una llamada entrante). Es de mejor esfuerzo:
 * si no se consigue el foco, no pasa nada; `onStop` de la Activity cubre el resto de los casos.
 */
class AudioFocusMonitor(context: Context, private val onLost: () -> Unit) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null

    fun start() {
        if (request != null) return
        val newRequest =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS ||
                        change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    ) {
                        onLost()
                    }
                }
                .build()
        request = newRequest
        audioManager?.requestAudioFocus(newRequest)
    }

    fun stop() {
        request?.let { audioManager?.abandonAudioFocusRequest(it) }
        request = null
    }
}
