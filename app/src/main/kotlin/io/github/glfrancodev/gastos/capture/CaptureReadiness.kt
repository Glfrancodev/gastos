package io.github.glfrancodev.gastos.capture

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat

/**
 * Snapshot of the live Android requirements needed for the floating capture button to work.
 */
data class DeviceReadinessSnapshot(val accessibilityEnabled: Boolean, val microphoneGranted: Boolean)

/**
 * Queries live system readiness for the floating button (accessibility service and microphone
 * permission). Abstracted as an interface so ViewModels can be tested without Android.
 */
fun interface CaptureReadinessChecker {
    fun check(): DeviceReadinessSnapshot
}

/**
 * Checks live readiness against Android's [AccessibilityManager], [Settings.Secure] and
 * [ContextCompat.checkSelfPermission].
 */
class AndroidCaptureReadinessChecker(context: Context) : CaptureReadinessChecker {
    private val appContext = context.applicationContext
    private val expectedPackage = appContext.packageName
    private val expectedClass = CaptureAccessibilityService::class.java.name

    override fun check(): DeviceReadinessSnapshot = DeviceReadinessSnapshot(
        accessibilityEnabled = isAccessibilityServiceEnabled(),
        microphoneGranted =
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
    )

    private fun isAccessibilityServiceEnabled(): Boolean =
        isListedInAccessibilityManager() || isListedInSecureSettings()

    private fun isListedInAccessibilityManager(): Boolean {
        val manager = appContext.getSystemService(AccessibilityManager::class.java) ?: return false
        val enabledServices =
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).orEmpty()
        val ids =
            buildList {
                for (info in enabledServices) {
                    info.id?.let(::add)
                    info.resolveInfo?.serviceInfo?.let { serviceInfo ->
                        add("${serviceInfo.packageName}/${serviceInfo.name}")
                    }
                }
            }
        return isServiceListedInEnabledIds(ids, expectedPackage, expectedClass)
    }

    private fun isListedInSecureSettings(): Boolean = try {
        val resolver = appContext.contentResolver
        val masterEnabled = Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        if (!masterEnabled) {
            false
        } else {
            val enabledSetting =
                Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            isServiceListedInSetting(enabledSetting, expectedPackage, expectedClass)
        }
    } catch (_: SecurityException) {
        false
    }
}

/**
 * Returns `true` if a flattened Android component name (short form `pkg/.Class` or full form
 * `pkg/full.Class`) matches [expectedPackage] and [expectedClass].
 */
internal fun matchesComponentId(flattenedComponent: String, expectedPackage: String, expectedClass: String): Boolean {
    val trimmed = flattenedComponent.trim()
    val slashIndex = trimmed.indexOf('/')
    if (slashIndex <= 0 || slashIndex == trimmed.lastIndex) return false
    val pkg = trimmed.substring(0, slashIndex)
    val rawClass = trimmed.substring(slashIndex + 1)
    val resolvedClass = if (rawClass.startsWith(".")) pkg + rawClass else rawClass
    return pkg == expectedPackage && resolvedClass == expectedClass
}

/** Returns `true` if any entry in [enabledIds] matches [expectedPackage] and [expectedClass]. */
internal fun isServiceListedInEnabledIds(
    enabledIds: Iterable<String>,
    expectedPackage: String,
    expectedClass: String
): Boolean = enabledIds.any { matchesComponentId(it, expectedPackage, expectedClass) }

/**
 * Parses Android's colon-separated `ENABLED_ACCESSIBILITY_SERVICES` setting and checks whether the
 * target service is present.
 */
internal fun isServiceListedInSetting(
    enabledServicesSetting: String?,
    expectedPackage: String,
    expectedClass: String
): Boolean {
    if (enabledServicesSetting.isNullOrBlank()) return false
    return isServiceListedInEnabledIds(
        enabledIds = enabledServicesSetting.split(':'),
        expectedPackage = expectedPackage,
        expectedClass = expectedClass
    )
}
