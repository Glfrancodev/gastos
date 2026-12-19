package io.github.glfrancodev.gastos.settings

import androidx.datastore.preferences.core.edit
import assertk.assertThat
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApiKeyRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val cipher = FakeKeyCipher()

    private fun TestScopeHolder.repo() = ApiKeyRepository(dataStore, cipher, Dispatchers.Unconfined)

    private class TestScopeHolder(
        val dataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    )

    private fun kotlinx.coroutines.test.TestScope.holder(name: String = "keys.preferences_pb") =
        TestScopeHolder(createSettingsDataStore(backgroundScope) { File(tempFolder.root, name) })

    @Test
    fun `without a saved key there is no key`() = runTest {
        val repo = holder().repo()

        assertThat(repo.apiKey()).isNull()
        assertThat(repo.status.first()).isEqualTo(ApiKeyStatus.NONE)
    }

    @Test
    fun `saves and reads the key, trimmed, and stores it encrypted`() = runTest {
        val h = holder()
        val repo = h.repo()

        assertThat(repo.save("  sk-test-abcd1234  ")).isTrue()

        assertThat(repo.apiKey()).isEqualTo("sk-test-abcd1234")
        val stored = h.dataStore.data.first()[ApiKeyRepository.KEY_ENCRYPTED_API_KEY]
        assertThat(stored).isNotNull()
        assertThat(stored!!).doesNotContain("sk-test-abcd1234")
    }

    @Test
    fun `status shows only the last four characters`() = runTest {
        val repo = holder().repo()
        repo.save("sk-test-secretwxyz")

        val status = repo.status.first()

        assertThat(status).isEqualTo(ApiKeyStatus(loaded = true, lastFour = "wxyz"))
        assertThat(status.toString()).doesNotContain("secret")
    }

    @Test
    fun `clear removes the key`() = runTest {
        val repo = holder().repo()
        repo.save("sk-test-abcd")

        repo.clear()

        assertThat(repo.apiKey()).isNull()
        assertThat(repo.status.first().loaded).isFalse()
    }

    @Test
    fun `lost keystore key is treated as no key without crashing`() = runTest {
        val repo = holder().repo()
        repo.save("sk-test-abcd")
        cipher.keyLost = true

        assertThat(repo.apiKey()).isNull()
        assertThat(repo.status.first()).isEqualTo(ApiKeyStatus.NONE)

        // Se puede cargar una nueva cuando el cifrador vuelve a andar.
        cipher.keyLost = false
        assertThat(repo.save("sk-test-new1")).isTrue()
        assertThat(repo.apiKey()).isEqualTo("sk-test-new1")
    }

    @Test
    fun `corrupt stored value is treated as no key`() = runTest {
        val h = holder()
        h.dataStore.edit { it[ApiKeyRepository.KEY_ENCRYPTED_API_KEY] = "basura" }

        assertThat(h.repo().apiKey()).isNull()
    }

    @Test
    fun `blank key is not saved and encrypt failure keeps the previous key`() = runTest {
        val repo = holder().repo()
        repo.save("sk-test-abcd")

        assertThat(repo.save("   ")).isFalse()
        cipher.encryptFails = true
        assertThat(repo.save("sk-test-other")).isFalse()

        cipher.encryptFails = false
        assertThat(repo.apiKey()).isEqualTo("sk-test-abcd")
    }

    @Test
    fun `unexpected provider exceptions never escape the cipher`() = runTest {
        val repo = holder().repo()
        repo.save("sk-test-abcd")

        cipher.decryptThrows = java.security.ProviderException("keymint")
        assertThat(repo.apiKey()).isNull()
        assertThat(repo.status.first()).isEqualTo(ApiKeyStatus.NONE)

        cipher.decryptThrows = IllegalStateException("provider")
        assertThat(repo.apiKey()).isNull()

        cipher.decryptThrows = null
        cipher.encryptThrows = java.security.ProviderException("keymint")
        assertThat(repo.save("sk-test-other")).isFalse()
        cipher.encryptThrows = IllegalArgumentException("provider")
        assertThat(repo.save("sk-test-other")).isFalse()

        cipher.encryptThrows = null
        assertThat(repo.apiKey()).isEqualTo("sk-test-abcd")
    }

    private class FailingEditDataStore(
        private val delegate: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>
    ) : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
        var failEdits = false
        override val data = delegate.data

        override suspend fun updateData(
            transform: suspend (t: androidx.datastore.preferences.core.Preferences) ->
            androidx.datastore.preferences.core.Preferences
        ): androidx.datastore.preferences.core.Preferences {
            if (failEdits) throw java.io.IOException("disco lleno")
            return delegate.updateData(transform)
        }
    }

    @Test
    fun `save and clear return false when the DataStore cannot write`() = runTest {
        val failing = FailingEditDataStore(holder().dataStore)
        val repo = ApiKeyRepository(failing, cipher, Dispatchers.Unconfined)
        assertThat(repo.save("sk-test-abcd")).isTrue()

        failing.failEdits = true

        assertThat(repo.save("sk-test-other")).isFalse()
        assertThat(repo.clear()).isFalse()
        failing.failEdits = false
        assertThat(repo.apiKey()).isEqualTo("sk-test-abcd")
        assertThat(repo.clear()).isTrue()
    }
}
