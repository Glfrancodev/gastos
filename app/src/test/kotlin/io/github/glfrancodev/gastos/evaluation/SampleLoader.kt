package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.data.FileNames
import io.github.glfrancodev.gastos.export.CaptureExporter
import java.io.File
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** Error estructural al leer `samples/`. Nunca incluye montos, destinatarios ni textos de muestras. */
class SampleLoadException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Ítem etiquetado en `expected.json`. [payee] se conserva solo en memoria y nunca se imprime. */
data class ExpectedItem(val amountCents: Long, val categoryId: String, val payee: String? = null)

/** Una muestra lista para evaluar: la captura del export, sus categorías, los ítems esperados y el audio local. */
data class EvaluationSample(
    val captureId: String,
    val capture: Capture,
    val categories: List<Category>,
    val expectedItems: List<ExpectedItem>,
    val audioFile: File?,
    val ocrError: String?
) {
    /** `true` si la muestra tenía imagen de comprobante en el export. */
    val hasScreenshot: Boolean
        get() = capture.screenshotFile != null
}

/** Conjunto de muestras cargadas desde `samples/`. */
data class LoadedSamples(val samples: List<EvaluationSample>, val unlabeledCount: Int, val totalAvailableLabeled: Int)

/**
 * Lee el set de evaluación con el formato de la sección 7 del plan:
 * - `samples/<captureId>/capture.json` (una entrada de `captures.json`, `formatVersion = 1`)
 * - `samples/<captureId>/expected.json` (`items: [{ amountCents, category, payee? }]`)
 * - archivos de audio e imagen junto a `capture.json` o en `audio/` / `screenshots/`.
 * - opcionalmente `samples/categories.json` o un arreglo `categories` dentro de `capture.json`;
 *   si no existen, usa [DefaultCategories.ALL].
 *
 * Usa `kotlinx.serialization.json` (JVM puro, sin `org.json` de Android) y preserva la distinción
 * entre `null` y `""` en `ocrText` y `transcriptText`.
 */
object SampleLoader {
    const val CAPTURE_JSON = "capture.json"
    const val EXPECTED_JSON = "expected.json"
    const val CATEGORIES_JSON = "categories.json"

    fun load(
        samplesDir: File,
        limit: Int? = null,
        defaultCategories: List<Category> = DefaultCategories.ALL
    ): LoadedSamples {
        if (!samplesDir.isDirectory) {
            throw SampleLoadException("No existe la carpeta de muestras: ${samplesDir.path}")
        }
        val baseCategories = loadGlobalCategories(samplesDir, defaultCategories)
        val subdirs = samplesDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name }
            .orEmpty()

