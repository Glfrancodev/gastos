package io.github.glfrancodev.gastos.capture

import android.Manifest
import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows

class CaptureReadinessMatchingTest {
    private val releasePkg = "io.github.glfrancodev.gastos"
    private val debugPkg = "io.github.glfrancodev.gastos.debug"
    private val serviceClass = CaptureAccessibilityService::class.java.name

    @Test
    fun matchesShortAndFullComponentNames() {
        assertThat(
            matchesComponentId(
                "$releasePkg/.capture.CaptureAccessibilityService",
                releasePkg,
                serviceClass
            )
        ).isTrue()
        assertThat(
            matchesComponentId(
                "$releasePkg/$serviceClass",
                releasePkg,
                serviceClass
            )
        ).isTrue()
        assertThat(
            matchesComponentId(
                "$debugPkg/$serviceClass",
                debugPkg,
                serviceClass
            )
        ).isTrue()
    }

    @Test
    fun rejectsOtherPackagesClassesAndMalformedStrings() {
        assertThat(matchesComponentId("$debugPkg/$serviceClass", releasePkg, serviceClass)).isFalse()
        assertThat(matchesComponentId("$releasePkg/.other.Service", releasePkg, serviceClass)).isFalse()
        assertThat(matchesComponentId("", releasePkg, serviceClass)).isFalse()
        assertThat(matchesComponentId("no-slash", releasePkg, serviceClass)).isFalse()
        assertThat(matchesComponentId("$releasePkg/", releasePkg, serviceClass)).isFalse()
        assertThat(matchesComponentId("/$serviceClass", releasePkg, serviceClass)).isFalse()
    }

    @Test
    fun parsesColonSeparatedSecureSetting() {
        val setting =
            "com.other.app/.OtherService:$releasePkg/.capture.CaptureAccessibilityService:com.third/com.third.Svc"
        assertThat(isServiceListedInSetting(setting, releasePkg, serviceClass)).isTrue()
        assertThat(isServiceListedInSetting(setting, debugPkg, serviceClass)).isFalse()
        assertThat(isServiceListedInSetting(null, releasePkg, serviceClass)).isFalse()
        assertThat(isServiceListedInSetting("   ", releasePkg, serviceClass)).isFalse()
    }
}

@RunWith(AndroidJUnit4::class)
class AndroidCaptureReadinessCheckerTest {
    @Test
    fun reportsDisabledByDefaultAndEnabledWhenSystemSettingAndMicPermissionArePresent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val checker = AndroidCaptureReadinessChecker(context)

        val initial = checker.check()
        assertThat(initial.accessibilityEnabled).isFalse()
        assertThat(initial.microphoneGranted).isFalse()

        val resolver = context.contentResolver
        val component = "${context.packageName}/${CaptureAccessibilityService::class.java.name}"
        Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, component)
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.RECORD_AUDIO)

        val ready = checker.check()
        assertThat(ready.accessibilityEnabled).isTrue()
        assertThat(ready.microphoneGranted).isTrue()

        // Turning off the master accessibility switch disables it even if the list still has the entry.
        Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        assertThat(checker.check().accessibilityEnabled).isFalse()
    }
}
