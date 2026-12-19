package io.github.glfrancodev.gastos.export

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileNames
import io.github.glfrancodev.gastos.data.FileStore
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.time.Clock
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Resultado de [CaptureExporter.export]: el zip listo para compartir y cuántos archivos faltaron. */
data class ExportResult(val file: File, val captureCount: Int, val missingFileCount: Int)

/**
 * Arma el zip de "Exportar capturas" (F3, para el autor): las filas de `captures` como
 * `captures.json` más las imágenes (`screenshots/`) y los audios (`audio/`) que referencian. **No**
 * incluye la base `.db` (evita los problemas del WAL) ni las preferencias ni la API key.
 *
 * - El zip se escribe en streaming (`ZipOutputStream` sobre un `FileOutputStream`, copiando por
 *   buffer): ni un archivo ni el zip entero pasan por la memoria.
 * - Vive en `cacheDir/exports/` ([directoryIn]); el llamador lo borra con [clearTemporaries] al volver
 *   de compartir y [io.github.glfrancodev.gastos.GastosApp] al arrancar.
 * - Si un archivo referenciado no existe (o no se puede abrir), se omite sin romper la exportación y
 *   queda anotado en `missingFiles` de esa captura dentro del JSON.
 * - Corre en [ioDispatcher] y es cancelable; si falla o se cancela, borra el zip parcial.
 */
class CaptureExporter(
    private val fileStore: FileStore,
    private val exportDirectory: File,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    /**
     * Exporta [captures] a un zip nuevo (borra antes los zips anteriores).
     * @throws IOException si no se puede crear la carpeta o escribir el zip.
     */
    suspend fun export(captures: List<Capture>): ExportResult = withContext(ioDispatcher) {
        deleteTemporaries()
        if (!exportDirectory.isDirectory && !exportDirectory.mkdirs() && !exportDirectory.isDirectory) {
            throw IOException("Cannot create export directory")
        }
        val now = clock.instant()
        val zipFile = File(exportDirectory, "gastos-capturas-${ZipNameFormatter.format(now.atZone(Capture.ZONE))}.zip")
        var completed = false
        try {
            val missing =
                ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zip ->
                    writeZip(zip, captures, now.toEpochMilli())
                }
            completed = true
            ExportResult(zipFile, captures.size, missing)
        } finally {
            if (!completed) zipFile.delete()
        }
    }

    /** Borra todo lo que haya en la carpeta de exportación (zips de exportaciones anteriores o a medias). */
    suspend fun clearTemporaries() {
        withContext(ioDispatcher) { deleteTemporaries() }
    }

    private fun deleteTemporaries() {
        exportDirectory.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** Escribe todo el zip y devuelve la cantidad de archivos omitidos por no existir. */
    private suspend fun writeZip(zip: ZipOutputStream, captures: List<Capture>, exportedAtMs: Long): Int {
        val addedEntries = mutableSetOf<String>()
        var missingTotal = 0
        val rows = JSONArray()
        for (capture in captures) {
            currentCoroutineContext().ensureActive()
            val missing = mutableListOf<String>()
            if (!addFile(zip, addedEntries, FileKind.SCREENSHOT, SCREENSHOTS_DIR, capture.screenshotFile)) {
                if (capture.screenshotFile != null) missing += "screenshot"
            }
            if (!addFile(zip, addedEntries, FileKind.AUDIO, AUDIO_DIR, capture.audioFile)) {
                if (capture.audioFile != null) missing += "audio"
            }
            missingTotal += missing.size
            rows.put(capture.toJson(missing))
        }
        val root =
            JSONObject()
                .put("formatVersion", FORMAT_VERSION)
                .put("exportedAt", exportedAtMs)
                .put(
                    "exportedAtLocal",
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(clock.instant().atZone(Capture.ZONE))
                )
                .put("captureCount", captures.size)
                .put("captures", rows)
        zip.putNextEntry(ZipEntry(JSON_ENTRY))
        zip.write(root.toString(JSON_INDENT).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        return missingTotal
    }

    /** @return `true` si el archivo quedó en el zip (o ya estaba); `false` si no hay nombre o falta. */
    private suspend fun addFile(
        zip: ZipOutputStream,
        addedEntries: MutableSet<String>,
        kind: FileKind,
        folder: String,
        name: String?
    ): Boolean {
        val entryName = "$folder/$name"
        val input = if (name == null || entryName in addedEntries) null else openOrNull(kind, name)
        if (input != null) {
            input.use { copyEntry(zip, entryName, it) }
            addedEntries += entryName
        }
        return input != null || entryName in addedEntries
    }

    /** Abre el archivo, o `null` si el nombre no es válido, no existe o no se puede abrir. */
    private fun openOrNull(kind: FileKind, name: String): FileInputStream? {
        if (!FileNames.isValid(name)) return null
        val file = fileStore.resolve(kind, name)
        return try {
            if (file.isFile) FileInputStream(file) else null
        } catch (_: FileNotFoundException) {
            // Existe pero no se puede abrir (permisos) o se borró justo ahora: se anota como faltante.
            null
        }
    }

    private suspend fun copyEntry(zip: ZipOutputStream, entryName: String, input: FileInputStream) {
        zip.putNextEntry(ZipEntry(entryName))
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            zip.write(buffer, 0, read)
        }
        zip.closeEntry()
    }

    private fun Capture.toJson(missingFiles: List<String>): JSONObject = JSONObject()
        .put("id", id)
        .put("createdAt", createdAt)
        .put("createdAtLocal", DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(createdAtLocal))
        .put("sourcePackage", sourcePackage ?: JSONObject.NULL)
        .put("bankAppId", bankAppId ?: JSONObject.NULL)
        .put("screenshotFile", screenshotFile ?: JSONObject.NULL)
        .put("screenText", screenText ?: JSONObject.NULL)
        .put("audioFile", audioFile ?: JSONObject.NULL)
        .put("audioDurationMs", audioDurationMs)
        .put("ocrText", ocrText ?: JSONObject.NULL)
        .put("transcriptText", transcriptText ?: JSONObject.NULL)
        .put("status", status.name)
        .put("attempts", attempts)
        .put("lastError", lastError ?: JSONObject.NULL)
        .put("processingStartedAt", processingStartedAt ?: JSONObject.NULL)
        .put("missingFiles", JSONArray(missingFiles))

    companion object {
        /** Versión del formato de `captures.json`; sube si cambia la forma del JSON. */
        const val FORMAT_VERSION = 1
        const val JSON_ENTRY = "captures.json"
        const val SCREENSHOTS_DIR = "screenshots"
        const val AUDIO_DIR = "audio"
        private const val COPY_BUFFER_BYTES = 16 * 1024
        private const val JSON_INDENT = 2
        private val ZipNameFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** Carpeta de exportación dentro de [cacheDir]; coincide con `res/xml/file_paths.xml`. */
        fun directoryIn(cacheDir: File): File = File(cacheDir, "exports")
    }
}
