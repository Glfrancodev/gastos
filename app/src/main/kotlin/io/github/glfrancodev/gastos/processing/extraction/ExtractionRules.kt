package io.github.glfrancodev.gastos.processing.extraction

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.Category
import io.github.glfrancodev.gastos.data.ExpenseDraft
import io.github.glfrancodev.gastos.data.PaymentMethod
import io.github.glfrancodev.gastos.processing.extraction.ExtractionPrompt.ItemField
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * La respuesta de la IA no tiene la forma del esquema (por ejemplo, falta `items`). Con `strict: true`
 * no debería pasar; el worker la trata como un error reintentable con tope de intentos.
 */
class MalformedExtractionException(message: String) : Exception(message)

/**
 * Resultado de armar los gastos de una captura.
 *
 * @property drafts gastos listos para [io.github.glfrancodev.gastos.data.ExpenseRepository.completeWithExpenses].
 * @property droppedItems ítems descartados (solo para diagnóstico): los que no son un objeto, los que no
 *   traen ningún monto válido y los que superan [ExtractionRules.MAX_ITEMS].
 */
data class ExtractionOutcome(val drafts: List<ExpenseDraft>, val droppedItems: Int)

/**
 * Reglas locales que convierten la salida de la IA en gastos (plan, sección 3, "Reglas locales"):
 *
 * - **Monto:** el leído en el comprobante le gana al dicho en el audio. Solo se acepta como "del
 *   comprobante" si hay comprobante y ese monto figura en su texto ([BolivianAmount.findAllCents]);
 *   si la IA dice uno que no está, se prefiere el dicho y, si no hay, se usa con confianza ≤ 0,5.
 *   El monto dicho solo se acepta si hay transcripción. Un ítem sin ningún monto válido se descarta.
 * - **Formatos bolivianos:** la conversión a centavos la hace [BolivianAmount].
 * - **Categoría:** si no es una de las habilitadas, va a "Otros".
 * - **Fecha:** `occurredAt` es el `createdAt` de la captura, salvo que la IA indique otra fecha dentro
 *   de los 31 días anteriores y no posterior a la captura; en ese caso se usa esa fecha con la misma
 *   hora local de la captura.
 * - **Medio y banca:** determinísticos. Con banca es `QR` y se guarda su `bankAppId`; sin banca, `CASH`.
 *
 * No depende de Android, así que el arnés de evaluación (tarea 8) la puede reusar en la JVM.
 */
object ExtractionRules {
    /** Ventana de fechas aceptadas hacia atrás (plan: "dentro de los últimos 31 días"). */
    const val MAX_DAYS_BACK = 31L

    /** Tope de ítems por captura; más que esto es casi seguro un error de la IA. */
    const val MAX_ITEMS = 10

    /** Tope de confianza cuando el "monto del comprobante" no figura en el comprobante. */
    const val UNVERIFIED_RECEIPT_CONFIDENCE = 0.5

    private const val MAX_PAYEE_CHARS = 80
    private const val MAX_DESCRIPTION_CHARS = 120

    /**
     * Arma los gastos de [capture] desde [output] (la salida JSON de la extracción).
     *
     * @param categories todas las categorías; solo se aceptan las habilitadas y "Otros".
     * @throws MalformedExtractionException si [output] no trae el arreglo `items`.
     */
    fun assemble(output: JsonObject, capture: Capture, categories: List<Category>): ExtractionOutcome {
        val items = output[ExtractionPrompt.ITEMS] as? JsonArray
            ?: throw MalformedExtractionException("La respuesta no trae el arreglo items")
        val sources = Sources(capture, ExtractionPrompt.usableCategories(categories).map { it.id }.toSet())

        var dropped = 0
        val drafts = mutableListOf<ExpenseDraft>()
        for (element in items) {
            val draft = (element as? JsonObject)?.let { toDraft(it, sources) }
            if (draft == null || drafts.size >= MAX_ITEMS) dropped++ else drafts += draft
        }
        return ExtractionOutcome(drafts = drafts, droppedItems = dropped)
    }

