package io.github.glfrancodev.gastos.ui.expenses

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.processing.extraction.BolivianAmount
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import kotlin.math.abs

private const val CENTS_PER_UNIT = 100L
private const val THOUSANDS_GROUP = 3

private val ExpenseDateDisplayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val ExpenseDateParseFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT)

/**
 * Formatea un monto en centavos de boliviano (siempre `Long`, nunca `Double`) para mostrar en
 * pantalla, con separador de miles `.` y coma decimal `,`: `2550` → `"Bs 25,50"`, `125000` →
 * `"Bs 1.250,00"`.
 */
fun formatBolivianos(amountCents: Long): String {
    val sign = if (amountCents < 0L) "-" else ""
    val absolute = abs(amountCents)
    val units = absolute / CENTS_PER_UNIT
    val cents = absolute % CENTS_PER_UNIT
    val groupedUnits = groupThousands(units.toString())
    val paddedCents = cents.toString().padStart(2, '0')
    return "${sign}Bs $groupedUnits,$paddedCents"
}

/**
 * Formatea un monto en centavos para precargar el campo de edición, sin separador de miles para
 * facilitar la escritura en teclado numérico (`2550` → `"25,50"`, `125000` → `"1250,00"`).
 */
fun formatAmountForInput(amountCents: Long): String {
    val absolute = amountCents.coerceAtLeast(0L)
    val units = absolute / CENTS_PER_UNIT
    val cents = absolute % CENTS_PER_UNIT
    val paddedCents = cents.toString().padStart(2, '0')
    return "$units,$paddedCents"
}

/**
 * Convierte un monto en bolivianos ingresado por la usuaria (acepta coma o punto decimal, con o sin
 * miles o marca `Bs`) a centavos exactos, reutilizando [BolivianAmount.parseCents]. Devuelve `null`
 * si está vacío, es cero/negativo, supera el tope o es ambiguo.
 */
fun parseExpenseAmountCents(raw: String): Long? = BolivianAmount.parseCents(raw)

/** Formatea la fecha de un gasto en zona `America/La_Paz` (`dd/MM/yyyy`). */
fun formatExpenseDate(occurredAtMs: Long): String =
    ExpenseDateDisplayFormatter.format(Instant.ofEpochMilli(occurredAtMs).atZone(Capture.ZONE))

/**
 * Parsea una fecha escrita por la usuaria (`dd/MM/yyyy` o `d/M/yyyy`, validación estricta) y la
 * combina con la hora original del gasto en `America/La_Paz` para conservar el orden dentro del
 * mismo día. Devuelve `null` si la fecha es inválida o anterior a 1970 (epoch negativo).
 */
fun parseExpenseDateToEpochMs(rawDate: String, originalOccurredAtMs: Long): Long? {
    val trimmed = rawDate.trim()
    if (trimmed.isEmpty()) return null
    val parsedDate =
        try {
            LocalDate.parse(trimmed, ExpenseDateParseFormatter)
        } catch (_: DateTimeParseException) {
            return null
        }
    val originalTime = Instant.ofEpochMilli(originalOccurredAtMs).atZone(Capture.ZONE).toLocalTime()
    val epochMs = parsedDate.atTime(originalTime).atZone(Capture.ZONE).toInstant().toEpochMilli()
    return epochMs.takeIf { it >= 0L }
}

/**
 * Convierte [occurredAtMs] (en zona `America/La_Paz`) a milisegundos UTC de medianoche para el
 * `DatePicker` de Material 3, evitando corrimientos de día por la diferencia horaria (UTC-4).
 */
fun epochMsToDatePickerUtcMillis(occurredAtMs: Long): Long {
    val localDate = Instant.ofEpochMilli(occurredAtMs).atZone(Capture.ZONE).toLocalDate()
    return localDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

/** Convierte la selección UTC del `DatePicker` de Material 3 a texto `dd/MM/yyyy` sin corrimiento. */
fun datePickerUtcMillisToFormattedDate(utcMillis: Long): String {
    val localDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
    return ExpenseDateDisplayFormatter.format(localDate)
}

private fun groupThousands(digits: String): String {
    if (digits.length <= THOUSANDS_GROUP) return digits
    val reversedGrouped =
        buildString {
            for (index in digits.indices) {
                val fromRight = digits.length - index
                if (index > 0 && fromRight % THOUSANDS_GROUP == 0) {
                    append('.')
                }
                append(digits[index])
            }
        }
    return reversedGrouped
}
