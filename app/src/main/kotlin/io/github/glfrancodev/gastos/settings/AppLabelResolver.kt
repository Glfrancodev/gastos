package io.github.glfrancodev.gastos.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves the user-visible label of a single Android package name, or `null` if unavailable.
 * Abstracted for unit tests and cheap per-package lookup (without scanning all launcher apps).
 */
fun interface AppLabelResolver {
    suspend fun resolveLabel(packageName: String): String?
}

/**
 * Queries `PackageManager.getApplicationInfo` + `getApplicationLabel` for a single package on
 * [ioDispatcher]. Relies on the `<queries>` declaration in `AndroidManifest.xml`.
 */
class PackageManagerAppLabelResolver(context: Context, private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) :
    AppLabelResolver {
    private val appContext = context.applicationContext

    override suspend fun resolveLabel(packageName: String): String? {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty()) return null
        return withContext(ioDispatcher) {
            val pm = appContext.packageManager
            try {
                val info =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(trimmed, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        // minSdk is 30; ApplicationInfoFlags was introduced in API 33.
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(trimmed, 0)
                    }
                pm.getApplicationLabel(info).toString().trim().ifEmpty { null }
            } catch (_: PackageManager.NameNotFoundException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
