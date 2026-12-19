package io.github.glfrancodev.gastos.ui.setup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupIntentsTest {
    @Test
    fun manageUnusedAppRestrictionsFallsBackToAppDetailsOnUnsupportedOperation() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val intent =
            createManageUnusedAppRestrictionsIntentOrFallback(context) { _, _ ->
                throw UnsupportedOperationException("not supported")
            }

        assertThat(intent.action).isEqualTo(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        assertThat(intent.data?.schemeSpecificPart).isEqualTo(context.packageName)
    }

    @Test
    fun launchUnusedAppRestrictionsFallsBackToAppDetailsOnActivityNotFound() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fallbackIntents = mutableListOf<Intent>()

        launchUnusedAppRestrictions(
            context = context,
            launch = { throw ActivityNotFoundException("missing activity") },
            createIntent = { Intent("custom.UNUSED_RESTRICTIONS") },
            startFallback = { fallbackIntents.add(it) }
        )

        assertThat(fallbackIntents.map { it.action })
            .containsExactly(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        assertThat(fallbackIntents.single().data?.schemeSpecificPart).isEqualTo(context.packageName)
    }

    @Test
    fun openBatterySettingsFallsBackFromBatteryToAppDetailsToGenericSettings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val attemptedActions = mutableListOf<String?>()

        openBatterySettings(context) { intent ->
            attemptedActions.add(intent.action)
            if (intent.action != Settings.ACTION_SETTINGS) {
                throw ActivityNotFoundException("not available")
            }
        }

        assertThat(attemptedActions)
            .containsExactly(
                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Settings.ACTION_SETTINGS
            )
    }

    @Test
    fun openBatterySettingsFallsBackOnSecurityException() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val attemptedActions = mutableListOf<String?>()

        openBatterySettings(context) { intent ->
            attemptedActions.add(intent.action)
            if (intent.action == Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) {
                throw SecurityException("oem restricted")
            }
        }

        assertThat(attemptedActions)
            .containsExactly(
                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS
            )
    }

    @Test
    fun startActivitySafelyFallsBackOnSecurityExceptionAndIgnoresMissingFallbackSettingsActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val attemptedNotFound = mutableListOf<String?>()

        startActivitySafely(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) { intent ->
            attemptedNotFound.add(intent.action)
            throw ActivityNotFoundException("no settings")
        }

        assertThat(attemptedNotFound)
            .containsExactly(
                Settings.ACTION_ACCESSIBILITY_SETTINGS,
                Settings.ACTION_SETTINGS
            )

        val attemptedSecurity = mutableListOf<String?>()

        startActivitySafely(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) { intent ->
            attemptedSecurity.add(intent.action)
            throw SecurityException("blocked")
        }

        assertThat(attemptedSecurity)
            .containsExactly(
                Settings.ACTION_ACCESSIBILITY_SETTINGS,
                Settings.ACTION_SETTINGS
            )
    }
}
