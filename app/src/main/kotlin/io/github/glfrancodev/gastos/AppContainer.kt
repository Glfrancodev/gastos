package io.github.glfrancodev.gastos

import android.app.Application
import android.content.Context
import io.github.glfrancodev.gastos.capture.AndroidCaptureReadinessChecker
import io.github.glfrancodev.gastos.capture.CaptureReadinessChecker
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.settings.AppLabelResolver
import io.github.glfrancodev.gastos.settings.BankAppsRepository
import io.github.glfrancodev.gastos.settings.ButtonPositionStore
import io.github.glfrancodev.gastos.settings.InstalledAppsProvider
import io.github.glfrancodev.gastos.settings.PackageManagerAppLabelResolver
import io.github.glfrancodev.gastos.settings.PackageManagerInstalledAppsProvider
import io.github.glfrancodev.gastos.settings.SetupPreferencesStore
import io.github.glfrancodev.gastos.ui.setup.AndroidUnusedAppRestrictionsChecker
import io.github.glfrancodev.gastos.ui.setup.UnusedAppRestrictionsChecker

/**
 * Armado de dependencias a mano, sin framework (plan, principio 5). Una sola instancia por proceso,
 * en [GastosApp]: la base y los DataStore no se pueden abrir dos veces. Todo se crea al primer uso.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: GastosDatabase by lazy { GastosDatabase.create(appContext) }
    val fileStore: FileStore by lazy { DiskFileStore(appContext.filesDir) }
    val captureRepository: CaptureRepository by lazy { CaptureRepository(database, fileStore) }
    val bankAppsRepository: BankAppsRepository by lazy { BankAppsRepository.from(appContext) }
    val buttonPositionStore: ButtonPositionStore by lazy { ButtonPositionStore.from(appContext) }
    val setupPreferencesStore: SetupPreferencesStore by lazy { SetupPreferencesStore.from(appContext) }
    val installedAppsProvider: InstalledAppsProvider by lazy { PackageManagerInstalledAppsProvider(appContext) }
    val appLabelResolver: AppLabelResolver by lazy { PackageManagerAppLabelResolver(appContext) }
    val captureReadinessChecker: CaptureReadinessChecker by lazy { AndroidCaptureReadinessChecker(appContext) }
    val unusedAppRestrictionsChecker: UnusedAppRestrictionsChecker by lazy {
        AndroidUnusedAppRestrictionsChecker(appContext)
    }
}

/** Aplicación: solo aloja el [AppContainer]. */
class GastosApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}

/** El [AppContainer] del proceso. */
val Context.appContainer: AppContainer
    get() = (applicationContext as GastosApp).container