    /** Lo que se sabe de la captura, calculado una vez para todos sus ítems. */
    private class Sources(val capture: Capture, val allowedCategories: Set<String>) {
        val hasReceipt = ExtractionPrompt.receiptText(capture) != null
        val hasTranscript = ExtractionPrompt.transcript(capture) != null
        val receiptAmounts: Set<Long> by lazy { BolivianAmount.findAllCents(ExtractionPrompt.receiptText(capture)) }
    }

    private fun toDraft(item: JsonObject, sources: Sources): ExpenseDraft? {
        val capture = sources.capture
        val receiptCents = item.amount(ItemField.RECEIPT_AMOUNT).takeIf { sources.hasReceipt }
        val spokenCents = item.amount(ItemField.SPOKEN_AMOUNT).takeIf { sources.hasTranscript }
        val amount = chooseAmount(receiptCents, spokenCents) { sources.receiptAmounts } ?: return null
        val modelConfidence = normalizedConfidence(item[ItemField.CONFIDENCE])
        val confidence = if (amount.verified) modelConfidence else minOf(modelConfidence, UNVERIFIED_RECEIPT_CONFIDENCE)
        val category = item.string(ItemField.CATEGORY)?.takeIf { it in sources.allowedCategories } ?: Category.OTHER_ID
        return ExpenseDraft(
            amountCents = amount.cents,
            occurredAt = occurredAt(capture, item.string(ItemField.OCCURRED_DATE)),
            payee = item.string(ItemField.PAYEE)?.limitChars(MAX_PAYEE_CHARS)?.ifEmpty { null },
            categoryId = category,
            paymentMethod = if (capture.bankAppId != null) PaymentMethod.QR else PaymentMethod.CASH,
            bankAppId = capture.bankAppId,
            description = item.string(ItemField.DESCRIPTION)?.limitChars(MAX_DESCRIPTION_CHARS).orEmpty(),
            confidence = confidence
        )
    }

    /** Monto elegido; [verified] es `false` si se usó un "monto del comprobante" que no figura en él. */
    private data class ChosenAmount(val cents: Long, val verified: Boolean)

    private fun chooseAmount(receiptCents: Long?, spokenCents: Long?, receiptAmounts: () -> Set<Long>): ChosenAmount? =
        when {
            receiptCents != null && receiptCents in receiptAmounts() -> ChosenAmount(receiptCents, verified = true)
            spokenCents != null -> ChosenAmount(spokenCents, verified = true)
            receiptCents != null -> ChosenAmount(receiptCents, verified = false)
            else -> null
        }

    /**
     * `createdAt`, salvo una fecha válida en `[fecha de captura − 31 días, fecha de captura]` distinta a
     * la de la captura; en ese caso, esa fecha a la misma hora local.
     */
    internal fun occurredAt(capture: Capture, occurredDate: String?): Long {
        val createdLocal = capture.createdAtLocal
        val date =
            try {
                occurredDate?.trim()?.let(LocalDate::parse)
            } catch (_: DateTimeParseException) {
                null
            } ?: return capture.createdAt
        val captureDate = createdLocal.toLocalDate()
        val inWindow = !date.isAfter(captureDate) && !date.isBefore(captureDate.minusDays(MAX_DAYS_BACK))
        if (!inWindow || date == captureDate) return capture.createdAt
        // Con un reloj mal puesto cerca de 1970 la resta daría una fecha negativa, que la base rechaza.
        val moved = createdLocal.with(date).toInstant().toEpochMilli()
        return if (moved >= 0) moved else capture.createdAt
    }

    /** Confianza en `0..1`; `NaN`, ausente o no numérica cuenta como 0. */
    private fun normalizedConfidence(element: JsonElement?): Double {
        val value = (element as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull ?: return 0.0
        return if (value.isNaN()) 0.0 else value.coerceIn(0.0, 1.0)
    }

    /** Valor de texto del campo, o `null` si falta, es `null` o no es texto. */
    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.amount(key: String): Long? = BolivianAmount.parseCents(string(key))
}