        val labeled = mutableListOf<EvaluationSample>()
        var unlabeledCount = 0
        for (dir in subdirs) {
            val captureFile = File(dir, CAPTURE_JSON)
            val expectedFile = File(dir, EXPECTED_JSON)
            when {
                captureFile.isFile && !expectedFile.isFile -> unlabeledCount++

                !captureFile.isFile && expectedFile.isFile ->
                    throw SampleLoadException("Muestra '${dir.name}': falta $CAPTURE_JSON")

                captureFile.isFile && expectedFile.isFile ->
                    labeled += loadSample(dir, captureFile, expectedFile, baseCategories)
            }
        }
        val selected = if (limit != null) labeled.take(limit) else labeled
        return LoadedSamples(
            samples = selected,
            unlabeledCount = unlabeledCount,
            totalAvailableLabeled = labeled.size
        )
    }

    private fun loadGlobalCategories(samplesDir: File, fallback: List<Category>): List<Category> {
        val file = File(samplesDir, CATEGORIES_JSON)
        if (!file.isFile) return fallback
        val element = parseJsonFile(file, "Archivo $CATEGORIES_JSON inválido")
        val array = element as? JsonArray
            ?: throw SampleLoadException("$CATEGORIES_JSON debe ser un arreglo JSON")
        return parseCategoriesArray(array, context = CATEGORIES_JSON)
    }

    private fun loadSample(
        sampleDir: File,
        captureFile: File,
        expectedFile: File,
        baseCategories: List<Category>
    ): EvaluationSample {
        val captureId = sampleDir.name
        val captureObj = parseJsonFile(captureFile, "Muestra '$captureId': $CAPTURE_JSON inválido") as? JsonObject
            ?: throw SampleLoadException("Muestra '$captureId': $CAPTURE_JSON debe ser un objeto JSON")
        val categories = (captureObj["categories"] as? JsonArray)
            ?.let { parseCategoriesArray(it, context = "Muestra '$captureId'") }
            ?: baseCategories
        val capture = parseCapture(captureId, captureObj)
        val expectedObj = parseJsonFile(expectedFile, "Muestra '$captureId': $EXPECTED_JSON inválido") as? JsonObject
            ?: throw SampleLoadException("Muestra '$captureId': $EXPECTED_JSON debe ser un objeto JSON")
        val expectedItems = parseExpectedItems(captureId, expectedObj, categories)
        val audioFile = resolveAudioFile(sampleDir, capture.audioFile)
        return EvaluationSample(
            captureId = capture.id,
            capture = capture,
            categories = categories,
            expectedItems = expectedItems,
            audioFile = audioFile,
            ocrError = captureObj.stringOrNull("ocrError")?.takeIf { it.isNotBlank() }
        )
    }

    private fun parseCapture(folderId: String, obj: JsonObject): Capture {
        val id = obj.stringOrNull("id")?.takeIf { it.isNotBlank() } ?: folderId
        val createdAt = parseCreatedAt(id, obj)
        val status = obj.stringOrNull("status")?.let(::parseStatus) ?: CaptureStatus.PENDING
        return Capture(
            id = id,
            createdAt = createdAt,
            sourcePackage = obj.stringOrNull("sourcePackage"),
            bankAppId = obj.stringOrNull("bankAppId"),
            screenshotFile = obj.stringOrNull("screenshotFile"),
            screenText = obj.stringOrNull("screenText"),
            audioFile = obj.stringOrNull("audioFile"),
            audioDurationMs = obj.longOrNull("audioDurationMs") ?: 0L,
            ocrText = obj.stringOrNull("ocrText"),
            transcriptText = obj.stringOrNull("transcriptText"),
            status = status,
            attempts = obj.intOrNull("attempts") ?: 0,
            lastError = obj.stringOrNull("lastError"),
            processingStartedAt = obj.longOrNull("processingStartedAt")
        )
    }

    private fun parseCreatedAt(captureId: String, obj: JsonObject): Long {
        obj.longOrNull("createdAt")?.let { return it }
        val local = obj.stringOrNull("createdAtLocal")
            ?: throw SampleLoadException("Muestra '$captureId': falta createdAt en $CAPTURE_JSON")
        return try {
            OffsetDateTime.parse(local).toInstant().toEpochMilli()
        } catch (e: DateTimeParseException) {
            throw SampleLoadException("Muestra '$captureId': createdAtLocal inválido en $CAPTURE_JSON", e)
        }
    }

    private fun parseStatus(raw: String): CaptureStatus =
        CaptureStatus.entries.firstOrNull { it.name == raw } ?: CaptureStatus.PENDING

    private fun parseExpectedItems(captureId: String, obj: JsonObject, categories: List<Category>): List<ExpectedItem> {
        val items = obj["items"] as? JsonArray
            ?: failLoad("Muestra '$captureId': $EXPECTED_JSON debe traer el arreglo 'items'")
        val byName = categories.associateBy { normalizeCategoryKey(it.name) }
        val byId = categories.associateBy { normalizeCategoryKey(it.id) }
        return items.mapIndexed { index, element ->
            parseExpectedItem(captureId, index, element, byName, byId)
        }
    }

    private fun parseExpectedItem(
        captureId: String,
        index: Int,
        element: JsonElement,
        byName: Map<String, Category>,
        byId: Map<String, Category>
    ): ExpectedItem {
        val itemObj = element as? JsonObject
            ?: failLoad("Muestra '$captureId': ítem #$index de $EXPECTED_JSON no es un objeto")
        val amountCents = itemObj.longOrNull("amountCents")
            ?.takeIf { it > 0L }
            ?: failLoad("Muestra '$captureId': ítem #$index de $EXPECTED_JSON necesita amountCents > 0")
        val rawCategory = itemObj.stringOrNull("category")?.trim()?.takeIf { it.isNotEmpty() }
            ?: failLoad("Muestra '$captureId': ítem #$index de $EXPECTED_JSON necesita category")
        val key = normalizeCategoryKey(rawCategory)
        val resolved = byName[key] ?: byId[key]
            ?: failLoad("Muestra '$captureId': ítem #$index de $EXPECTED_JSON tiene una categoría desconocida")
        return ExpectedItem(
            amountCents = amountCents,
            categoryId = resolved.id,
            payee = itemObj.stringOrNull("payee")?.trim()?.ifEmpty { null }
        )
    }

    private fun parseCategoriesArray(array: JsonArray, context: String): List<Category> {
        if (array.isEmpty()) failLoad("$context: la lista de categorías está vacía")
        return array.mapIndexed { index, element -> parseCategoryElement(element, index, context) }
    }

    private fun parseCategoryElement(element: JsonElement, index: Int, context: String): Category = when (element) {
        is JsonObject -> {
            val id = element.stringOrNull("id")?.trim()?.takeIf { it.isNotEmpty() }
                ?: failLoad("$context: categoría #$index sin id")
            val name = element.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() }
                ?: failLoad("$context: categoría #$index sin name")
            Category(
                id = id,
                name = name,
                enabled = element.booleanOrNull("enabled") ?: true,
                sortOrder = element.intOrNull("sortOrder") ?: index
            )
        }

        is JsonPrimitive -> {
            val name = element.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
                ?: failLoad("$context: categoría #$index inválida")
            DefaultCategories.ALL.firstOrNull {
                normalizeCategoryKey(it.name) == normalizeCategoryKey(name) ||
                    normalizeCategoryKey(it.id) == normalizeCategoryKey(name)
            } ?: Category(id = slugify(name), name = name, enabled = true, sortOrder = index)
        }

        else -> failLoad("$context: categoría #$index inválida")
    }

    private fun failLoad(message: String): Nothing = throw SampleLoadException(message)

    private fun resolveAudioFile(sampleDir: File, audioName: String?): File? {
        if (audioName == null || !FileNames.isValid(audioName)) return null
        val direct = File(sampleDir, audioName)
        if (direct.isFile) return direct
        val nested = File(File(sampleDir, CaptureExporter.AUDIO_DIR), audioName)
        return nested.takeIf { it.isFile }
    }

    private fun parseJsonFile(file: File, errorMessage: String): JsonElement = try {
        Json.parseToJsonElement(file.readText(Charsets.UTF_8))
    } catch (e: SerializationException) {
        throw SampleLoadException(errorMessage, e)
    }

    private fun normalizeCategoryKey(value: String): String = value.trim().lowercase(Locale.ROOT)

    private fun slugify(name: String): String =
        name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { Category.OTHER_ID }

    /** Devuelve `String` (incluso `""`) si el campo es texto JSON; `null` si falta o es `null`. */
    private fun JsonObject.stringOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.longOrNull(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

    private fun JsonObject.intOrNull(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

    private fun JsonObject.booleanOrNull(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
}
