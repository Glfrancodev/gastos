package io.github.glfrancodev.gastos.processing.extraction

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.data.PaymentMethod
import java.time.LocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class ExtractionRulesTest {
    // Domingo 20/12/2026 a las 10:30 en La Paz.
    private val createdLocal = LocalDateTime.of(2026, 12, 20, 10, 30)
    private val createdAt = createdLocal.atZone(Capture.ZONE).toInstant().toEpochMilli()

    private val receipt =
        "Banco Unión\nPago QR exitoso\nMonto: Bs 1.250,00\nDestinatario: Juan Pérez\nComisión: Bs 0,00"

    private val bankCapture =
        Capture(
            id = "bank",
            createdAt = createdAt,
            bankAppId = "com.bancounion.unimovilplus",
            screenText = receipt,
            transcriptText = "le pagué a Juan"
        )
    private val bankWithoutAudio = bankCapture.copy(transcriptText = null)
    private val cashCapture = Capture(id = "cash", createdAt = createdAt, transcriptText = "pan diez y leche quince")

    private val categories = DefaultCategories.ALL

    private fun output(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

    /** Ítem tal como lo devolvería el modelo; `toString()` da su JSON. */
    private data class Item(
        val receiptAmount: String? = null,
        val spokenAmount: String? = null,
        val payee: String? = null,
        val category: String = "mercado_comida",
        val description: String = "compra",
        val confidence: String = "0.9",
        val occurredDate: String? = null
    ) {
        override fun toString(): String {
            fun str(value: String?) = value?.let { "\"$it\"" } ?: "null"
            return listOf(
                "\"receiptAmount\":${str(receiptAmount)}",
                "\"spokenAmount\":${str(spokenAmount)}",
                "\"payee\":${str(payee)}",
                "\"category\":\"$category\"",
                "\"description\":\"$description\"",
                "\"confidence\":$confidence",
                "\"occurredDate\":${str(occurredDate)}"
            ).joinToString(",", prefix = "{", postfix = "}")
        }
    }

    private fun assemble(capture: Capture, vararg items: Item) =
        ExtractionRules.assemble(output("""{"items":[${items.joinToString(",")}]}"""), capture, categories)

    @Test
    fun receiptAmountWinsOverSpokenAmount() {
        val result =
            assemble(bankCapture, Item(receiptAmount = "1.250,00", spokenAmount = "1200", payee = "Juan Pérez"))

        val draft = result.drafts.single()
        assertThat(draft.amountCents).isEqualTo(125_000L)
        assertThat(draft.confidence).isEqualTo(0.9)
        assertThat(draft.payee).isEqualTo("Juan Pérez")
    }

    @Test
    fun receiptAmountInTheOtherFormatStillMatchesTheReceipt() {
        val draft = assemble(bankCapture, Item(receiptAmount = "1250.00")).drafts.single()

        assertThat(draft.amountCents).isEqualTo(125_000L)
        assertThat(draft.confidence).isEqualTo(0.9)
    }

    @Test
    fun receiptAmountMissingFromTheReceiptLosesToSpokenAmount() {
        val draft = assemble(bankCapture, Item(receiptAmount = "999,00", spokenAmount = "40")).drafts.single()

        assertThat(draft.amountCents).isEqualTo(4_000L)
    }

    @Test
    fun receiptAmountMissingFromTheReceiptWithoutSpokenAmountIsKeptWithLowConfidence() {
        val draft = assemble(bankCapture, Item(receiptAmount = "999,00", confidence = "0.95")).drafts.single()

        assertThat(draft.amountCents).isEqualTo(99_900L)
        assertThat(draft.confidence).isEqualTo(ExtractionRules.UNVERIFIED_RECEIPT_CONFIDENCE)
    }

    @Test
    fun receiptAmountIsIgnoredWhenThereIsNoReceipt() {
        val draft = assemble(cashCapture, Item(receiptAmount = "999", spokenAmount = "10")).drafts.single()

        assertThat(draft.amountCents).isEqualTo(1_000L)
    }

    @Test
    fun spokenAmountIsIgnoredWhenThereIsNoTranscript() {
        val draft = assemble(bankWithoutAudio, Item(receiptAmount = "999,00", spokenAmount = "40")).drafts.single()

        assertThat(draft.amountCents).isEqualTo(99_900L)
        assertThat(draft.confidence).isEqualTo(ExtractionRules.UNVERIFIED_RECEIPT_CONFIDENCE)
    }

    @Test
    fun aDateOrOperationNumberDoesNotVerifyAnInventedReceiptAmount() {
        val noisy = bankWithoutAudio.copy(screenText = "$receipt\nFecha: 20/12/2026 14:30\nOperación 48291")

        val draft = assemble(noisy, Item(receiptAmount = "20", confidence = "0.9")).drafts.single()

        assertThat(draft.confidence).isEqualTo(ExtractionRules.UNVERIFIED_RECEIPT_CONFIDENCE)
    }

    @Test
    fun unverifiedAmountKeepsALowerModelConfidence() {
        val draft = assemble(bankWithoutAudio, Item(receiptAmount = "999,00", confidence = "0.3")).drafts.single()

        assertThat(draft.confidence).isEqualTo(0.3)
    }

    @Test
    fun itemsWithoutAValidAmountAreDropped() {
        val result = assemble(cashCapture, Item(spokenAmount = "diez"), Item(), Item(spokenAmount = "15"))

        assertThat(result.drafts.map { it.amountCents }).containsExactly(1_500L)
        assertThat(result.droppedItems).isEqualTo(2)
    }

    @Test
    fun severalItemsFromOneCaptureKeepTheirOwnAmounts() {
        val result =
            assemble(
                cashCapture,
                Item(spokenAmount = "10", description = "pan"),
                Item(spokenAmount = "15,50", description = "leche")
            )

        assertThat(result.drafts.map { it.amountCents to it.description })
            .containsExactly(1_000L to "pan", 1_550L to "leche")
    }

    @Test
    fun unknownOrDisabledCategoriesGoToOthers() {
        val withDisabledRopa = categories.map { if (it.id == "ropa") it.copy(enabled = false) else it }
        val result =
            ExtractionRules.assemble(
                output(
                    """{"items":[${Item(spokenAmount = "10", category = "ropa")},""" +
                        """${Item(spokenAmount = "20", category = "inventada")}]}"""
                ),
                cashCapture,
                withDisabledRopa
            )

        assertThat(result.drafts.map { it.categoryId }).containsExactly(Category.OTHER_ID, Category.OTHER_ID)
    }

    @Test
    fun paymentMethodAndBankAreDeterministic() {
        val bank = assemble(bankCapture, Item(receiptAmount = "1.250,00")).drafts.single()
        val cash = assemble(cashCapture, Item(spokenAmount = "10")).drafts.single()

        assertThat(bank.paymentMethod).isEqualTo(PaymentMethod.QR)
        assertThat(bank.bankAppId).isEqualTo("com.bancounion.unimovilplus")
        assertThat(cash.paymentMethod).isEqualTo(PaymentMethod.CASH)
        assertThat(cash.bankAppId).isNull()
    }

    @Test
    fun occurredAtDefaultsToTheCaptureTime() {
        assertThat(assemble(cashCapture, Item(spokenAmount = "10")).drafts.single().occurredAt).isEqualTo(createdAt)
        assertThat(ExtractionRules.occurredAt(cashCapture, "2026-12-20")).isEqualTo(createdAt)
        assertThat(ExtractionRules.occurredAt(cashCapture, "ayer")).isEqualTo(createdAt)
        assertThat(ExtractionRules.occurredAt(cashCapture, "")).isEqualTo(createdAt)
    }

    @Test
    fun anEarlierDateWithin31DaysIsUsedAtTheSameLocalTime() {
        val yesterday = createdLocal.minusDays(1).atZone(Capture.ZONE).toInstant().toEpochMilli()
        val limit = createdLocal.minusDays(31).atZone(Capture.ZONE).toInstant().toEpochMilli()

        assertThat(ExtractionRules.occurredAt(cashCapture, "2026-12-19")).isEqualTo(yesterday)
        assertThat(ExtractionRules.occurredAt(cashCapture, "2026-11-19")).isEqualTo(limit)
    }

    @Test
    fun datesUseLaPazEvenWhenUtcIsAlreadyTheNextDay() {
        // 22:30 del 20/12 en La Paz ya es 21/12 en UTC.
        val lateLocal = LocalDateTime.of(2026, 12, 20, 22, 30)
        val late = Capture(id = "late", createdAt = lateLocal.atZone(Capture.ZONE).toInstant().toEpochMilli())

        assertThat(ExtractionRules.occurredAt(late, "2026-12-21")).isEqualTo(late.createdAt)
        assertThat(ExtractionRules.occurredAt(late, "2026-12-19"))
            .isEqualTo(lateLocal.minusDays(1).atZone(Capture.ZONE).toInstant().toEpochMilli())
    }

    @Test
    fun aDateBefore1970FallsBackToTheCaptureTime() {
        val early = Capture(id = "early", createdAt = 1_000L)

        assertThat(ExtractionRules.occurredAt(early, "1969-12-30")).isEqualTo(1_000L)
        assertThat(ExtractionRules.occurredAt(cashCapture, "+999999999-01-01")).isEqualTo(createdAt)
        assertThat(ExtractionRules.occurredAt(cashCapture, "-999999999-01-01")).isEqualTo(createdAt)
    }

    @Test
    fun futureOrTooOldDatesAreIgnored() {
        assertThat(ExtractionRules.occurredAt(cashCapture, "2026-12-21")).isEqualTo(createdAt)
        assertThat(ExtractionRules.occurredAt(cashCapture, "2026-11-18")).isEqualTo(createdAt)
    }

    @Test
    fun confidenceIsClampedAndMissingCountsAsZero() {
        val result =
            assemble(
                cashCapture,
                Item(spokenAmount = "1", confidence = "1.7"),
                Item(spokenAmount = "2", confidence = "-0.2"),
                Item(spokenAmount = "3", confidence = "\"alta\""),
                Item(spokenAmount = "4", confidence = "\"0.8\""),
                Item(spokenAmount = "5", confidence = "null")
            )
        val missing = ExtractionRules.assemble(
            output("""{"items":[{"spokenAmount":"6","category":"casa","description":"x"}]}"""),
            cashCapture,
            categories
        )

        assertThat(result.drafts.map { it.confidence }).containsExactly(1.0, 0.0, 0.0, 0.0, 0.0)
        assertThat(missing.drafts.single().confidence).isEqualTo(0.0)
    }

    @Test
    fun textFieldsAreTrimmedAndBounded() {
        val longText = "x".repeat(300)
        val draft =
            assemble(cashCapture, Item(spokenAmount = "10", payee = "  ", description = "  $longText  "))
                .drafts
                .single()

        assertThat(draft.payee).isNull()
        assertThat(draft.description.length).isEqualTo(120)

        val longPayee = assemble(cashCapture, Item(spokenAmount = "10", payee = "p".repeat(200))).drafts.single()
        assertThat(longPayee.payee?.length).isEqualTo(80)
    }

    @Test
    fun truncationDoesNotSplitAnEmojiNorLeaveTrailingSpaces() {
        assertThat("${"a".repeat(9)}😀".limitChars(10)).isEqualTo("a".repeat(9))
        assertThat("abc   def".limitChars(5)).isEqualTo("abc")
    }

    @Test
    fun emptyItemsMeansNoExpense() {
        val result = assemble(cashCapture)

        assertThat(result.drafts).isEmpty()
        assertThat(result.droppedItems).isEqualTo(0)
    }

    @Test
    fun itemsBeyondTheCapAreDropped() {
        val many = (1..12).map { Item(spokenAmount = "$it") }.toTypedArray()

        val result = assemble(cashCapture, *many)

        assertThat(result.drafts).hasSize(ExtractionRules.MAX_ITEMS)
        assertThat(result.droppedItems).isEqualTo(2)
    }

    @Test
    fun nonObjectItemsAreDropped() {
        val json = """{"items":[1,"x",null,${Item(spokenAmount = "5")}]}"""
        val result = ExtractionRules.assemble(output(json), cashCapture, categories)

        assertThat(result.drafts).hasSize(1)
        assertThat(result.droppedItems).isEqualTo(3)
    }

    @Test
    fun missingItemsArrayIsMalformed() {
        assertFailure { ExtractionRules.assemble(output("""{"gastos":[]}"""), cashCapture, categories) }
            .isInstanceOf(MalformedExtractionException::class)
        assertFailure { ExtractionRules.assemble(output("""{"items":{}}"""), cashCapture, categories) }
            .isInstanceOf(MalformedExtractionException::class)
    }

    @Test
    fun ocrTextIsUsedAsReceiptWhenThereIsNoScreenText() {
        val ocrCapture =
            Capture(id = "ocr", createdAt = createdAt, bankAppId = "x", screenText = " ", ocrText = "Total Bs 25,50")

        val draft = assemble(ocrCapture, Item(receiptAmount = "25,50", spokenAmount = "30")).drafts.single()

        assertThat(draft.amountCents).isEqualTo(2_550L)
    }
}
