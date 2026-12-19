package io.github.glfrancodev.gastos.recording

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.io.IOException

/** El grabador no pudo arrancar. */
class RecorderStartException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Grabador de audio detrás de una interfaz para poder probar la lógica sin `MediaRecorder`.
 * `RecordingController` llama a todos estos métodos desde un único hilo de IO (nunca el principal).
 */
interface AudioRecorder {
    /**
     * Empieza a grabar en [output]. [onError] se llama si el grabador falla después de arrancar.
     * @throws RecorderStartException si no pudo arrancar; el grabador queda liberado.
     */
    fun start(output: File, onError: () -> Unit)

    /** Corta la grabación y libera el grabador. @return `true` si el archivo quedó válido. */
    fun stop(): Boolean

    /** Corta y libera el grabador sin importar el resultado (para descartar). */
    fun cancel()
}

/** [AudioRecorder] sobre `MediaRecorder`: AAC en `.m4a`, 44,1 kHz, 64 kbps, mono. */
class MediaRecorderAudioRecorder(private val context: Context) : AudioRecorder {
    private var recorder: MediaRecorder? = null
    private var output: File? = null

    override fun start(output: File, onError: () -> Unit) {
        release() // por si quedó uno anterior
        val mediaRecorder = createMediaRecorder()
        recorder = mediaRecorder
        this.output = output
        try {
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setAudioSamplingRate(SAMPLE_RATE_HZ)
            mediaRecorder.setAudioEncodingBitRate(BIT_RATE_BPS)
            mediaRecorder.setAudioChannels(CHANNELS)
            mediaRecorder.setOutputFile(output.absolutePath)
            mediaRecorder.setOnErrorListener { _, _, _ -> onError() }
            mediaRecorder.prepare()
            mediaRecorder.start()
        } catch (
            // MediaRecorder lanza IllegalStateException o RuntimeException (micrófono ocupado, etc.).
            @Suppress("TooGenericExceptionCaught") e: RuntimeException
        ) {
            release()
            throw RecorderStartException("Cannot start recording", e)
        } catch (e: IOException) {
            release()
            throw RecorderStartException("Cannot start recording", e)
        }
    }

    override fun stop(): Boolean {
        val mediaRecorder = recorder ?: return false
        val file = output
        val stopped = try {
            mediaRecorder.stop()
            true
        } catch (
            // stop() lanza RuntimeException si no llegó a grabar datos válidos.
            @Suppress("TooGenericExceptionCaught", "SwallowedException") e: RuntimeException
        ) {
            false
        } finally {
            release()
        }
        return stopped && file != null && file.length() > 0L
    }

    override fun cancel() {
        stop()
    }

    private fun release() {
        val current = recorder
        recorder = null
        current?.release()
    }

    @Suppress("DEPRECATION") // El constructor sin Context es la única opción en Android 11 (minSdk 30).
    private fun createMediaRecorder(): MediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
    } else {
        MediaRecorder()
    }

    private companion object {
        const val SAMPLE_RATE_HZ = 44_100
        const val BIT_RATE_BPS = 64_000
        const val CHANNELS = 1
    }
}
