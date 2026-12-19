package io.github.glfrancodev.gastos.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Compartir el zip exportado con `FileProvider` (sin permisos de almacenamiento). */
object ExportSharing {
    const val ZIP_MIME_TYPE = "application/zip"

    /** Autoridad del `FileProvider` declarado en el manifest (sigue al `applicationId` de cada variante). */
    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    /**
     * URI `content://` de [zip].
     * @throws IllegalArgumentException si [zip] no está dentro de `cacheDir/exports/`.
     */
    fun uriFor(context: Context, zip: File): Uri = FileProvider.getUriForFile(context, authority(context), zip)

    /** Chooser de `ACTION_SEND` con el zip y permiso de lectura temporal para quien lo reciba. */
    fun createShareIntent(context: Context, zip: File, chooserTitle: CharSequence): Intent {
        val uri = uriFor(context, zip)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType(ZIP_MIME_TYPE)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(zip.name, uri)
        return Intent.createChooser(send, chooserTitle)
    }
}
