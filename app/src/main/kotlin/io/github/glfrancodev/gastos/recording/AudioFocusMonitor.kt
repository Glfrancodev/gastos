package io.github.glfrancodev.gastos.recording

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Avisa (en el hilo principal) cuando otra app toma el audio, por ejemplo una llamada entrante. Es de
 * mejor esfuerzo: si no se consigue el foco no pasa nada; `onStop` de la Activity cubre el resto.
 *
 * Se pide el foco como lo hace un asistente de voz (`GAIN_TRANSIENT_EXCLUSIVE`, `USAGE_ASSISTANT`,
 * `CONTENT_TYPE_SPEECH`): mientras la usuaria dicta, el sistema silencia lo demás y no se cuelan
 * sonidos en el audio, y cualquier app que reclame el foco (llamada, otro asistente) nos lo quita y
 * nos avisa.
 */
class AudioFocusMonitor(context: Context, private val onLost: () -> Unit) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var request: AudioFocusRequest? = null

    fun start() {
        if (request != null) return
        val newRequest =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener({ change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS ||
                        change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    ) {
                        onLost()
                    }
                }, handler)
                .build()
        request = newRequest
        audioManager?.requestAudioFocus(newRequest)
    }

    fun stop() {
        val current = request
        request = null
        if (current != null) audioManager?.abandonAudioFocusRequest(current)
    }
}
