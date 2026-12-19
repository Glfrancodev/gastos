package io.github.glfrancodev.gastos.capture

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.settings.BankApp
import io.github.glfrancodev.gastos.settings.KnownBankApps
import org.junit.Test

class BankAppDetectorTest {
    private val defaults = KnownBankApps.packages

    @Test
    fun nullOrBlankPackage_isNeverABank() {
        val withBlank = defaults + "" + "   "
        assertThat(BankAppDetector.isConfiguredBank(null, withBlank)).isFalse()
        assertThat(BankAppDetector.isConfiguredBank("", withBlank)).isFalse()
        assertThat(BankAppDetector.isConfiguredBank("   ", withBlank)).isFalse()
        assertThat(BankAppDetector.detectBankAppId(null, withBlank)).isNull()
        assertThat(BankAppDetector.detectBankAppId(" ", withBlank)).isNull()
    }

    @Test
    fun knownBankPackage_isDetected() {
        assertThat(BankAppDetector.isConfiguredBank("com.bancounion.unimovilplus", defaults)).isTrue()
        assertThat(BankAppDetector.detectBankAppId("com.bcp.bo.wallet", defaults))
            .isEqualTo("com.bcp.bo.wallet")
    }

    @Test
    fun nonBankPackage_returnsNullAndFalse() {
        assertThat(BankAppDetector.isConfiguredBank("com.whatsapp", defaults)).isFalse()
        assertThat(BankAppDetector.detectBankAppId("com.whatsapp", defaults)).isNull()
    }

    @Test
    fun emptyConfiguredSet_matchesNothing() {
        assertThat(BankAppDetector.isConfiguredBank("com.bancosol.altoke", emptySet())).isFalse()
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
        assertThat(BankAppDetector.isConfiguredBank("COM.BCP.BO.WALLET", defaults)).isFalse()
    }

    @Test
    fun bankAppCollectionVariant_onlyMatchesEnabledEntries() {
        val apps =
            listOf(
                BankApp("com.bancosol.altoke", "Altoke", enabled = true),
                BankApp("com.bcp.bo.wallet", "Yape Bolivia", enabled = false)
            )
        assertThat(BankAppDetector.detectBankAppIdFromApps("com.bancosol.altoke", apps))
            .isEqualTo("com.bancosol.altoke")
        assertThat(BankAppDetector.detectBankAppIdFromApps("com.bcp.bo.wallet", apps)).isNull()
        assertThat(BankAppDetector.detectBankAppIdFromApps(null, apps)).isNull()
    }

    @Test
    fun nullForegroundAppExtension_returnsNull() {
        val foreground: ForegroundApp? = null
        assertThat(foreground.detectBankAppId(defaults)).isNull()
    }
}
