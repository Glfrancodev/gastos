package io.github.glfrancodev.gastos.ui.expenses

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.data.Capture
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Test

class ExpenseFormattingTest {
    @Test
    fun formatsBolivianosFromCentsWithoutFloatingPoint() {
        assertThat(formatBolivianos(50L)).isEqualTo("Bs 0,50")
        assertThat(formatBolivianos(5L)).isEqualTo("Bs 0,05")
        assertThat(formatBolivianos(2_500L)).isEqualTo("Bs 25,00")
        assertThat(formatBolivianos(2_550L)).isEqualTo("Bs 25,50")
        assertThat(formatBolivianos(125_000L)).isEqualTo("Bs 1.250,00")
        assertThat(formatBolivianos(100_000_000L)).isEqualTo("Bs 1.000.000,00")
    }

    @Test
    fun formatsAmountForEditableInputWithoutThousandsSeparator() {
        assertThat(formatAmountForInput(50L)).isEqualTo("0,50")
        assertThat(formatAmountForInput(2_550L)).isEqualTo("25,50")
        assertThat(formatAmountForInput(125_000L)).isEqualTo("1250,00")
    }

    @Test
    fun parsesAmountInputsWithCommaOrDotDecimalAndRejectsInvalidValues() {
        assertThat(parseExpenseAmountCents("25,50")).isEqualTo(2_550L)
        assertThat(parseExpenseAmountCents("25.50")).isEqualTo(2_550L)
        assertThat(parseExpenseAmountCents("25,5")).isEqualTo(2_550L)
        assertThat(parseExpenseAmountCents("25.5")).isEqualTo(2_550L)
        assertThat(parseExpenseAmountCents("25")).isEqualTo(2_500L)
        assertThat(parseExpenseAmountCents("0,50")).isEqualTo(50L)
        assertThat(parseExpenseAmountCents("0.50")).isEqualTo(50L)
        assertThat(parseExpenseAmountCents("1.250,75")).isEqualTo(125_075L)
        assertThat(parseExpenseAmountCents("1,250.75")).isEqualTo(125_075L)
        assertThat(parseExpenseAmountCents("Bs 40,00")).isEqualTo(4_000L)

        assertThat(parseExpenseAmountCents("")).isNull()
        assertThat(parseExpenseAmountCents("   ")).isNull()
        assertThat(parseExpenseAmountCents("0")).isNull()
        assertThat(parseExpenseAmountCents("0,00")).isNull()
        assertThat(parseExpenseAmountCents("-10")).isNull()
        assertThat(parseExpenseAmountCents("abc")).isNull()
        assertThat(parseExpenseAmountCents("25 50")).isNull()
        assertThat(parseExpenseAmountCents("1000001")).isNull()
    }

    @Test
    fun formatsAndParsesDatesInLaPazTimezonePreservingOriginalTimeOfDay() {
        // 2026-12-20T02:30:00Z is 2026-12-19 22:30 in America/La_Paz (UTC-4).
        val originalMs = Instant.parse("2026-12-20T02:30:00Z").toEpochMilli()
        assertThat(formatExpenseDate(originalMs)).isEqualTo("19/12/2026")

        val updatedMs = parseExpenseDateToEpochMs("15/12/2026", originalMs)
        assertThat(updatedMs).isNotNull()
        val zoned = Instant.ofEpochMilli(updatedMs!!).atZone(Capture.ZONE)
        assertThat(zoned.toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 15))
        assertThat(zoned.toLocalTime()).isEqualTo(LocalTime.of(22, 30))

        // Accepts single-digit day/month too.
        val singleDigitMs = parseExpenseDateToEpochMs("5/3/2026", originalMs)
        assertThat(singleDigitMs).isNotNull()
        assertThat(Instant.ofEpochMilli(singleDigitMs!!).atZone(Capture.ZONE).toLocalDate())
            .isEqualTo(LocalDate.of(2026, 3, 5))

        // Strict validation rejects impossible calendar dates and pre-epoch dates.
        assertThat(parseExpenseDateToEpochMs("", originalMs)).isNull()
        assertThat(parseExpenseDateToEpochMs("31/02/2026", originalMs)).isNull()
        assertThat(parseExpenseDateToEpochMs("32/12/2026", originalMs)).isNull()
        assertThat(parseExpenseDateToEpochMs("2026-12-15", originalMs)).isNull()
        assertThat(parseExpenseDateToEpochMs("01/01/1969", originalMs)).isNull()
    }

    @Test
    fun convertsDatePickerUtcMillisWithoutTimezoneDayShift() {
        // 2026-12-20T02:30:00Z is 19/12/2026 in La Paz.
        val originalMs = Instant.parse("2026-12-20T02:30:00Z").toEpochMilli()
        val pickerUtcMs = epochMsToDatePickerUtcMillis(originalMs)
        assertThat(datePickerUtcMillisToFormattedDate(pickerUtcMs)).isEqualTo("19/12/2026")
    }
}
