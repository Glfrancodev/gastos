package io.github.glfrancodev.gastos.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.GastosApp
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportSharingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun clearFileProviderCache() {
        // FileProvider guarda las rutas por autoridad en un mapa estático: entre tests de Robolectric
        // quedaría apuntando al directorio temporal del test anterior.
        val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        (cache.get(null) as MutableMap<*, *>).clear()
    }

    private fun zipInExports(): File {
        // La limpieza de arranque de GastosApp corre en segundo plano: se espera antes de crear el zip.
        runBlocking { (context as GastosApp).startupCleanup?.join() }
        val dir = CaptureExporter.directoryIn(context.cacheDir).apply { mkdirs() }
        return File(dir, "prueba.zip").apply { writeText("contenido de prueba") }
    }

    @Test
    fun providerResolvesTheZipUriAndServesItsBytes() {
        val zip = zipInExports()

        val uri = ExportSharing.uriFor(context, zip)

        assertThat(uri.scheme).isEqualTo("content")
        assertThat(uri.authority).isEqualTo("${context.packageName}.fileprovider")
        assertThat(context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) })
            .isEqualTo("contenido de prueba")
    }

    @Test
    fun providerRefusesFilesOutsideTheExportsFolder() {
        val outside = File(context.filesDir, "captures/secreto.png").apply {
            parentFile!!.mkdirs()
            writeText("x")
        }
        val sameCacheOtherFolder = File(context.cacheDir, "otro.zip").apply { writeText("x") }

        assertThrows(IllegalArgumentException::class.java) { ExportSharing.uriFor(context, outside) }
        assertThrows(IllegalArgumentException::class.java) { ExportSharing.uriFor(context, sameCacheOtherFolder) }
    }

    @Test
    fun shareIntentIsAChooserForAZipWithReadGrant() {
        val zip = zipInExports()

        val chooser = ExportSharing.createShareIntent(context, zip, "Compartir")

        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        val send = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertThat(send).isNotNull()
        send!!
        assertThat(send.action).isEqualTo(Intent.ACTION_SEND)
        assertThat(send.type).isEqualTo("application/zip")
        assertThat(
            send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
        ).isEqualTo(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val stream = send.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
        assertThat(stream).isEqualTo(ExportSharing.uriFor(context, zip))
        val clip: ClipData? = send.clipData
        assertThat(clip != null && clip.itemCount == 1 && clip.getItemAt(0).uri == stream).isTrue()
    }
}
