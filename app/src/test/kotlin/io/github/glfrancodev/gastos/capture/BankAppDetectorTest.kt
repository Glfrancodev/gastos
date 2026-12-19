package io.github.glfrancodev.gastos.capture

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.settings.KnownBankApps
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BankAppDetectorTest {
    private val defaults = KnownBankApps.packages

    @Test
    fun nullOrBlankPackage_returnsNull() {
        val withBlank = defaults + "" + "   "
        assertThat(BankAppDetector.detectBankAppId(null, withBlank)).isNull()
        assertThat(BankAppDetector.detectBankAppId("", withBlank)).isNull()
        assertThat(BankAppDetector.detectBankAppId(" ", withBlank)).isNull()
    }

    @Test
    fun knownBankPackage_isDetected() {
        assertThat(BankAppDetector.detectBankAppId("com.bancounion.unimovilplus", defaults))
            .isEqualTo("com.bancounion.unimovilplus")
        assertThat(BankAppDetector.detectBankAppId("com.bcp.bo.wallet", defaults))
            .isEqualTo("com.bcp.bo.wallet")
    }

    @Test
    fun nonBankPackage_returnsNull() {
        assertThat(BankAppDetector.detectBankAppId("com.whatsapp", defaults)).isNull()
    }

    @Test
    fun emptyConfiguredSet_matchesNothing() {
        assertThat(BankAppDetector.detectBankAppId("com.bancosol.altoke", emptySet())).isNull()
    }

    @Test
    fun customEnabledBank_isDetectedAndDisabledIsIgnored() {
        val enabled = setOf("com.bisa.ebisaplus")
        assertThat(BankAppDetector.detectBankAppId("com.bisa.ebisaplus", enabled))
            .isEqualTo("com.bisa.ebisaplus")
        assertThat(BankAppDetector.detectBankAppId("com.bancosol.altoke", enabled)).isNull()
    }

    @Test
    fun packageMatchIsCaseSensitive() {
        assertThat(BankAppDetector.detectBankAppId("COM.BCP.BO.WALLET", defaults)).isNull()
    }

    @Test
    fun foregroundAppExtension_handlesNullAndNonNullReceivers() {
        val noApp: ForegroundApp? = null
        assertThat(noApp.detectBankAppId(defaults)).isNull()

        val bankApp = ForegroundApp("com.bancosol.altoke", AccessibilityNodeInfo())
        assertThat(bankApp.detectBankAppId(defaults)).isEqualTo("com.bancosol.altoke")

        val otherApp = ForegroundApp("com.whatsapp", AccessibilityNodeInfo())
        assertThat(otherApp.detectBankAppId(defaults)).isNull()
    }
}
