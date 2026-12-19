package io.github.glfrancodev.gastos.ui.setup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.content.PackageManagerCompat
import androidx.core.content.UnusedAppRestrictionsConstants
import java.util.concurrent.CancellationException as FutureCancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Simplified state of Android's unused app restrictions (auto-revocation of permissions /
 * hibernation) for the setup wizard.
 */
enum class UnusedAppRestrictionsStatus {
    /** Restrictions are disabled for this app (✓). */
    EXEMPT,

    /** This device does not have unused app restrictions for this app (✓, no action needed). */
    NOT_AVAILABLE,

    /** Restrictions are active and may revoke permissions over time (✗). */
    RESTRICTED,

    /** Status could not be queried due to an error (show manual instruction without ✓/✗). */
    UNKNOWN
}

/**
 * Maps the raw integer status from [PackageManagerCompat.getUnusedAppRestrictionsStatus] into
 * [UnusedAppRestrictionsStatus].
 */
fun mapUnusedAppRestrictionsStatus(rawStatus: Int): UnusedAppRestrictionsStatus = when (rawStatus) {
    UnusedAppRestrictionsConstants.DISABLED -> UnusedAppRestrictionsStatus.EXEMPT

    UnusedAppRestrictionsConstants.FEATURE_NOT_AVAILABLE -> UnusedAppRestrictionsStatus.NOT_AVAILABLE

    UnusedAppRestrictionsConstants.API_30_BACKPORT,
    UnusedAppRestrictionsConstants.API_30,
    UnusedAppRestrictionsConstants.API_31 -> UnusedAppRestrictionsStatus.RESTRICTED

    UnusedAppRestrictionsConstants.ERROR -> UnusedAppRestrictionsStatus.UNKNOWN

    else -> UnusedAppRestrictionsStatus.UNKNOWN
}

/** Queries whether Android's unused app restrictions apply to this app. */
fun interface UnusedAppRestrictionsChecker {
    suspend fun check(): UnusedAppRestrictionsStatus
}

/**
 * Live implementation backed by [PackageManagerCompat.getUnusedAppRestrictionsStatus].
 */
class AndroidUnusedAppRestrictionsChecker(context: Context) : UnusedAppRestrictionsChecker {
    private val appContext = context.applicationContext

    override suspend fun check(): UnusedAppRestrictionsStatus = suspendCancellableCoroutine { continuation ->
        val future =
            try {
                PackageManagerCompat.getUnusedAppRestrictionsStatus(appContext)
            } catch (_: SecurityException) {
                if (continuation.isActive) {
                    continuation.resume(UnusedAppRestrictionsStatus.UNKNOWN)
                }
                return@suspendCancellableCoroutine
            } catch (_: IllegalStateException) {
                if (continuation.isActive) {
                    continuation.resume(UnusedAppRestrictionsStatus.UNKNOWN)
                }
                return@suspendCancellableCoroutine
            }

        continuation.invokeOnCancellation { future.cancel(false) }

        future.addListener(
            {
                val status =
                    try {
                        mapUnusedAppRestrictionsStatus(future.get())
                    } catch (_: ExecutionException) {
                        UnusedAppRestrictionsStatus.UNKNOWN
                    } catch (_: InterruptedException) {
                        UnusedAppRestrictionsStatus.UNKNOWN
                    } catch (_: FutureCancellationException) {
                        UnusedAppRestrictionsStatus.UNKNOWN
                    }
                if (continuation.isActive) {
                    continuation.resume(status)
                }
            },
            Executor(Runnable::run)
        )
    }
}

/**
 * Creates the system intent to manage unused app restrictions via [IntentCompat], falling back to
 * App Info when the device does not expose the dedicated screen.
 *
 * Callers must launch this intent with `StartActivityForResult` / `startActivityForResult`.
 */
fun createManageUnusedAppRestrictionsIntentOrFallback(
    context: Context,
    createIntent: (Context, String) -> Intent = IntentCompat::createManageUnusedAppRestrictionsIntent
): Intent = try {
    createIntent(context, context.packageName)
} catch (_: UnsupportedOperationException) {
    createAppDetailsIntent(context)
} catch (_: SecurityException) {
    createAppDetailsIntent(context)
} catch (_: IllegalStateException) {
    createAppDetailsIntent(context)
}

/** Creates an intent pointing to this app's Android App Info screen. */
fun createAppDetailsIntent(context: Context): Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
    data = Uri.fromParts("package", context.packageName, null)
}
