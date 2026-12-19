package io.github.glfrancodev.gastos.settings

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows

@RunWith(AndroidJUnit4::class)
class PackageManagerAppLabelResolverTest {
    @Test
    fun resolvesInstalledPackageLabelAndReturnsNullForUnknownOrBlank() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = Shadows.shadowOf(context.packageManager)

        val packageInfo =
            PackageInfo().apply {
                packageName = "com.bancosol.altoke"
                applicationInfo =
                    ApplicationInfo().apply {
                        packageName = "com.bancosol.altoke"
                        nonLocalizedLabel = "Altoke"
                    }
            }
        shadowPm.installPackage(packageInfo)

        val resolver = PackageManagerAppLabelResolver(context)
        assertThat(resolver.resolveLabel("com.bancosol.altoke")).isEqualTo("Altoke")
        assertThat(resolver.resolveLabel("com.does.not.exist")).isNull()
        assertThat(resolver.resolveLabel("   ")).isNull()
    }
}
