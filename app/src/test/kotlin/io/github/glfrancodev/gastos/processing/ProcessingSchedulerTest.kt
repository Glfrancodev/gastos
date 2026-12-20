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
import java.time.Duration
import kotlinx.coroutines.runBlocking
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
        scheduler = ProcessingScheduler(context)
    }

    private fun queue(): List<WorkInfo> = workManager.getWorkInfosForUniqueWork(ProcessingScheduler.WORK_NAME).get()

    @Test
    fun requestsGoToTheSingleQueueWithNetworkRequired() {
        scheduler.requestProcessing()

        val work = queue().single()
        assertThat(work.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(work.state).isEqualTo(WorkInfo.State.ENQUEUED)
    }

    @Test
    fun aRequestDuringARunIsChainedAndNotDropped() {
        scheduler.requestProcessing()
        scheduler.requestProcessingAfter(Duration.ofMinutes(2))

        val works = queue()
        assertThat(works.size).isEqualTo(2)
        assertThat(works.count { it.state == WorkInfo.State.BLOCKED }).isEqualTo(1)
    }

    @Test
    fun theDailyBackupIsScheduledOnce() {
        scheduler.ensureDailyBackup()
        scheduler.ensureDailyBackup()

        val daily = workManager.getWorkInfosForUniqueWork(ProcessingScheduler.DAILY_WORK_NAME).get()
        assertThat(daily.size).isEqualTo(1)
        assertThat(
            daily.single().periodicityInfo!!.repeatIntervalMillis
        ).isGreaterThanOrEqualTo(Duration.ofDays(1).toMillis())
        assertThat(daily.single().constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
    }

    @Test
    fun theDailyBackupOnlyRefillsTheSingleQueue() = runBlocking<Unit> {
        val result = TestListenableWorkerBuilder<ProcessingKickWorker>(context).build().doWork()

        assertThat(result).isInstanceOf(ListenableWorker.Result.Success::class)
        assertThat(queue().size).isEqualTo(1)
    }

    @Test
    fun withoutApiKeyTheWorkerEndsWithoutRetrying() = runBlocking<Unit> {
        val result = TestListenableWorkerBuilder<ProcessingWorker>(context).build().doWork()

        assertThat(result).isInstanceOf(ListenableWorker.Result.Success::class)
    }
}
