package io.github.glfrancodev.gastos.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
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
    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val sealed = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return VERSION_PREFIX + Base64.encodeToString(cipher.iv + sealed, Base64.NO_WRAP)
    }

    override fun decrypt(encrypted: String): String {
        if (!encrypted.startsWith(VERSION_PREFIX)) throw GeneralSecurityException("Formato desconocido")
        val bytes =
            try {
                Base64.decode(encrypted.removePrefix(VERSION_PREFIX), Base64.NO_WRAP)
            } catch (e: IllegalArgumentException) {
                throw GeneralSecurityException("Base64 inválido", e)
            }
        if (bytes.size <= IV_SIZE_BYTES) throw GeneralSecurityException("Texto cifrado demasiado corto")
        val key = existingKey() ?: throw GeneralSecurityException("La clave del Keystore ya no existe")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, bytes, 0, IV_SIZE_BYTES))
        return String(cipher.doFinal(bytes, IV_SIZE_BYTES, bytes.size - IV_SIZE_BYTES), Charsets.UTF_8)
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
    }
}
