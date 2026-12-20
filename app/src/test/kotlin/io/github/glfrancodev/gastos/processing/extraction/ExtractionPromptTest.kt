package io.github.glfrancodev.gastos.processing.extraction

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.DefaultCategories
import java.time.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class ExtractionPromptTest {
    private val createdAt = LocalDateTime.of(2026, 12, 20, 10, 30).atZone(Capture.ZONE).toInstant().toEpochMilli()

    @Test
    fun schemaIsStrictCompatible() {
        val schema = ExtractionPrompt.schema(listOf("casa", Category.OTHER_ID))

        assertStrictObject(schema)
        val item = schema["properties"]!!.jsonObject["items"]!!.jsonObject["items"]!!.jsonObject
        assertStrictObject(item)
        val category = item["properties"]!!.jsonObject[ExtractionPrompt.ItemField.CATEGORY]!!.jsonObject
        assertThat(
            category["enum"]!!.jsonArray.map {
                it.jsonPrimitive.content
            }
        ).containsExactly("casa", Category.OTHER_ID)
    }

    /** `strict: true` exige `additionalProperties: false` y todas las propiedades en `required`. */
    private fun assertStrictObject(schema: JsonObject) {
        assertThat(schema["type"]!!.jsonPrimitive.content).isEqualTo("object")
        assertThat(schema["additionalProperties"]!!.jsonPrimitive.boolean).isFalse()
        val required = (schema["required"] as JsonArray).map { it.jsonPrimitive.content }.toSet()
        assertThat(required).isEqualTo(schema["properties"]!!.jsonObject.keys)
    }

    @Test
    fun usableCategoriesAreTheEnabledOnesInOrderAndAlwaysIncludeOthers() {
        val withoutOthers =
            DefaultCategories.ALL.filter { it.id != Category.OTHER_ID }
                .map { if (it.id == "ropa") it.copy(enabled = false) else it }
                .reversed()

        val ids = ExtractionPrompt.usableCategories(withoutOthers).map { it.id }

        assertThat(ids).containsExactly("mercado_comida", "casa", "transporte", "salud", "servicios", Category.OTHER_ID)
    }

    @Test
    fun requestCarriesModelEffortSchemaAndOnlyText() {
        val capture =
            Capture(
                id = "c1",
                createdAt = createdAt,
                bankAppId = "bank",
                screenshotFile = "c1.png",
                screenText = "Monto: Bs 25,50",
                transcriptText = "pan"
            )

        val request = ExtractionPrompt.request(
            capture,
            DefaultCategories.ALL,
            model = "gpt-6-luna",
            reasoningEffort = "low"
        )

        assertThat(request.model).isEqualTo("gpt-6-luna")
        assertThat(request.reasoningEffort).isEqualTo("low")
        assertThat(request.schemaName).isEqualTo(ExtractionPrompt.SCHEMA_NAME)
        assertThat(request.maxOutputTokens).isEqualTo(ExtractionPrompt.MAX_OUTPUT_TOKENS)
        assertThat(request.input).contains("Fecha de la captura: 2026-12-20 (domingo)")
        assertThat(request.input).contains("pago con QR desde una banca")
        assertThat(request.input).contains("Monto: Bs 25,50")
        assertThat(request.input).contains("pan")
        assertThat(request.input).doesNotContain("c1.png")
        assertThat(request.instructions).contains("- mercado_comida: Mercado/comida")
    }

    @Test
    fun inputUsesOcrWhenScreenTextIsBlankAndMarksMissingParts() {
        val ocr = Capture(id = "c1", createdAt = createdAt, bankAppId = "bank", screenText = "", ocrText = "Total 40")
        val cashSilent = Capture(id = "c2", createdAt = createdAt, transcriptText = "")

        assertThat(ExtractionPrompt.input(ocr)).contains("Total 40")
        assertThat(ExtractionPrompt.input(ocr)).contains("(no dijo nada)")
        assertThat(ExtractionPrompt.input(cashSilent)).contains("(sin comprobante)")
        assertThat(ExtractionPrompt.input(cashSilent)).contains("efectivo")
    }

    @Test
    fun longTextsAreTruncated() {
        val capture =
            Capture(
                id = "c1",
                createdAt = createdAt,
                screenText = "Z".repeat(10_000),
                transcriptText = "X".repeat(5_000)
            )

        val input = ExtractionPrompt.input(capture)

        assertThat(input.count { it == 'Z' }).isEqualTo(ExtractionPrompt.MAX_RECEIPT_CHARS)
        assertThat(input.count { it == 'X' }).isEqualTo(ExtractionPrompt.MAX_TRANSCRIPT_CHARS)
    }

    @Test
    fun hasContentNeedsReceiptOrSpokenText() {
        assertThat(ExtractionPrompt.hasContent(Capture(id = "a", createdAt = 1, transcriptText = "pan 10"))).isTrue()
        assertThat(ExtractionPrompt.hasContent(Capture(id = "b", createdAt = 1, ocrText = "Total 10"))).isTrue()
        assertThat(
            ExtractionPrompt.hasContent(Capture(id = "c", createdAt = 1, transcriptText = "", ocrText = ""))
        ).isFalse()
        assertThat(ExtractionPrompt.hasContent(Capture(id = "d", createdAt = 1))).isFalse()
    }
}
