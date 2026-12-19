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
            launchUnusedAppRestrictions(context, launch = unusedAppRestrictionsLauncher::launch)

        SetupStepAction.OpenBankApps -> onOpenBankApps()

        SetupStepAction.OpenBatterySettings -> openBatterySettings(context)
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun launchUnusedAppRestrictions(
    context: Context,
    launch: (Intent) -> Unit,
    createIntent: (Context) -> Intent = ::createManageUnusedAppRestrictionsIntentOrFallback,
    startFallback: (Intent) -> Unit = { intent -> startActivitySafely(context, intent) }
) {
    val intent = createIntent(context)
    try {
        launch(intent)
    } catch (_: ActivityNotFoundException) {
        startFallback(createAppDetailsIntent(context))
    } catch (_: SecurityException) {
        startFallback(createAppDetailsIntent(context))
    }
}

internal fun openBatterySettings(context: Context, start: (Intent) -> Unit = context::startActivity) {
    val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    try {
        start(batteryIntent)
    } catch (_: ActivityNotFoundException) {
        startActivitySafely(context, createAppDetailsIntent(context), start = start)
    } catch (_: SecurityException) {
        startActivitySafely(context, createAppDetailsIntent(context), start = start)
    }
}

internal fun startActivitySafely(context: Context, intent: Intent, start: (Intent) -> Unit = context::startActivity) {
    try {
        start(intent)
    } catch (_: ActivityNotFoundException) {
        startFallbackSettings(start)
    } catch (_: SecurityException) {
        startFallbackSettings(start)
    }
}

private fun startFallbackSettings(start: (Intent) -> Unit) {
    try {
        start(Intent(Settings.ACTION_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        // El celular no expone una actividad de Ajustes.
    } catch (_: SecurityException) {
        // El sistema bloquea el acceso a Ajustes.
    }
}
