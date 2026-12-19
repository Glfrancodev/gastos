package io.github.glfrancodev.gastos.recording

import java.io.File

/** [AudioRecorder] de mentira: registra las llamadas y permite simular fallos. */
class FakeAudioRecorder : AudioRecorder {
    var failOnStart = false
    var stopResult = true
    var startedOutput: File? = null
    var stopCalls = 0
    var cancelCalls = 0
    private var errorCallback: (() -> Unit)? = null

    override fun start(output: File, onError: () -> Unit) {
        if (failOnStart) throw RecorderStartException("fake failure")
        startedOutput = output
        errorCallback = onError
    }

    override fun stop(): Boolean {
        stopCalls++
        return stopResult
    }

    override fun cancel() {
        cancelCalls++
    }

    /** Simula un error asíncrono del grabador mientras graba. */
    fun emitError() {
        errorCallback?.invoke()
    }
}
