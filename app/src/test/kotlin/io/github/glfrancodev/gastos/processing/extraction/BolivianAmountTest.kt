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
        assertThat(cents(" 25,50 ")).isEqualTo(2_550L)
        assertThat(cents("0,50")).isEqualTo(50L)
        assertThat(cents("1\u00A0250,00")).isEqualTo(125_000L)
        assertThat(cents("1\u202F250")).isEqualTo(125_000L)
        assertThat(cents("1'250,00")).isEqualTo(125_000L)
        assertThat(cents("Bs\u00A025")).isEqualTo(2_500L)
        assertThat(cents("Bs.\u00A01.250,00")).isEqualTo(125_000L)
        assertThat(cents("25\u00A0Bs")).isEqualTo(2_500L)
        assertThat(cents("25.- Bs")).isEqualTo(2_500L)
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
            "1.250,00,00",
            // Ceros a la izquierda: "0.500" no son Bs 500.
            "007",
            "05",
            "00048291",
            "0.500",
            "0,500",
            "00.500",
            "0.001,50",
            // Dígitos separados por espacios comunes o saltos: nunca se juntan.
            "25 50",
            "10\n20",
            "Bs 10 Bs 20",
            "1'25",
            "25\u00A0,50",
            // El espacio duro y el apóstrofo siguen las reglas de grupos de 3 dígitos.
            "1000\u00A0000",
            "1000'000",
            "1\u00A0000'000",
            "1_250",
            "1_250,00",
            // Guion de débito sin punto ni coma, dólares y marcas de moneda repetidas.
            "25-",
            "25,50-",
            "$50",
            "50$",
            "bsbs 25"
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

        assertThat(BolivianAmount.findAllCents(receipt)).containsOnly(125_000L)
        assertThat(BolivianAmount.findAllCents(null)).isEmpty()
        assertThat(BolivianAmount.findAllCents("Total 25.50")).containsOnly(2_550L)
    }

    @Test
    fun receiptNoiseIsNotTakenAsAnAmount() {
        val noise =
            """
            14:30 4G 85%
            Fecha: 12/12/2026 - 12-12-2026 - 12.12.2026
            Cuenta: ****4521 Ref: QR-9801 #77
            Nro. de operación: 00048291
            Transacción 48291
            Total: Bs25 Comisión 2,00 Bs. 1.250 7 BOB
            """.trimIndent()

        // Solo cuentan los números con 2 decimales o pegados a la moneda.
        assertThat(BolivianAmount.findAllCents(noise)).containsOnly(2_500L, 200L, 125_000L, 700L)
    }

    @Test
    fun findsAmountsWrittenWithHardSpacesOrADash() {
        listOf(
            "Monto: Bs 1\u00A0250,00" to 125_000L,
            "Monto: Bs\u00A01.250,00" to 125_000L,
            "Monto: Bs\u00A025" to 2_500L,
            "Monto:\u00A0150,00" to 15_000L,
            "25\u00A0Bs" to 2_500L,
            "Total: Bs 25.- gracias" to 2_500L,
            "Total: 25.-" to 2_500L,
            "Total: 25,-" to 2_500L,
            "Total: 1.250,-" to 125_000L,
            "Total: 25.- Bs" to 2_500L
        ).forEach { (text, expected) ->
            assertThat(BolivianAmount.findAllCents(text), name = text).containsOnly(expected)
        }
        assertThat(BolivianAmount.findAllCents("Subsidio 40")).isEmpty()
        assertThat(BolivianAmount.findAllCents("Saldo 25-")).isEmpty()
        assertThat(BolivianAmount.findAllCents("Bs 25.-5")).isEmpty()
        assertThat(BolivianAmount.findAllCents("Bs 25.-abc")).isEmpty()
    }

    @Test
    fun findsWholeAmountsNextToTheCurrencyEvenWithSpacesOrPunctuation() {
        listOf("Bs   25", "25   Bs", "Bs: 25", "Monto (Bs): 25", "Monto (Bs) 25").forEach {
            assertThat(BolivianAmount.findAllCents(it), name = it).containsOnly(2_500L)
        }
        assertThat(BolivianAmount.findAllCents("Bs.: 1.250")).containsOnly(125_000L)
    }

    @Test
    fun foreignCurrencyNeverVerifiesAnAmount() {
        listOf("Pagaste $50.00", "Pagaste 50.00$", "Equivale a \$us 50.00", "USD 50.00", "US$ 50").forEach {
            assertThat(BolivianAmount.findAllCents(it), name = it).isEmpty()
        }
        listOf(
            "Equivale a \$us. 50.00",
            "Monto (\$us.): 50.00",
            "USD. 50.00",
            "US$. 50.00",
            "Equivale a $\u00A0us 50.00"
        )
            .forEach { assertThat(BolivianAmount.findAllCents(it), name = it).isEmpty() }
        listOf(
            "Bs 345,00 (USD 50.00)",
            "Total: 345,00 (USD 50.00)",
            "345,00 ($ 50.00)",
            "Total: 345,00\nUSD 50.00",
            "50.00 USD (345,00 Bs)",
            "50.00 USD\n345,00 Bs"
        ).forEach { assertThat(BolivianAmount.findAllCents(it), name = it).containsOnly(34_500L) }
        assertThat(BolivianAmount.findAllCents("Moneda: Bs\n50.00 USD")).isEmpty()
        assertThat(BolivianAmount.findAllCents("Bs\n(50.00 USD)")).isEmpty()
    }

    @Test
    fun currencyOnAnotherLineOrInsideParenthesesDoesNotTagANumber() {
        listOf(
            "Nro. de operación: 48291\nBs 25,00",
            "Total: 25,00 Bs\n48291",
            "Fecha: 20 dic 2026\nBs 25,00",
            "Ref 48291 (Bs 25,00)"
        ).forEach { assertThat(BolivianAmount.findAllCents(it), name = it).containsOnly(2_500L) }
    }
}
