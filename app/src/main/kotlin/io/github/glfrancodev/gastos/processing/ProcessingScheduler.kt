package io.github.glfrancodev.gastos.processing

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.glfrancodev.gastos.appContainer
import java.time.Duration
import java.util.concurrent.TimeUnit

/** Pide que se procesen las capturas pendientes. Las pantallas lo reciben para no depender de WorkManager. */
fun interface ProcessingTrigger {
    fun requestProcessing()
}

/**
 * La única cola de procesamiento (plan, sección 3, "Disparadores"): un trabajo único de WorkManager
 * ([WORK_NAME]) que corre [ProcessingWorker] con red y backoff exponencial. Cada pedido se encadena
 * detrás del que esté corriendo (`APPEND_OR_REPLACE`), así una captura guardada a mitad de una corrida
 * no se pierde hasta el día siguiente. Un trabajo periódico diario ([DAILY_WORK_NAME]) solo vuelve a
 * encolar esa cola, como respaldo; nunca procesa por su cuenta.
 *
 * Si WorkManager no está inicializado (por ejemplo, en un test que no lo prepara), el pedido se ignora
 * con un aviso en el log: el próximo disparador lo vuelve a intentar.
 */
class ProcessingScheduler(context: Context) : ProcessingTrigger {
    private val appContext = context.applicationContext

    override fun requestProcessing() = requestProcessingAfter(Duration.ZERO)

    /** Encola la cola con una espera inicial (por ejemplo, para que una captura nueva se asiente). */
    fun requestProcessingAfter(delay: Duration) = withWorkManager { workManager ->
        val request =
            OneTimeWorkRequestBuilder<ProcessingWorker>()
                .setConstraints(networkConstraints())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF.toMillis(), TimeUnit.MILLISECONDS)
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** Programa el respaldo diario; si ya estaba programado, lo deja como está. */
    fun ensureDailyBackup() = withWorkManager { workManager ->
        val request =
            PeriodicWorkRequestBuilder<ProcessingKickWorker>(1, TimeUnit.DAYS)
                .setConstraints(networkConstraints())
                .build()
        workManager.enqueueUniquePeriodicWork(DAILY_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private fun networkConstraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun withWorkManager(action: (WorkManager) -> Unit) {
        try {
            action(WorkManager.getInstance(appContext))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "WorkManager is not available; processing will be requested again later", e)
        }
    }

    companion object {
        private const val TAG = "ProcessingScheduler"
        const val WORK_NAME = "capture-processing"
        const val DAILY_WORK_NAME = "capture-processing-daily"

        /** Primer reintento al minuto; después WorkManager lo duplica (hasta 5 horas). */
        val BACKOFF: Duration = Duration.ofMinutes(1)
    }
}

/**
 * Corre una corrida de [CaptureProcessor] en segundo plano.
 * - Bloqueado (sin key, sin categorías, cuenta rechazada): termina bien y espera el próximo disparador.
 * - Con capturas para reintentar: `retry()` con backoff exponencial.
 * - Con capturas recién hechas esperando su audio: encola otra corrida para cuando se asienten.
 */
class ProcessingWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        return when (val result = container.captureProcessor.processPending()) {
            is BatchResult.Blocked -> Result.success()

            is BatchResult.Ran -> {
                if (result.settling) {
                    container.processingScheduler.requestProcessingAfter(Duration.ofMillis(CaptureProcessor.SETTLE_MS))
                }
                if (result.retry) Result.retry() else Result.success()
            }
        }
    }
}

/** Respaldo diario: solo encola la cola única, para que nunca corran dos procesamientos en paralelo. */
class ProcessingKickWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        applicationContext.appContainer.processingScheduler.requestProcessing()
        return Result.success()
    }
}
