package io.github.glfrancodev.gastos.data

import assertk.assertThat
import assertk.assertions.containsOnly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class CaptureStatusTest {
    private val pending = Capture(id = "c1", createdAt = 1_000)

    @Test
    fun validTransitionsAreExactlyTheOnesOfThePlan() {
        assertThat(CaptureStatus.PENDING.allowedNext).containsOnly(CaptureStatus.PROCESSING)
        assertThat(CaptureStatus.PROCESSING.allowedNext)
            .containsOnly(CaptureStatus.DONE, CaptureStatus.FAILED, CaptureStatus.PENDING)
        assertThat(CaptureStatus.DONE.allowedNext).containsOnly(CaptureStatus.PENDING)
        assertThat(CaptureStatus.FAILED.allowedNext).containsOnly(CaptureStatus.PENDING)
    }

    @Test
    fun cannotStayInTheSameState() {
        CaptureStatus.entries.forEach { assertThat(it.canMoveTo(it)).isFalse() }
    }

    @Test
    fun canMoveToMatchesAllowedNext() {
        assertThat(CaptureStatus.PENDING.canMoveTo(CaptureStatus.PROCESSING)).isTrue()
        assertThat(CaptureStatus.PENDING.canMoveTo(CaptureStatus.DONE)).isFalse()
    }

    @Test
    fun startProcessingCountsAnAttemptAndStampsTheStart() {
        val processing = pending.startProcessing(nowMs = 5_000)
        assertThat(processing.status).isEqualTo(CaptureStatus.PROCESSING)
        assertThat(processing.attempts).isEqualTo(1)
        assertThat(processing.processingStartedAt).isEqualTo(5_000L)
    }

    @Test
    fun completeClearsErrorAndStart() {
        val done = pending.startProcessing(1).fail("E1").requeue().startProcessing(2).complete()
        assertThat(done.status).isEqualTo(CaptureStatus.DONE)
        assertThat(done.lastError).isNull()
        assertThat(done.processingStartedAt).isNull()
        // El reproceso manual pone los intentos en cero: este es el primero de la nueva ronda.
        assertThat(done.attempts).isEqualTo(1)
    }

    @Test
    fun failKeepsTheErrorCode() {
        val failed = pending.startProcessing(1).fail("HTTP_429")
        assertThat(failed.status).isEqualTo(CaptureStatus.FAILED)
        assertThat(failed.lastError).isEqualTo("HTTP_429")
        assertThat(failed.processingStartedAt).isNull()
    }

    @Test
    fun releaseToPendingKeepsAttempts() {
        val back = pending.startProcessing(1).releaseToPending()
        assertThat(back.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(back.attempts).isEqualTo(1)
        assertThat(back.processingStartedAt).isNull()
    }

    @Test
    fun releaseToPendingStoresErrorCodeOnlyIfGiven() {
        val processing = pending.startProcessing(1)
        assertThat(processing.releaseToPending("HTTP_429").lastError).isEqualTo("HTTP_429")
        assertThat(processing.releaseToPending().lastError).isNull()
    }

    @Test
    fun requeueWorksFromDoneAndFailedButNotProcessing() {
        val done = pending.startProcessing(1).complete()
        val failed = pending.startProcessing(1).fail("E")
        assertThat(done.requeue().status).isEqualTo(CaptureStatus.PENDING)
        assertThat(failed.requeue().status).isEqualTo(CaptureStatus.PENDING)
        assertThrows(InvalidCaptureTransitionException::class.java) { pending.startProcessing(1).requeue() }
    }

    @Test
    fun invalidTransitionsThrow() {
        val processing = pending.startProcessing(1)
        val done = processing.complete()
        listOf<() -> Capture>(
            { pending.complete() },
            { pending.fail("E") },
            { pending.requeue() },
            { processing.startProcessing(2) },
            { done.startProcessing(2) },
            { done.complete() },
            { done.fail("E") },
            { processing.fail("E").startProcessing(2) }
        ).forEach { action ->
            val error = assertThrows(InvalidCaptureTransitionException::class.java) { action() }
            assertThat(error).isInstanceOf(IllegalStateException::class)
        }
    }

    @Test
    fun createdAtIsShownInLaPaz() {
        // 2026-12-19T03:00:00Z son las 23:00 del día anterior en La Paz (UTC-4).
        val capture = pending.copy(createdAt = 1_797_649_200_000)
        assertThat(capture.createdAtLocal.toLocalDate().toString()).isEqualTo("2026-12-18")
        assertThat(capture.createdAtLocal.hour).isEqualTo(23)
    }
}
