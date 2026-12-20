package io.github.glfrancodev.gastos.processing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThanOrEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isLessThan
import assertk.assertions.isNotEqualTo
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProcessingSchedulerTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var scheduler: ProcessingScheduler

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder().setExecutor(SynchronousExecutor()).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)
        scheduler = ProcessingScheduler(context, dispatcher = Dispatchers.Unconfined)
    }

    private fun unfinished(): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork(ProcessingScheduler.WORK_NAME).get().filter { !it.state.isFinished }

    @Test
    fun requestsGoToTheSingleQueueWithNetworkRequired() {
        scheduler.requestProcessing()

        val work = unfinished().single()
        assertThat(work.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(work.state).isEqualTo(WorkInfo.State.ENQUEUED)
    }

    @Test
    fun repeatedRequestsDoNotStackRuns() {
        scheduler.requestProcessing()
        scheduler.requestProcessing()
        scheduler.requestProcessingAfter(Duration.ofMinutes(2))

        assertThat(unfinished().size).isEqualTo(1)
    }

    @Test
    fun anImmediateRequestReplacesARunThatWouldWaitLonger() {
        scheduler.requestProcessingAfter(Duration.ofHours(1))
        val delayed = unfinished().single()

        scheduler.requestProcessing()

        val now = unfinished().single()
        assertThat(now.id).isNotEqualTo(delayed.id)
        assertThat(now.nextScheduleTimeMillis).isLessThan(System.currentTimeMillis() + Duration.ofMinutes(1).toMillis())
    }

    @Test
    fun aDelayedRequestKeepsARunThatIsAlreadyDue() {
        scheduler.requestProcessing()
        val due = unfinished().single()

        scheduler.requestProcessingAfter(Duration.ofMinutes(2))

        assertThat(unfinished().single().id).isEqualTo(due.id)
    }

    @Test
    fun theDailyBackupIsScheduledOnceStartingTomorrow() {
        scheduler.ensureDailyBackup()
        scheduler.ensureDailyBackup()

        val daily = workManager.getWorkInfosForUniqueWork(ProcessingScheduler.DAILY_WORK_NAME).get()
        assertThat(daily.size).isEqualTo(1)
        assertThat(daily.single().periodicityInfo!!.repeatIntervalMillis)
            .isGreaterThanOrEqualTo(Duration.ofDays(1).toMillis())
        assertThat(daily.single().initialDelayMillis).isEqualTo(Duration.ofDays(1).toMillis())
        assertThat(daily.single().constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
    }

    @Test
    fun theDailyBackupOnlyRefillsTheSingleQueue() = runBlocking<Unit> {
        val result = TestListenableWorkerBuilder<ProcessingKickWorker>(context).build().doWork()

        assertThat(result).isInstanceOf(ListenableWorker.Result.Success::class)
        // El programador de la app decide en su propio hilo: se espera a que encole.
        withTimeout(5_000) { while (unfinished().isEmpty()) delay(10) }
        assertThat(unfinished().size).isEqualTo(1)
    }

    @Test
    fun withoutApiKeyTheWorkerEndsWithoutRetrying() = runBlocking<Unit> {
        val result = TestListenableWorkerBuilder<ProcessingWorker>(context).build().doWork()

        assertThat(result).isInstanceOf(ListenableWorker.Result.Success::class)
    }
}
