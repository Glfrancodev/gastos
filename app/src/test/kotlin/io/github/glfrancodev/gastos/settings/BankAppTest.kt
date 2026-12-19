package io.github.glfrancodev.gastos.settings

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEmpty
import assertk.assertions.isNull
import org.junit.Test

class BankAppTest {
    @Test
    fun knownBankApps_containsSixExpectedBolivianBanks() {
        assertThat(KnownBankApps.packages)
            .containsExactlyInAnyOrder(
                "com.bancounion.unimovilplus",
                "com.bancosol.altoke",
                "bo.com.bmsc.bancamovil",
                "com.bg.ganamovil",
                "com.baneco.application",
                "com.bcp.bo.wallet"
            )
        KnownBankApps.all.forEach { bank ->
            assertThat(bank.displayName.trim()).isNotEmpty()
            assertThat(KnownBankApps.displayNameFor(bank.packageName)).isEqualTo(bank.displayName)
        }
        assertThat(KnownBankApps.displayNameFor("com.unknown.app")).isNull()
    }

    @Test
    fun buildBankAppList_putsEnabledFirstThenAlphabetical() {
        val installed =
            listOf(
                InstalledApp("com.whatsapp", "WhatsApp"),
                InstalledApp("com.bcp.bo.wallet", "Yape Bolivia"),
                InstalledApp("com.android.chrome", "Chrome"),
                InstalledApp("com.bancosol.altoke", "Altoke")
            )
        val result =
            buildBankAppList(
                installedApps = installed,
                enabledPackages = setOf("com.bcp.bo.wallet", "com.bancosol.altoke")
            )
        assertThat(result)
            .containsExactly(
                BankApp("com.bancosol.altoke", "Altoke", enabled = true),
                BankApp("com.bcp.bo.wallet", "Yape Bolivia", enabled = true),
                BankApp("com.android.chrome", "Chrome", enabled = false),
                BankApp("com.whatsapp", "WhatsApp", enabled = false)
            )
    }

    @Test
    fun buildBankAppList_filtersByDisplayNameOrPackageIgnoringCase() {
        val installed =
            listOf(
                InstalledApp("com.bancosol.altoke", "Altoke"),
                InstalledApp("bo.com.bmsc.bancamovil", "BMSC Móvil"),
                InstalledApp("com.whatsapp", "WhatsApp")
            )
        assertThat(buildBankAppList(installed, setOf("com.bancosol.altoke"), query = "  altoke "))
            .containsExactly(BankApp("com.bancosol.altoke", "Altoke", enabled = true))
        assertThat(buildBankAppList(installed, emptySet(), query = "BMSC.BANCA"))
            .containsExactly(BankApp("bo.com.bmsc.bancamovil", "BMSC Móvil", enabled = false))
    }

    @Test
    fun normalizeInstalledApps_deduplicatesExcludesSelfAndSorts() {
        val raw =
            listOf(
                "io.github.glfrancodev.gastos" to "Gastos",
                "" to "Vacío",
                "com.whatsapp" to "WhatsApp",
                "com.whatsapp" to "WhatsApp Cam",
                "com.bancosol.altoke" to "  ",
                "com.android.chrome" to "chrome"
            )
        val normalized = normalizeInstalledApps(raw, ownPackageName = "io.github.glfrancodev.gastos")
        assertThat(normalized)
            .containsExactly(
                InstalledApp("com.android.chrome", "chrome"),
                InstalledApp("com.bancosol.altoke", "com.bancosol.altoke"),
                InstalledApp("com.whatsapp", "WhatsApp")
            )
    }
}
