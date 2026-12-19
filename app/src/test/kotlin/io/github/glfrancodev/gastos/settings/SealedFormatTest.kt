package io.github.glfrancodev.gastos.settings

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import java.security.GeneralSecurityException
import org.junit.Test
import org.junit.runner.RunWith

/** La validación del formato `v1:` no necesita Keystore; el cifrado real va a `docs/PRUEBAS-MANUALES.md`. */
@RunWith(AndroidJUnit4::class)
class SealedFormatTest {
    private fun encoded(size: Int) = "v1:" + Base64.encodeToString(ByteArray(size) { 1 }, Base64.NO_WRAP)

    private fun parseFails(text: String) {
        assertFailure { AndroidKeystoreKeyCipher.SealedFormat.parse(text) }
            .isInstanceOf(GeneralSecurityException::class)
    }

    @Test
    fun `rejects an unknown prefix`() = parseFails("v2:" + Base64.encodeToString(ByteArray(40), Base64.NO_WRAP))

    @Test
    fun `rejects invalid Base64`() = parseFails("v1:%%%no es base64%%%")

    @Test
    fun `rejects anything shorter than IV plus GCM tag`() {
        parseFails(encoded(0))
        parseFails(encoded(12))
        parseFails(encoded(27))
    }

    @Test
    fun `accepts the minimum size and round-trips the format`() {
        val iv = ByteArray(12) { it.toByte() }
        val sealed = ByteArray(16) { (it + 50).toByte() }

        val text = AndroidKeystoreKeyCipher.SealedFormat.format(iv, sealed)

        assertThat(AndroidKeystoreKeyCipher.SealedFormat.parse(text).toList()).isEqualTo((iv + sealed).toList())
    }
}
