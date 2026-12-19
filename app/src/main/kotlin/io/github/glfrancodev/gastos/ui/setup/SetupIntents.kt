package io.github.glfrancodev.gastos.ui.setup

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.ActivityResult

internal fun dispatchSetupStepAction(
    action: SetupStepAction,
    context: Context,
    requestMicrophoneLauncher: ManagedActivityResultLauncher<String, Boolean>,
    unusedAppRestrictionsLauncher: ManagedActivityResultLauncher<Intent, ActivityResult>,
    onOpenBankApps: () -> Unit
) {
    when (action) {
        SetupStepAction.OpenAppDetails -> startActivitySafely(context, createAppDetailsIntent(context))

        SetupStepAction.OpenAccessibilitySettings ->
            startActivitySafely(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

        SetupStepAction.RequestMicrophonePermission ->
            requestMicrophoneLauncher.launch(Manifest.permission.RECORD_AUDIO)

        SetupStepAction.OpenUnusedAppRestrictions ->
            launchUnusedAppRestrictions(context, unusedAppRestrictionsLauncher)

        SetupStepAction.OpenBankApps -> onOpenBankApps()

        SetupStepAction.OpenBatterySettings -> openBatterySettings(context)
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun launchUnusedAppRestrictions(
    context: Context,
    launcher: ManagedActivityResultLauncher<Intent, ActivityResult>
) {
    val intent = createManageUnusedAppRestrictionsIntentOrFallback(context)
    try {
        launcher.launch(intent)
    } catch (_: ActivityNotFoundException) {
        startActivitySafely(context, createAppDetailsIntent(context))
    } catch (_: SecurityException) {
        startActivitySafely(context, createAppDetailsIntent(context))
    }
}

private fun openBatterySettings(context: Context) {
    val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    try {
        context.startActivity(batteryIntent)
    } catch (_: ActivityNotFoundException) {
        startActivitySafely(context, createAppDetailsIntent(context))
    } catch (_: SecurityException) {
        startActivitySafely(context, createAppDetailsIntent(context))
    }
}

private fun startActivitySafely(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            // Device exposes no settings activity.
        }
    }
}
