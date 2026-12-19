package io.github.glfrancodev.gastos.settings

import java.security.GeneralSecurityException

/** [KeyCipher] falso: "cifra" invirtiendo el texto con un prefijo, y puede simular una clave perdida. */
class FakeKeyCipher : KeyCipher {
    /** Si es `true`, [decrypt] falla como cuando la clave del Keystore ya no existe. */
    var keyLost = false

    /** Si es `true`, [encrypt] falla. */
    var encryptFails = false

    /** Si no es `null`, [encrypt] lo lanza (simula `ProviderException`, `IOException`... sin envolver). */
    var encryptThrows: Throwable? = null

    /** Si no es `null`, [decrypt] lo lanza. */
    var decryptThrows: Throwable? = null

    override fun encrypt(plaintext: String): String {
        encryptThrows?.let { throw it }
        if (encryptFails) throw GeneralSecurityException("falla simulada")
        return "fake:" + plaintext.reversed()
    }

    override fun decrypt(encrypted: String): String {
        decryptThrows?.let { throw it }
        if (keyLost || !encrypted.startsWith("fake:")) throw GeneralSecurityException("clave perdida")
        return encrypted.removePrefix("fake:").reversed()
    }
}
