package io.github.glfrancodev.gastos.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.capture.BankAppDetector
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BankAppsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createDataStore(
        scope: CoroutineScope,
        fileName: String = "settings.preferences_pb"
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { File(tempFolder.root, fileName) }
    )

    @Test
    fun startsWithKnownBanksPreMarked() = runTest {
        val repository = BankAppsRepository(createDataStore(backgroundScope))

        assertThat(repository.enabledPackages.first()).isEqualTo(KnownBankApps.packages)
    }

    @Test
    fun disablingAndReEnablingKnownBankPersists() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val repository = BankAppsRepository(dataStore)
        val yape = "com.bcp.bo.wallet"

        repository.setEnabled(yape, enabled = false)
        val afterDisable = repository.enabledPackages.first()
        assertThat(afterDisable).doesNotContain(yape)
        assertThat(BankAppDetector.isConfiguredBank(yape, afterDisable)).isFalse()

        repository.setEnabled(yape, enabled = true)
        val afterReEnable = repository.enabledPackages.first()
        assertThat(afterReEnable).contains(yape)
        assertThat(BankAppDetector.detectBankAppId(yape, afterReEnable)).isEqualTo(yape)
    }

    @Test
    fun enablingAndDisablingCustomAppPersists() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val repository = BankAppsRepository(dataStore)
        val custom = "com.bisa.ebisaplus"

        repository.setEnabled(custom, enabled = true)
        val afterEnable = repository.enabledPackages.first()
        assertThat(afterEnable).contains(custom)
        assertThat(BankAppDetector.isConfiguredBank(custom, afterEnable)).isTrue()

        repository.setEnabled(custom, enabled = false)
        val afterDisable = repository.enabledPackages.first()
        assertThat(afterDisable).doesNotContain(custom)
        assertThat(BankAppDetector.detectBankAppId(custom, afterDisable)).isNull()
    }

    @Test
    fun resetToDefaultsRestoresKnownBanksAndDropsOverrides() = runTest {
        val repository = BankAppsRepository(createDataStore(backgroundScope))
        repository.setEnabled("com.bcp.bo.wallet", enabled = false)
        repository.setEnabled("com.custom.wallet", enabled = true)

        repository.resetToDefaults()

        assertThat(repository.enabledPackages.first()).isEqualTo(KnownBankApps.packages)
    }

    @Test
    fun newKnownBankInFutureVersionIsPickedUpWithoutLosingExistingOverrides() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val v1Repo = BankAppsRepository(dataStore, knownPackages = setOf("bank.a", "bank.b"))
        v1Repo.setEnabled("bank.b", enabled = false)
        v1Repo.setEnabled("custom.c", enabled = true)

        val v2Repo = BankAppsRepository(dataStore, knownPackages = setOf("bank.a", "bank.b", "bank.d"))
        assertThat(v2Repo.enabledPackages.first())
            .containsExactlyInAnyOrder("bank.a", "custom.c", "bank.d")
    }

    @Test
    fun blankPackageNameThrows() = runTest {
        val repository = BankAppsRepository(createDataStore(backgroundScope))

        assertFailure { repository.setEnabled("   ", enabled = true) }
            .isInstanceOf<IllegalArgumentException>()
    }
}
