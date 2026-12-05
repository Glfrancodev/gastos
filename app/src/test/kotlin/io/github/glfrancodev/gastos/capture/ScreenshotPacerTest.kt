package io.github.glfrancodev.gastos.capture

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class ScreenshotPacerTest {
    private var now = 50_000L
    private val pacer = ScreenshotPacer(clock = { now }, minIntervalMs = 1_000)

    @Test
    fun firstCaptureOnlyWaitsTheMinimumDelay() {
        assertThat(pacer.delayBeforeNext(minDelayMs = 150)).isEqualTo(150)
    }

    @Test
    fun captureSoonAfterThePreviousWaitsTheRestOfTheInterval() {
        pacer.markRequested()
        now += 700
        assertThat(pacer.delayBeforeNext(minDelayMs = 150)).isEqualTo(300)
    }

    @Test
    fun captureLongAfterThePreviousOnlyWaitsTheMinimumDelay() {
        pacer.markRequested()
        now += 5_000
        assertThat(pacer.delayBeforeNext(minDelayMs = 150)).isEqualTo(150)
    }
}
