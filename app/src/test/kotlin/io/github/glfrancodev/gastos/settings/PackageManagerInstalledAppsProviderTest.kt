package io.github.glfrancodev.gastos.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsOnly
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class PackageManagerInstalledAppsProviderTest {
    @Test
    fun queriesLauncherAppsDeduplicatesAndExcludesSelf() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(context.packageManager)

        fun registerLauncherActivity(packageName: String, activityName: String, label: String) {
            val component = ComponentName(packageName, activityName)
            val info =
                ActivityInfo().apply {
                    this.packageName = packageName
                    name = activityName
                    nonLocalizedLabel = label
                }
            shadowPm.addOrUpdateActivity(info)
            shadowPm.addIntentFilterForActivity(
                component,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
            )
        }

        registerLauncherActivity(context.packageName, "${context.packageName}.MainActivity", "Gastos")
        registerLauncherActivity("com.bancosol.altoke", "com.bancosol.altoke.MainActivity", "Altoke")
        registerLauncherActivity("com.bancosol.altoke", "com.bancosol.altoke.SecondaryActivity", "Altoke")
        registerLauncherActivity("com.whatsapp", "com.whatsapp.MainActivity", "WhatsApp")

        val provider =
            PackageManagerInstalledAppsProvider(
                context = context,
                ioDispatcher = StandardTestDispatcher(testScheduler)
            )
        val apps = provider.loadLauncherApps()
        val packages = provider.loadLauncherPackages()

        assertThat(apps)
            .containsExactly(
                InstalledApp("com.bancosol.altoke", "Altoke"),
                InstalledApp("com.whatsapp", "WhatsApp")
            )
        assertThat(packages).containsOnly("com.bancosol.altoke", "com.whatsapp")
    }
}
