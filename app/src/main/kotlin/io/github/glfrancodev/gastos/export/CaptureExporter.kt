package io.github.glfrancodev.gastos.export

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileNames
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.processing.ocr.OcrDecision
import io.github.glfrancodev.gastos.processing.ocr.OcrEngine
import io.github.glfrancodev.gastos.processing.ocr.OcrPolicy
import io.github.glfrancodev.gastos.processing.ocr.OcrResult
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * - Vive en `cacheDir/exports/` ([directoryIn]). No se borra al volver de compartir (Drive y otras apps
 *   suben la URI segundos después): [clearTemporaries] con un plazo lo limpia al arrancar la app y al
 *   entrar a la pantalla, y una exportación nueva reemplaza las anteriores.
 * - [export], [delete] y [clearTemporaries] se serializan con un [Mutex]: no se pisan entre sí.
 * - Si un archivo referenciado no existe (o no se puede abrir), se omite sin romper la exportación y
 *   queda anotado en `missingFiles` de esa captura dentro del JSON.
 * - Si se provee [ocrEngine], para las capturas con imagen que todavía no tienen `screenText` ni
 *   `ocrText` (ver [OcrPolicy]), corre el OCR local en el celular y escribe el resultado en
 *   `captures.json` (necesario para el arnés de evaluación antes de cargar la API key); si el OCR
 *   falla en una imagen, no rompe la exportación y deja `ocrText` en `null`.
 * - Corre en [ioDispatcher] y es cancelable; si falla o se cancela, borra el zip parcial.
 */
class CaptureExporter(
    private val fileStore: FileStore,
    private val exportDirectory: File,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val ocrEngine: OcrEngine? = null
) {
    private val lock = Mutex()

    /**
     * Exporta [captures] a un zip nuevo (borra antes los zips anteriores).
     * @throws IOException si no se puede crear la carpeta o escribir el zip.
     */
    suspend fun export(captures: List<Capture>): ExportResult =
        withContext(ioDispatcher) { lock.withLock { exportLocked(captures) } }

    private suspend fun exportLocked(captures: List<Capture>): ExportResult {
        deleteTemporaries(olderThan = null)
        if (!exportDirectory.isDirectory && !exportDirectory.mkdirs() && !exportDirectory.isDirectory) {
            throw IOException("Cannot create export directory")
        }
        // Un solo instante (a ms) para `exportedAt`, `exportedAtLocal` y el nombre del zip.
        val now = clock.instant().truncatedTo(ChronoUnit.MILLIS)
        val zipFile = File(exportDirectory, "gastos-capturas-${ZipNameFormatter.format(now.atZone(Capture.ZONE))}.zip")
        var completed = false
        return try {
            val missing =
                ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zip ->
                    writeZip(zip, captures, now)
                }
            completed = true
            ExportResult(zipFile, captures.size, missing)
        } finally {
            if (!completed) zipFile.delete()
        }
    }

    /**
     * Limpia la carpeta de exportación. Con [olderThan] borra solo lo que se modificó hace más que ese
     * plazo (según el reloj); con `null`, todo.
     */
    suspend fun clearTemporaries(olderThan: Duration? = null) {
        withContext(ioDispatcher) { lock.withLock { deleteTemporaries(olderThan) } }
    }

    /** Borra [zip] si está en la carpeta de exportación (por ejemplo, al abandonar la pantalla). */
    suspend fun delete(zip: File) {
        withContext(ioDispatcher) {
            lock.withLock { if (zip.parentFile == exportDirectory) zip.delete() }
        }
    }

    private fun deleteTemporaries(olderThan: Duration?) {
        val cutoff = olderThan?.let { clock.millis() - it.toMillis() }
        exportDirectory.listFiles()?.forEach {
            if (cutoff == null ||
                it.lastModified() < cutoff
            ) {
                it.deleteRecursively()
            }
        }
    }

    /** Escribe todo el zip y devuelve la cantidad de archivos omitidos por no existir. */
    private suspend fun writeZip(zip: ZipOutputStream, captures: List<Capture>, exportedAt: Instant): Int {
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
            val exportedCapture = resolveOcrForExport(capture, screenshotPresent = "screenshot" !in missing)
            rows.put(exportedCapture.toJson(missing))
        }
        val root =
            JSONObject()
                .put("formatVersion", FORMAT_VERSION)
                .put("exportedAt", exportedAt.toEpochMilli())
                .put(
                    "exportedAtLocal",
                    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(exportedAt.atZone(Capture.ZONE))
                )
                .put("captureCount", captures.size)
                .put("captures", rows)
        zip.putNextEntry(ZipEntry(JSON_ENTRY))
        zip.write(root.toString(JSON_INDENT).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        return missingTotal
    }

    private suspend fun resolveOcrForExport(capture: Capture, screenshotPresent: Boolean): Capture {
        val engine = ocrEngine
        val decision = if (engine != null && screenshotPresent) OcrPolicy.evaluate(capture) else null
        if (engine == null || decision !is OcrDecision.Run) return capture
        val imageFile = fileStore.resolve(FileKind.SCREENSHOT, decision.screenshotFile)
        return when (val result = engine.recognize(imageFile)) {
            is OcrResult.Success -> capture.copy(ocrText = result.text.trim())
            is OcrResult.Failure -> capture
        }
    }

    /** @return `true` si el archivo quedó en el zip (o ya estaba); `false` si no hay nombre o falta. */
    private suspend fun addFile(
        zip: ZipOutputStream,
        addedEntries: MutableSet<String>,
        kind: FileKind,
        folder: String,
        name: String?
    ): Boolean {
        if (name == null) return false
        val entryName = "$folder/$name"
        val input = if (entryName in addedEntries) null else openOrNull(kind, name)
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

        /** Plazo de la limpieza automática: da tiempo a Drive o WhatsApp a subir la URI compartida. */
        val CLEANUP_AGE: Duration = Duration.ofHours(1)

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
