package io.github.glfrancodev.gastos.processing.extraction

/**
 * Pasa montos en bolivianos escritos como texto a centavos exactos (plan, sección 3: "el monto se pasa
 * a centavos en código"). La IA devuelve el monto **tal como figura** y la conversión la hace la app.
 *
 * Acepta los dos formatos que circulan en Bolivia y sus variantes sin separador de miles:
 * - `1.250,00`, `1.250`, `25,50`, `25,5` (coma decimal, punto de miles);
 * - `1,250.00`, `1,250`, `25.50`, `25.5` (punto decimal, coma de miles);
 * - `1250`, `Bs 25`, `Bs. 25,50`, `25 Bs`, `BOB 25.00`, `25.-`.
 *
 * Reglas para decidir qué separador es el decimal:
 * - Si aparecen los dos, el último es el decimal (`1.250,00` y `1,250.00`).
 * - Si aparece uno solo **una vez** y le siguen exactamente 3 dígitos, es de miles (`1.250` = 1250).
 *   Con 1 o 2 dígitos detrás es decimal (`25,5` = 25,50).
 * - Si aparece uno solo varias veces, es de miles y cada grupo tiene que tener 3 dígitos.
 *
 * Devuelve `null` (y nunca adivina) si el texto es ambiguo o inválido: sin dígitos, más de 2 decimales,
 * grupos de miles mal formados, cero, negativo o por encima de [MAX_CENTS].
 */
object BolivianAmount {
    /** Tope de cordura: Bs 1.000.000,00. Un gasto doméstico mayor casi seguro es un error de lectura. */
    const val MAX_CENTS: Long = 100_000_000L

    private const val CENTS_PER_UNIT = 100L
    private const val THOUSANDS_GROUP = 3
    private const val MAX_DECIMALS = 2

    private val CURRENCY = Regex("""(?i)(bob|bs)\.?|\$""")
    private val SPACES = Regex("""[\s\u00A0\u202F']""")
    private val TRAILING_DASH = Regex("""[.,]?-+$""")
    private val AMOUNT_SHAPE = Regex("""^\d[\d.,]*$""")
    private val NUMBER_TOKEN = Regex("""\d[\d.,]*\d|\d""")

    /** Centavos del monto escrito en [raw], o `null` si no es un monto válido y sin ambigüedad. */
    fun parseCents(raw: String?): Long? {
        val cleaned =
            raw?.replace(CURRENCY, " ")
                ?.replace(SPACES, "")
                ?.replace(TRAILING_DASH, "")
                ?.takeIf { AMOUNT_SHAPE.matches(it) }
                ?: return null
        val (integerPart, decimalPart) = split(cleaned) ?: return null
        return toCents(integerPart, decimalPart)
    }

    /**
     * Todos los montos válidos que aparecen en [text] (por ejemplo, un comprobante). Sirve para
     * comprobar que el monto que la IA dice haber leído del comprobante figura de verdad en él.
     */
    fun findAllCents(text: String?): Set<Long> {
        if (text.isNullOrBlank()) return emptySet()
        return NUMBER_TOKEN.findAll(text).mapNotNull { parseCents(it.value) }.toSet()
    }

    /** Separa en parte entera (solo dígitos) y decimal (0 a 2 dígitos), o `null` si es ambiguo. */
    private fun split(value: String): Pair<String, String>? {
        val lastDot = value.lastIndexOf('.')
        val lastComma = value.lastIndexOf(',')
        val decimalSeparator: Char? =
            when {
                lastDot >= 0 && lastComma >= 0 -> if (lastDot > lastComma) '.' else ','
                lastDot >= 0 -> singleSeparatorRole(value, '.')
                lastComma >= 0 -> singleSeparatorRole(value, ',')
                else -> null
            }
        val integerWithGroups: String
        val decimals: String
        if (decimalSeparator == null) {
            integerWithGroups = value
            decimals = ""
        } else {
            val index = value.lastIndexOf(decimalSeparator)
            integerWithGroups = value.substring(0, index)
            decimals = value.substring(index + 1)
            if (decimals.isEmpty() || decimals.length > MAX_DECIMALS || !decimals.all(Char::isDigit)) return null
        }
        val integerPart = ungroup(integerWithGroups) ?: return null
        return integerPart to decimals
    }

    /**
     * Con un solo tipo de separador: `null` si es de miles, el mismo carácter si es decimal. Si el
     * separador aparece varias veces, solo puede ser de miles.
     */
    private fun singleSeparatorRole(value: String, separator: Char): Char? {
        if (value.count { it == separator } > 1) return null
        val digitsAfter = value.length - value.lastIndexOf(separator) - 1
        return if (digitsAfter == THOUSANDS_GROUP) null else separator
    }

    /** Quita los separadores de miles validando grupos de 3 dígitos; `null` si están mal formados. */
    private fun ungroup(value: String): String? {
        if (value.isEmpty()) return null
        if (value.all(Char::isDigit)) return value
        val groups = value.split('.', ',')
        val wellFormed =
            groups.first().length in 1..THOUSANDS_GROUP &&
                groups.first().all(Char::isDigit) &&
                groups.drop(1).all { it.length == THOUSANDS_GROUP && it.all(Char::isDigit) }
        val singleSeparatorKind = value.filterNot(Char::isDigit).toSet().size == 1
        return if (wellFormed && singleSeparatorKind) groups.joinToString("") else null
    }

    private fun toCents(integerPart: String, decimalPart: String): Long? {
        val units = integerPart.trimStart('0').ifEmpty { "0" }
        // Más de 7 dígitos enteros ya supera el tope; evita desbordes al convertir.
        if (units.length > MAX_INTEGER_DIGITS) return null
        val cents = units.toLong() * CENTS_PER_UNIT + decimalPart.padEnd(MAX_DECIMALS, '0').toLong()
        return cents.takeIf { it in 1..MAX_CENTS }
    }

    private const val MAX_INTEGER_DIGITS = 7
}
