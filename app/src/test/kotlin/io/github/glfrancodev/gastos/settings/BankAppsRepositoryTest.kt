package io.github.glfrancodev.gastos.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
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
        file: File = File(tempFolder.root, "settings.preferences_pb")
    ): DataStore<Preferences> = createSettingsDataStore(scope = scope, produceFile = { file })

    @Test
    fun startsWithKnownBanksPreMarked() = runTest {
        val repository = BankAppsRepository(createDataStore(backgroundScope))

        assertThat(repository.enabledPackages.first()).isEqualTo(KnownBankApps.packages)
        assertThat(repository.currentEnabledPackages()).isEqualTo(KnownBankApps.packages)
    }

    @Test
    fun disablingAndReEnablingKnownBankPersists() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val repository = BankAppsRepository(dataStore)
        val yape = "com.bcp.bo.wallet"

        repository.setEnabled(yape, enabled = false)
        val afterDisable = repository.currentEnabledPackages()
        assertThat(afterDisable).doesNotContain(yape)
        assertThat(BankAppDetector.detectBankAppId(yape, afterDisable)).isNull()

        repository.setEnabled(yape, enabled = true)
        val afterReEnable = repository.currentEnabledPackages()
        assertThat(afterReEnable).contains(yape)
        assertThat(BankAppDetector.detectBankAppId(yape, afterReEnable)).isEqualTo(yape)
    }

    @Test
    fun enablingAndDisablingCustomAppPersists() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val repository = BankAppsRepository(dataStore)
        val custom = "com.bisa.ebisaplus"

        repository.setEnabled(custom, enabled = true)
        val afterEnable = repository.currentEnabledPackages()
        assertThat(afterEnable).contains(custom)
        assertThat(BankAppDetector.detectBankAppId(custom, afterEnable)).isEqualTo(custom)

        repository.setEnabled(custom, enabled = false)
        val afterDisable = repository.currentEnabledPackages()
        assertThat(afterDisable).doesNotContain(custom)
        assertThat(BankAppDetector.detectBankAppId(custom, afterDisable)).isNull()
    }

    @Test
    fun enablingAlreadyDefaultKnownBank_doesNotWriteToAdded() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val repository = BankAppsRepository(dataStore)

        repository.setEnabled("com.bancosol.altoke", enabled = true)

        val prefs = dataStore.data.first()
        assertThat(prefs[BankAppsRepository.KEY_ADDED_PACKAGES].orEmpty()).isEmpty()
        assertThat(prefs[BankAppsRepository.KEY_REMOVED_PACKAGES].orEmpty()).isEmpty()
        assertThat(repository.currentEnabledPackages()).isEqualTo(KnownBankApps.packages)
    }

    @Test
    fun disablingNeverMarkedCustomApp_changesNothing() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val repository = BankAppsRepository(dataStore)

        repository.setEnabled("com.whatsapp", enabled = false)

        val prefs = dataStore.data.first()
        assertThat(prefs[BankAppsRepository.KEY_ADDED_PACKAGES].orEmpty()).isEmpty()
        assertThat(prefs[BankAppsRepository.KEY_REMOVED_PACKAGES].orEmpty()).isEmpty()
        assertThat(repository.currentEnabledPackages()).isEqualTo(KnownBankApps.packages)
    }

    @Test
    fun setEnabled_trimsPackageName() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val repository = BankAppsRepository(dataStore)

        repository.setEnabled("  com.bisa.ebisaplus  ", enabled = true)

        val prefs = dataStore.data.first()
        assertThat(prefs[BankAppsRepository.KEY_ADDED_PACKAGES].orEmpty())
            .containsExactlyInAnyOrder("com.bisa.ebisaplus")
        assertThat(repository.currentEnabledPackages()).contains("com.bisa.ebisaplus")
    }

    @Test
    fun disablingKnownBankPreviouslyInAdded_movesItToRemovedOnly() = runTest {
        val dataStore = createDataStore(backgroundScope)
        // En v1 "bank.future" no era conocida y el usuario la agregó a mano (quedó en `added`).
        val v1Repo = BankAppsRepository(dataStore, knownPackages = setOf("bank.a"))
        v1Repo.setEnabled("bank.future", enabled = true)
        assertThat(dataStore.data.first()[BankAppsRepository.KEY_ADDED_PACKAGES].orEmpty())
            .containsExactlyInAnyOrder("bank.future")

        // En v2 "bank.future" pasa a ser conocida y el usuario la desmarca: sale de `added` y
        // queda solo en `removed`.
        val v2Repo = BankAppsRepository(dataStore, knownPackages = setOf("bank.a", "bank.future"))
        v2Repo.setEnabled("bank.future", enabled = false)

        val prefs = dataStore.data.first()
        assertThat(prefs[BankAppsRepository.KEY_ADDED_PACKAGES].orEmpty()).isEmpty()
        assertThat(prefs[BankAppsRepository.KEY_REMOVED_PACKAGES].orEmpty())
            .containsExactlyInAnyOrder("bank.future")
        assertThat(v2Repo.currentEnabledPackages()).containsExactlyInAnyOrder("bank.a")
    }

    @Test
    fun corruptedDataStoreFile_recoversToKnownBankDefaults() = runTest {
        val corruptFile = File(tempFolder.root, "corrupt.preferences_pb")
        corruptFile.writeBytes(byteArrayOf(0x00, 0xFF.toByte(), 0x42, 0x13, 0x37, 0x7F))

        val repository = BankAppsRepository(createDataStore(backgroundScope, corruptFile))

        assertThat(repository.currentEnabledPackages()).isEqualTo(KnownBankApps.packages)
    }

    @Test
    fun resetToDefaultsRestoresKnownBanksAndDropsOverrides() = runTest {
        val repository = BankAppsRepository(createDataStore(backgroundScope))
        repository.setEnabled("com.bcp.bo.wallet", enabled = false)
        repository.setEnabled("com.custom.wallet", enabled = true)

        repository.resetToDefaults()

        assertThat(repository.currentEnabledPackages()).isEqualTo(KnownBankApps.packages)
    }

    @Test
    fun newKnownBankInFutureVersionIsPickedUpWithoutLosingExistingOverrides() = runTest {
        val dataStore = createDataStore(backgroundScope)
        val v1Repo = BankAppsRepository(dataStore, knownPackages = setOf("bank.a", "bank.b"))
        v1Repo.setEnabled("bank.b", enabled = false)
        v1Repo.setEnabled("custom.c", enabled = true)

        val v2Repo = BankAppsRepository(dataStore, knownPackages = setOf("bank.a", "bank.b", "bank.d"))
        assertThat(v2Repo.currentEnabledPackages())
            .containsExactlyInAnyOrder("bank.a", "custom.c", "bank.d")
    }

    @Test
    fun blankPackageNameThrows() = runTest {
        val repository = BankAppsRepository(createDataStore(backgroundScope))

        assertFailure { repository.setEnabled("   ", enabled = true) }
            .isInstanceOf<IllegalArgumentException>()
    }
}
