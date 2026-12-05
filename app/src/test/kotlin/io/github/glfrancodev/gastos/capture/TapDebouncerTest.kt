package io.github.glfrancodev.gastos.capture

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class TapDebouncerTest {
    private var now = 10_000L
    private val debouncer = TapDebouncer(clock = { now })

    @Test
    fun firstTapIsAccepted() {
        assertThat(debouncer.tryAccept()).isTrue()
    }

    @Test
    fun tapWithinIntervalIsRejected() {
        debouncer.tryAccept()
        now += TapDebouncer.DEFAULT_MIN_INTERVAL_MS - 1
        assertThat(debouncer.tryAccept()).isFalse()
    }

    @Test
    fun tapAfterIntervalIsAccepted() {
        debouncer.tryAccept()
        now += TapDebouncer.DEFAULT_MIN_INTERVAL_MS
        assertThat(debouncer.tryAccept()).isTrue()
    }

    @Test
    fun rejectedTapsDoNotExtendTheWait() {
        debouncer.tryAccept()
        now += 600
        assertThat(debouncer.tryAccept()).isFalse()
        now += 400
        assertThat(debouncer.tryAccept()).isTrue()
    }
}
