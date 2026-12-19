package io.github.glfrancodev.gastos.settings

import java.security.GeneralSecurityException

/**
 * Cifra y descifra textos cortos (la API key de OpenAI) para guardarlos en el celular.
 *
 * Es una interfaz para poder probar el repositorio de la key sin `AndroidKeyStore`, que Robolectric no
 * tiene: la implementación real es [AndroidKeystoreKeyCipher] y los tests usan una falsa.
 * El texto cifrado es un `String` listo para guardar en DataStore; su formato es asunto de cada
 * implementación.
 */
interface KeyCipher {
    /** @throws GeneralSecurityException si no se puede cifrar (por ejemplo, el Keystore falla). */
    fun encrypt(plaintext: String): String

    /**
     * @throws GeneralSecurityException si el texto está corrupto o la clave que lo cifró ya no existe
     * (por ejemplo, tras restaurar datos o reinstalar). El llamador lo trata como "sin key".
     */
    fun decrypt(encrypted: String): String
}
