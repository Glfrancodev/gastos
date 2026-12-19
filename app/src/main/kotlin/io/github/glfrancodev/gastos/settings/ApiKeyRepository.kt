package io.github.glfrancodev.gastos.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Lo único que la UI sabe de la API key: si hay una cargada y sus últimos 4 caracteres para
 * reconocerla. La key completa nunca sale de [ApiKeyRepository.apiKey].
 */
data class ApiKeyStatus(val loaded: Boolean, val lastFour: String? = null) {
    companion object {
        val NONE = ApiKeyStatus(loaded = false)
    }
}

/**
 * Guarda la API key de OpenAI cifrada con [KeyCipher] en el DataStore de ajustes (D5: la key vive en
 * el celular hasta E4). El DataStore está dentro de `files/`, que las reglas de respaldo excluyen.
 *
 * - Nunca escribe la key en logs ni en mensajes de error.
 * - Si el descifrado falla (clave del Keystore perdida, dato corrupto), se trata como "sin key": no
 *   hay crash y la pantalla pide cargarla de nuevo.
 */
class ApiKeyRepository(
    private val dataStore: DataStore<Preferences>,
    private val cipher: KeyCipher,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val encryptedKey: Flow<String?> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { prefs -> prefs[KEY_ENCRYPTED_API_KEY] }
            .distinctUntilChanged()

    /** Estado de la key para mostrar; se recalcula si cambia lo guardado. */
    val status: Flow<ApiKeyStatus> =
        encryptedKey
            .map { encrypted -> decryptOrNull(encrypted)?.let { ApiKeyStatus(true, it.takeLast(LAST_CHARS)) } }
            .map { it ?: ApiKeyStatus.NONE }
            .flowOn(dispatcher)

    /** La API key en claro, o `null` si no hay o no se puede descifrar. Es el `apiKeyProvider` del cliente. */
    suspend fun apiKey(): String? = withContext(dispatcher) { decryptOrNull(encryptedKey.first()) }

    /**
     * Guarda [rawKey] (sin espacios en los bordes) cifrada.
     *
     * @return `false` si la key está vacía, no se pudo cifrar o no se pudo escribir; en ese caso no
     * cambia lo guardado.
     */
    suspend fun save(rawKey: String): Boolean {
        val key = rawKey.trim()
        if (key.isEmpty()) return false
        val encrypted = withContext(dispatcher) { encryptOrNull(key) } ?: return false
        return try {
            dataStore.edit { prefs -> prefs[KEY_ENCRYPTED_API_KEY] = encrypted }
            true
        } catch (_: IOException) {
            false
        }
    }

    /** Borra la key guardada. @return `false` si no se pudo escribir. */
    suspend fun clear(): Boolean = try {
        dataStore.edit { prefs -> prefs.remove(KEY_ENCRYPTED_API_KEY) }
        true
    } catch (_: IOException) {
        false
    }

    // El contrato de KeyCipher es GeneralSecurityException, pero un proveedor del sistema puede lanzar
    // otras RuntimeException: la key nunca debe tumbar la app ni el worker.
    @Suppress("TooGenericExceptionCaught")
    private fun encryptOrNull(key: String): String? = try {
        cipher.encrypt(key)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    @Suppress("TooGenericExceptionCaught") // Ver encryptOrNull.
    private fun decryptOrNull(encrypted: String?): String? {
        if (encrypted == null) return null
        return try {
            cipher.decrypt(encrypted).takeIf { it.isNotBlank() }
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    companion object {
        internal val KEY_ENCRYPTED_API_KEY = stringPreferencesKey("openai_api_key_encrypted")
        private const val LAST_CHARS = 4

        /** Repositorio real, con la clave en `AndroidKeyStore`. */
        fun from(context: Context): ApiKeyRepository =
            ApiKeyRepository(context.applicationContext.settingsDataStore, AndroidKeystoreKeyCipher())
    }
}
