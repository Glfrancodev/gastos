package io.github.glfrancodev.gastos.recording

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class RecordingPolicyTest {
    @Test
    fun onlyCancelDiscards() {
        RecordingEvent.entries.filter { it != RecordingEvent.CANCEL }.forEach {
            assertThat(RecordingPolicy.reasonFor(it) != null).isEqualTo(true)
        }
        assertThat(RecordingPolicy.reasonFor(RecordingEvent.CANCEL)).isNull()
    }

    @Test
    fun mapsEachEventToItsReason() {
        assertThat(RecordingPolicy.reasonFor(RecordingEvent.DONE)).isEqualTo(EndReason.DONE)
        assertThat(RecordingPolicy.reasonFor(RecordingEvent.BACK)).isEqualTo(EndReason.BACK)
        assertThat(RecordingPolicy.reasonFor(RecordingEvent.LEFT_SCREEN)).isEqualTo(EndReason.LEFT_SCREEN)
        assertThat(RecordingPolicy.reasonFor(RecordingEvent.AUDIO_FOCUS_LOST)).isEqualTo(EndReason.AUDIO_FOCUS_LOST)
        assertThat(RecordingPolicy.reasonFor(RecordingEvent.TIME_LIMIT)).isEqualTo(EndReason.TIME_LIMIT)
        assertThat(RecordingPolicy.reasonFor(RecordingEvent.RECORDER_ERROR)).isEqualTo(EndReason.RECORDER_ERROR)
    }

    @Test
    fun audioFileNameUsesM4aExtension() {
        assertThat(RecordingFiles.audioFileName("abc")).isEqualTo("abc.m4a")
    }
}
