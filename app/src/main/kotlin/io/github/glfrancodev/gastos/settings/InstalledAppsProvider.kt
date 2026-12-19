package io.github.glfrancodev.gastos.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** App instalada con ícono en el launcher. */
data class InstalledApp(val packageName: String, val displayName: String)

/** Fuente de apps con ícono en el launcher; interfaz para inyectar fakes en tests. */
interface InstalledAppsProvider {
    suspend fun loadLauncherApps(): List<InstalledApp>

    /**
     * Devuelve solo los nombres de paquete de las apps con ícono en el launcher (sin esta app),
     * evitando llamadas a `loadLabel` cuando solo se necesita contar paquetes instalados.
     */
    suspend fun loadLauncherPackages(): Set<String> = loadLauncherApps().mapTo(mutableSetOf()) { it.packageName }
}

/**
 * Normaliza una lista cruda de pares `(packageName, label)`: excluye [ownPackageName] y paquetes
 * vacíos, deduplica apps con más de una actividad launcher y ordena alfabéticamente.
 */
internal fun normalizeInstalledApps(
    rawEntries: Iterable<Pair<String, String>>,
    ownPackageName: String
): List<InstalledApp> {
    val byPackage = linkedMapOf<String, InstalledApp>()
    for ((rawPackage, rawLabel) in rawEntries) {
        val packageName = rawPackage.trim()
        if (packageName.isEmpty() || packageName == ownPackageName || packageName in byPackage) continue
        val displayName = rawLabel.trim().ifEmpty { packageName }
        byPackage[packageName] = InstalledApp(packageName = packageName, displayName = displayName)
    }
    return byPackage.values.sortedWith(
        compareBy<InstalledApp, String>(String.CASE_INSENSITIVE_ORDER) { it.displayName }
            .thenBy { it.packageName }
    )
}

/**
 * Consulta las apps instaladas con intent `MAIN` + `LAUNCHER` (plan, sección 3).
 * Requiere `<queries>` declarado en `AndroidManifest.xml`, sin `QUERY_ALL_PACKAGES`.
 */
class PackageManagerInstalledAppsProvider(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : InstalledAppsProvider {
    private val appContext = context.applicationContext

    override suspend fun loadLauncherApps(): List<InstalledApp> = withContext(ioDispatcher) {
        val pm = appContext.packageManager
        val raw =
            queryLauncherActivities(pm).mapNotNull { info ->
                val packageName = info.activityInfo?.packageName ?: return@mapNotNull null
                val label = info.loadLabel(pm).toString()
                packageName to label
            }
        normalizeInstalledApps(raw, ownPackageName = appContext.packageName)
    }

    override suspend fun loadLauncherPackages(): Set<String> = withContext(ioDispatcher) {
        val ownPackage = appContext.packageName
        queryLauncherActivities(appContext.packageManager)
            .mapNotNull { info -> info.activityInfo?.packageName?.trim() }
            .filterTo(mutableSetOf()) { pkg -> pkg.isNotEmpty() && pkg != ownPackage }
    }

    private fun queryLauncherActivities(pm: PackageManager): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            // minSdk is 30; PackageManager.ResolveInfoFlags was introduced in API 33.
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    }
}
