package io.github.glfrancodev.gastos.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * [KeyCipher] con AES-256-GCM y una clave que vive en `AndroidKeyStore` (no sale del hardware o del
 * proceso seguro del sistema), sin autenticación de usuario. No usa `androidx.security:security-crypto`
 * porque está deprecado.
 *
 * Formato del texto cifrado: `v1:` + Base64 (sin saltos) de `IV (12 bytes) || ciphertext || tag GCM`.
 * Cada cifrado usa un IV nuevo que genera el Keystore (`setRandomizedEncryptionRequired`).
 * La clave se crea sola la primera vez que se cifra. Si la clave ya no existe (datos restaurados en otro
 * celular, reinstalación), [decrypt] falla con [GeneralSecurityException] y el repositorio lo trata como
 * "sin key".
 *
 * Esta clase no se prueba en Robolectric (no hay Keystore): va a `docs/PRUEBAS-MANUALES.md`.
 */
class AndroidKeystoreKeyCipher(private val alias: String = DEFAULT_ALIAS) : KeyCipher {
    override fun encrypt(plaintext: String): String = guarded {
        try {
            seal(getOrCreateKey(), plaintext)
        } catch (_: UnrecoverableKeyException) {
            seal(recreateKey(), plaintext)
        } catch (_: InvalidKeyException) {
            // Incluye KeyPermanentlyInvalidatedException: la clave ya no sirve, se crea de nuevo.
            seal(recreateKey(), plaintext)
        } catch (_: ProviderException) {
            seal(recreateKey(), plaintext)
        }
    }

    override fun decrypt(encrypted: String): String = guarded {
        val bytes = SealedFormat.parse(encrypted)
        val key = existingKey() ?: throw GeneralSecurityException("La clave del Keystore ya no existe")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, bytes, 0, IV_SIZE_BYTES))
        String(cipher.doFinal(bytes, IV_SIZE_BYTES, bytes.size - IV_SIZE_BYTES), Charsets.UTF_8)
    }

    private fun seal(key: SecretKey, plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val sealed = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        if (iv?.size != IV_SIZE_BYTES) throw GeneralSecurityException("IV inesperado")
        return SealedFormat.format(iv, sealed)
    }

    private fun recreateKey(): SecretKey {
        keyStore().deleteEntry(alias)
        return createKey()
    }

    /**
     * Keystore2/KeyMint (Samsung, MediaTek) lanza `ProviderException`, `IOException` y a veces
     * `IllegalStateException`/`IllegalArgumentException` en vez de `GeneralSecurityException`. Todo se
     * relanza como [GeneralSecurityException] con un mensaje fijo (sin datos de la key) para respetar el
     * contrato de [KeyCipher].
     */
    // Es justamente el punto donde se unifican las excepciones del proveedor.
    @Suppress("TooGenericExceptionCaught", "ThrowsCount")
    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (_: GeneralSecurityException) {
        throw GeneralSecurityException(KEYSTORE_FAILURE)
    } catch (_: IOException) {
        throw GeneralSecurityException(KEYSTORE_FAILURE)
    } catch (_: RuntimeException) {
        throw GeneralSecurityException(KEYSTORE_FAILURE)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? = keyStore().getKey(alias, null) as? SecretKey

    private fun getOrCreateKey(): SecretKey = existingKey() ?: createKey()

    private fun createKey(): SecretKey {
        val spec =
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setUserAuthenticationRequired(false)
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    companion object {
        const val DEFAULT_ALIAS = "gastos_openai_api_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VERSION_PREFIX = "v1:"
        private const val KEY_SIZE_BITS = 256
        private const val TAG_SIZE_BITS = 128
        private const val IV_SIZE_BYTES = 12
        private const val TAG_SIZE_BYTES = 16
        private const val KEYSTORE_FAILURE = "Falla del Keystore"
    }

    /** Formato `v1:` + Base64 de `IV || ciphertext || tag`; la validación no necesita el Keystore. */
    internal object SealedFormat {
        private const val MIN_SIZE_BYTES = IV_SIZE_BYTES + TAG_SIZE_BYTES

        fun format(iv: ByteArray, sealed: ByteArray): String =
            VERSION_PREFIX + Base64.encodeToString(iv + sealed, Base64.NO_WRAP)

        /** @return `IV || ciphertext || tag` ya decodificado. */
        fun parse(encrypted: String): ByteArray {
            val problem: String?
            var bytes = ByteArray(0)
            if (!encrypted.startsWith(VERSION_PREFIX)) {
                problem = "Formato desconocido"
            } else {
                val decoded = decodeOrNull(encrypted.removePrefix(VERSION_PREFIX))
                problem =
                    when {
                        decoded == null -> "Base64 inválido"
                        decoded.size < MIN_SIZE_BYTES -> "Texto cifrado demasiado corto"
                        else -> null
                    }
                if (decoded != null) bytes = decoded
            }
            if (problem != null) throw GeneralSecurityException(problem)
            return bytes
        }

        private fun decodeOrNull(text: String): ByteArray? = try {
            Base64.decode(text, Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
