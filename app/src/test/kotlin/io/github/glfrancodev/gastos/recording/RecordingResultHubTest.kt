package io.github.glfrancodev.gastos.recording

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import org.junit.Test

class RecordingResultHubTest {
    private val first = RecordingOutcome.Cancelled("a")
    private val second = RecordingOutcome.Failed("b", FailureReason.MIC_PERMISSION_DENIED)

    @Test
    fun deliversToTheListenerRightAway() {
        val hub = RecordingResultHub()
        val received = mutableListOf<RecordingOutcome>()
        hub.setListener { received += it }

        hub.publish(first)

        assertThat(received).containsExactly(first)
    }

    @Test
    fun keepsOutcomesUntilAListenerRegistersAndDeliversThemOnce() {
        val hub = RecordingResultHub()
        hub.publish(first)
        hub.publish(second)

        val received = mutableListOf<RecordingOutcome>()
        hub.setListener { received += it }
        assertThat(received).containsExactly(first, second)

        val another = mutableListOf<RecordingOutcome>()
        hub.setListener { another += it }
        assertThat(another).isEmpty()
    }

    @Test
    fun removedListenerGetsNothingAndOutcomesWait() {
        val hub = RecordingResultHub()
        val received = mutableListOf<RecordingOutcome>()
        hub.setListener { received += it }
        hub.setListener(null)

        hub.publish(first)
        assertThat(received).isEmpty()

        hub.setListener { received += it }
        assertThat(received).containsExactly(first)
    }

    @Test
    fun clearListenerOnlyRemovesTheExpectedOne() {
        val hub = RecordingResultHub()
        val old: (RecordingOutcome) -> Unit = { }
        val received = mutableListOf<RecordingOutcome>()
        val current: (RecordingOutcome) -> Unit = { received += it }
        hub.setListener(old)
        hub.setListener(current)

        hub.clearListener(old)
        hub.publish(first)
        assertThat(received).containsExactly(first)

        hub.clearListener(current)
        hub.publish(second)
        assertThat(received).containsExactly(first)
    }

    @Test
    fun clearPendingDropsWaitingOutcomes() {
        val hub = RecordingResultHub()
        hub.publish(first)
        hub.clearPending()

        val received = mutableListOf<RecordingOutcome>()
        hub.setListener { received += it }
        assertThat(received).isEmpty()
    }
}
