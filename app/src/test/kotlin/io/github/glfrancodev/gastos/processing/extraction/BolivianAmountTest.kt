package io.github.glfrancodev.gastos.processing.extraction

import assertk.assertThat
import assertk.assertions.containsOnly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class BolivianAmountTest {
    private fun cents(raw: String?) = BolivianAmount.parseCents(raw)

    @Test
    fun commaDecimalWithDotThousands() {
        assertThat(cents("1.250,00")).isEqualTo(125_000L)
        assertThat(cents("1.250,5")).isEqualTo(125_050L)
        assertThat(cents("25,50")).isEqualTo(2_550L)
        assertThat(cents("25,5")).isEqualTo(2_550L)
        assertThat(cents("123.456,78")).isEqualTo(12_345_678L)
    }

    @Test
    fun dotDecimalWithCommaThousands() {
        assertThat(cents("1,250.00")).isEqualTo(125_000L)
        assertThat(cents("25.50")).isEqualTo(2_550L)
        assertThat(cents("25.5")).isEqualTo(2_550L)
        assertThat(cents("123,456.78")).isEqualTo(12_345_678L)
    }

    @Test
    fun singleSeparatorFollowedByThreeDigitsIsThousands() {
        assertThat(cents("1.250")).isEqualTo(125_000L)
        assertThat(cents("1,250")).isEqualTo(125_000L)
        assertThat(cents("125.000")).isEqualTo(12_500_000L)
        assertThat(cents("1.000.000")).isEqualTo(100_000_000L)
        assertThat(cents("12,500,000")).isNull() // supera el tope
    }

    @Test
    fun integersAndCurrencyMarkers() {
        assertThat(cents("1250")).isEqualTo(125_000L)
        assertThat(cents("Bs 25")).isEqualTo(2_500L)
        assertThat(cents("Bs. 25,50")).isEqualTo(2_550L)
        assertThat(cents("bs25.50")).isEqualTo(2_550L)
        assertThat(cents("25 Bs")).isEqualTo(2_500L)
        assertThat(cents("25Bs.")).isEqualTo(2_500L)
        assertThat(cents("BOB 1.250,00")).isEqualTo(125_000L)
        assertThat(cents("25.-")).isEqualTo(2_500L)
        assertThat(cents("25,-")).isEqualTo(2_500L)
        assertThat(cents(" 25\u00A0,50 ")).isEqualTo(2_550L)
        assertThat(cents("0,50")).isEqualTo(50L)
        assertThat(cents("007")).isEqualTo(700L)
    }

    @Test
    fun rejectsInvalidOrAmbiguousInput() {
        listOf(
            null,
            "",
            "   ",
            "Bs",
            "veinte",
            "-25",
            "0",
            "0,00",
            "1.2.3",
            "1,25,0",
            "25,1234",
            "1.250,000",
            "12.12.2026",
            "25 y 30",
            ",50",
            "1.250,00,00"
        ).forEach { assertThat(cents(it), name = "'$it'").isNull() }
    }

    @Test
    fun singleCommaWithThreeDigitsIsReadAsThousands() {
        // "25,505" se lee como 25.505 Bs (miles), igual que "1,250". Es la regla documentada.
        assertThat(cents("25,505")).isEqualTo(2_550_500L)
    }

    @Test
    fun rejectsAmountsAboveTheCap() {
        assertThat(cents("1.000.000,00")).isEqualTo(BolivianAmount.MAX_CENTS)
        assertThat(cents("1.000.000,01")).isNull()
        assertThat(cents("99999999999999999999")).isNull()
    }

    @Test
    fun findsAllAmountsInAReceipt() {
        val receipt =
            """
            Banco Unión
            Pago QR exitoso
            Monto: Bs 1.250,00
            Comisión: Bs 0,00
            Fecha: 12/12/2026 14:30
            Cuenta: 10000012345678
            """.trimIndent()

        val amounts = BolivianAmount.findAllCents(receipt)

        assertThat(amounts.contains(125_000L), name = "monto").isEqualTo(true)
        assertThat(amounts.contains(0L), name = "cero").isEqualTo(false)
        assertThat(BolivianAmount.findAllCents(null)).isEmpty()
        assertThat(BolivianAmount.findAllCents("Total 25.50")).containsOnly(2_550L)
    }
}
