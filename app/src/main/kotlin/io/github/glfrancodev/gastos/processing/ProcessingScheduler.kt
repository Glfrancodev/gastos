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
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.glfrancodev.gastos.appContainer
import java.time.Clock
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pide que se procesen las capturas pendientes. Las pantallas lo reciben para no depender de WorkManager. */
fun interface ProcessingTrigger {
    fun requestProcessing()
}

/**
 * La única cola de procesamiento (plan, sección 3, "Disparadores"): un trabajo único de WorkManager
 * ([WORK_NAME]) que corre [ProcessingWorker] con red y backoff exponencial. Un trabajo periódico diario
 * ([DAILY_WORK_NAME]) solo vuelve a encolar esa cola, como respaldo; nunca procesa por su cuenta.
 *
 * Cómo se decide cada pedido (que corre a hora `ahora + espera`), en un solo hilo para que dos pedidos
 * seguidos no se pisen:
 * - Si una corrida está **en curso**, se encadena una sola detrás (`APPEND_OR_REPLACE`): la que corre
 *   pudo haber leído la lista antes de la captura nueva. Si ya hay una encadenada, no se agrega otra.
 * - Si hay una **esperando** (backoff o espera inicial) que va a correr a tiempo, se deja; si correría
 *   más tarde de lo pedido (por ejemplo, la usuaria guardó la key durante un backoff de horas), se
 *   **reemplaza** para que corra cuando se pidió.
 * - Si no hay nada, se encola.
 *
 * Así la cola tiene a lo sumo una corrida en curso y una esperando. Las pantallas piden sin esperar
 * ([requestProcessingAfter]); los workers usan [enqueue], que vuelve recién cuando WorkManager guardó el
 * pedido: si el worker terminara antes, Android podría congelar el proceso y el pedido se perdería.
 * Si WorkManager no está inicializado
 * (por ejemplo, en un test que no lo prepara), el pedido se ignora con un aviso en el log.
 */
class ProcessingScheduler(
    context: Context,
    private val clock: Clock = Clock.systemUTC(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
) : ProcessingTrigger {
    private val appContext = context.applicationContext
    private val dispatcher = dispatcher
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    override fun requestProcessing() = requestProcessingAfter(Duration.ZERO)

    /** Pide una corrida dentro de [delay] (por ejemplo, para que una captura nueva se asiente), sin esperar. */
    fun requestProcessingAfter(delay: Duration) {
        scope.launch { enqueue(delay) }
    }

    /**
     * Pide una corrida dentro de [delay] y espera a que WorkManager la guarde (para los workers).
     * @return `false` si WorkManager no pudo leer o guardar el pedido (por ejemplo, almacenamiento lleno):
     * el worker que llamó tiene que reintentar.
     */
    suspend fun enqueue(delay: Duration = Duration.ZERO): Boolean = withContext(dispatcher) {
        val workManager = workManagerOrNull() ?: return@withContext true
        try {
            schedule(workManager, delay)
            true
        } catch (e: ExecutionException) {
            Log.w(TAG, "WorkManager could not save the processing request", e)
            false
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(TAG, "Interrupted while saving the processing request", e)
            false
        }
    }

    private fun schedule(workManager: WorkManager, delay: Duration) {
        val unfinished = workManager.getWorkInfosForUniqueWork(WORK_NAME).get().filter { !it.state.isFinished }
        val running = unfinished.any { it.state == WorkInfo.State.RUNNING }
        val waiting = unfinished.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        val dueAt = clock.millis() + delay.toMillis()
        val policy =
            when {
                running -> ExistingWorkPolicy.APPEND_OR_REPLACE.takeIf { waiting.isEmpty() }
                waiting.any { it.state == WorkInfo.State.ENQUEUED && it.nextScheduleTimeMillis <= dueAt } -> null
                else -> ExistingWorkPolicy.REPLACE
            } ?: return
        workManager.enqueueUniqueWork(WORK_NAME, policy, processingRequest(delay)).result.get()
    }

    private fun processingRequest(delay: Duration) = OneTimeWorkRequestBuilder<ProcessingWorker>()
        .setConstraints(networkConstraints())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF.toMillis(), TimeUnit.MILLISECONDS)
        .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
        .build()

    /** Programa el respaldo diario (la primera vez, para dentro de un día); si ya estaba, lo deja. */
    fun ensureDailyBackup() {
        scope.launch {
            val request =
                PeriodicWorkRequestBuilder<ProcessingKickWorker>(1, TimeUnit.DAYS)
                    .setConstraints(networkConstraints())
                    .setInitialDelay(1, TimeUnit.DAYS)
                    .build()
            workManagerOrNull()?.enqueueUniquePeriodicWork(DAILY_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }

    private fun networkConstraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun workManagerOrNull(): WorkManager? = try {
        WorkManager.getInstance(appContext)
    } catch (e: IllegalStateException) {
        Log.w(TAG, "WorkManager is not available; processing will be requested again later", e)
        null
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
 * - Si no, con capturas recién hechas esperando su audio: pide otra corrida para cuando se asienten
 *   (si WorkManager no pudo guardarla, `retry()`).
 */
class ProcessingWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = applicationContext.appContainer
        return when (val result = container.captureProcessor.processPending()) {
            is BatchResult.Blocked -> Result.success()

            is BatchResult.Ran -> {
                // Con retry, el reintento ya vuelve a mirar las capturas que se están asentando.
                if (result.retry) {
                    Result.retry()
                } else {
                    val settleDelay = Duration.ofMillis(CaptureProcessor.SETTLE_MS)
                    if (!result.settling || container.processingScheduler.enqueue(settleDelay)) {
                        Result.success()
                    } else {
                        Result.retry()
                    }
                }
            }
        }
    }
}

/** Respaldo diario: solo encola la cola única, para que nunca corran dos procesamientos en paralelo. */
class ProcessingKickWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result =
        if (applicationContext.appContainer.processingScheduler.enqueue()) Result.success() else Result.retry()
}
