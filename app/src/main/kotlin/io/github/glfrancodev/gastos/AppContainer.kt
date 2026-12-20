package io.github.glfrancodev.gastos

import android.app.Application
import android.content.Context
import io.github.glfrancodev.gastos.capture.AndroidCaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CategoryRepository
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.ExpenseRepository
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.export.CaptureExporter
import io.github.glfrancodev.gastos.processing.CaptureProcessor
import io.github.glfrancodev.gastos.processing.CaptureStages
import io.github.glfrancodev.gastos.processing.ProcessingScheduler
import io.github.glfrancodev.gastos.processing.ProcessingSettings
import io.github.glfrancodev.gastos.processing.ocr.CaptureOcrProcessor
import io.github.glfrancodev.gastos.processing.ocr.MlKitOcrEngine
import io.github.glfrancodev.gastos.processing.ocr.OcrEngine
import io.github.glfrancodev.gastos.processing.openai.HttpOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiClient
import io.github.glfrancodev.gastos.settings.AiSettings
import io.github.glfrancodev.gastos.settings.AiSettingsStore
import io.github.glfrancodev.gastos.settings.ApiKeyRepository
import io.github.glfrancodev.gastos.settings.AppLabelResolver
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.ButtonPositionStore
import io.github.glfrancodev.gastos.settings.InstalledAppsProvider
import io.github.glfrancodev.gastos.settings.PackageManagerAppLabelResolver
import io.github.glfrancodev.gastos.settings.PackageManagerInstalledAppsProvider
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.ui.setup.AndroidUnusedAppRestrictionsChecker
import io.github.glfrancodev.gastos.ui.setup.UnusedAppRestrictionsChecker
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * Armado de dependencias a mano, sin framework (plan, principio 5). Una sola instancia por proceso,
 * en [GastosApp]: la base y los DataStore no se pueden abrir dos veces. Todo se crea al primer uso.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Alcance del proceso para acciones que deben seguir si se sale de la pantalla (p. ej. reprocesar). */
    val applicationScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    val database: GastosDatabase by lazy { GastosDatabase.create(appContext) }
    val fileStore: FileStore by lazy { DiskFileStore(appContext.filesDir) }
    val captureRepository: CaptureRepository by lazy {
        CaptureRepository(
            database = database,
            fileStore = fileStore,
            // Cada captura guardada encola el procesamiento cuando se asiente (puede llegar su audio tarde).
            onCaptureSaved = {
                processingScheduler.requestProcessingAfter(Duration.ofMillis(CaptureProcessor.SETTLE_MS))
            }
        )
    }
    val categoryRepository: CategoryRepository by lazy { CategoryRepository(database) }
    val expenseRepository: ExpenseRepository by lazy { ExpenseRepository(database) }
    val ocrEngine: OcrEngine by lazy { MlKitOcrEngine() }
    val captureOcrProcessor: CaptureOcrProcessor by lazy {
        CaptureOcrProcessor(captureRepository, fileStore, ocrEngine)
    }
    val captureExporter: CaptureExporter by lazy {
        CaptureExporter(
            fileStore = fileStore,
            exportDirectory = CaptureExporter.directoryIn(appContext.cacheDir),
            ocrEngine = ocrEngine,
            persistOcrText = { id, text -> captureRepository.saveOcrTextIfAbsent(id, text) }
        )
    }
    val bankAppsRepository: BankAppsRepository by lazy { BankAppsRepository.from(appContext) }
    val buttonPositionStore: ButtonPositionStore by lazy { ButtonPositionStore.from(appContext) }
    val setupPreferencesStore: SetupPreferencesStore by lazy { SetupPreferencesStore.from(appContext) }
    val apiKeyRepository: ApiKeyRepository by lazy { ApiKeyRepository.from(appContext) }

    /** Modelos y esfuerzo de razonamiento; el worker de procesamiento lee `aiSettingsStore.settings.first()`. */
    val aiSettingsStore: AiSettingsStore by lazy { AiSettingsStore.from(appContext) }

    /** Un solo [OkHttpClient] por proceso (pool de conexiones compartido). */
    val okHttpClient: OkHttpClient by lazy { OkHttpClient() }
    val openAiClient: OpenAiClient by lazy {
        HttpOpenAiClient(apiKeyProvider = apiKeyRepository::apiKey, httpClient = okHttpClient)
    }

    /** La única cola de procesamiento (WorkManager). */
    val processingScheduler: ProcessingScheduler by lazy { ProcessingScheduler(appContext) }
    val captureStages: CaptureStages by lazy {
        CaptureStages(captureRepository, expenseRepository, fileStore, captureOcrProcessor, openAiClient)
    }
    val captureProcessor: CaptureProcessor by lazy {
        CaptureProcessor(
            captureRepository = captureRepository,
            categoryRepository = categoryRepository,
            stages = captureStages,
            ocrEngine = ocrEngine,
            settings = AppProcessingSettings(this)
        )
    }
    val installedAppsProvider: InstalledAppsProvider by lazy { PackageManagerInstalledAppsProvider(appContext) }
    val appLabelResolver: AppLabelResolver by lazy { PackageManagerAppLabelResolver(appContext) }
    val captureReadinessChecker: CaptureReadinessChecker by lazy { AndroidCaptureReadinessChecker(appContext) }
    val unusedAppRestrictionsChecker: UnusedAppRestrictionsChecker by lazy {
        AndroidUnusedAppRestrictionsChecker(appContext)
    }
}

/** Lee la key, las categorías y los modelos de los ajustes guardados en cada corrida. */
private class AppProcessingSettings(private val container: AppContainer) : ProcessingSettings {
    override suspend fun hasApiKey(): Boolean = container.apiKeyRepository.apiKey() != null

    override suspend fun categoriesChosen(): Boolean =
        container.setupPreferencesStore.categoriesOnboardingCompleted.first()

    override suspend fun aiSettings(): AiSettings = container.aiSettingsStore.settings.first()
}

/** Aplicación: aloja el [AppContainer] y, al arrancar, borra los zips de exportación con más de 1 hora. */
class GastosApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    /** Limpieza de arranque en curso (los tests la esperan para no pisarse con ella). */
    var startupCleanup: Job? = null
        private set

    override fun onCreate() {
        super.onCreate()
        // En segundo plano: no frena el arranque. Solo borra lo viejo (1 hora): si Android levantó el
        // proceso para servir el zip por FileProvider mientras Drive lo sube, ese zip es reciente y no se toca.
        startupCleanup =
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                container.captureExporter.clearTemporaries(CaptureExporter.CLEANUP_AGE)
            }
    }
}

/** El [AppContainer] del proceso. */
val Context.appContainer: AppContainer
    get() = (applicationContext as GastosApp).container
