package io.github.glfrancodev.gastos.ui.setup

import android.content.Context
import android.provider.Settings
import androidx.core.content.UnusedAppRestrictionsConstants
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UnusedAppRestrictionsCheckerTest {
    @Test
    fun mapsAllAndroidXUnusedAppRestrictionsConstants() {
        assertThat(mapUnusedAppRestrictionsStatus(UnusedAppRestrictionsConstants.DISABLED))
            .isEqualTo(UnusedAppRestrictionsStatus.EXEMPT)

        assertThat(mapUnusedAppRestrictionsStatus(UnusedAppRestrictionsConstants.API_30_BACKPORT))
            .isEqualTo(UnusedAppRestrictionsStatus.RESTRICTED)
        assertThat(mapUnusedAppRestrictionsStatus(UnusedAppRestrictionsConstants.API_30))
            .isEqualTo(UnusedAppRestrictionsStatus.RESTRICTED)
        assertThat(mapUnusedAppRestrictionsStatus(UnusedAppRestrictionsConstants.API_31))
            .isEqualTo(UnusedAppRestrictionsStatus.RESTRICTED)

        assertThat(mapUnusedAppRestrictionsStatus(UnusedAppRestrictionsConstants.FEATURE_NOT_AVAILABLE))
            .isEqualTo(UnusedAppRestrictionsStatus.UNAVAILABLE)
        assertThat(mapUnusedAppRestrictionsStatus(UnusedAppRestrictionsConstants.ERROR))
            .isEqualTo(UnusedAppRestrictionsStatus.UNAVAILABLE)
        assertThat(mapUnusedAppRestrictionsStatus(-999))
            .isEqualTo(UnusedAppRestrictionsStatus.UNAVAILABLE)
    }

    @Test
    fun androidCheckerCompletesCleanlyUnderRobolectric() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val checker = AndroidUnusedAppRestrictionsChecker(context)

        val status = checker.check()
        assertThat(status).isNotNull()
    }

    @Test
    fun createManageIntentReturnsValidIntentOrAppDetailsFallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val intent = createManageUnusedAppRestrictionsIntentOrFallback(context)
        assertThat(intent.action).isNotNull()

        val detailsIntent = createAppDetailsIntent(context)
        assertThat(detailsIntent.action).isEqualTo(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        assertThat(detailsIntent.data?.schemeSpecificPart).isEqualTo(context.packageName)
    }
}
