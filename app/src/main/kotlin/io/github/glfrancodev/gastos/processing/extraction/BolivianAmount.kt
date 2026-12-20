package io.github.glfrancodev.gastos.processing.extraction

/**
 * Pasa montos en bolivianos escritos como texto a centavos exactos (plan, sección 3: "el monto se pasa
 * a centavos en código"). La IA devuelve el monto **tal como figura** y la conversión la hace la app.
 *
 * Acepta los dos formatos que circulan en Bolivia y sus variantes sin separador de miles:
 * - `1.250,00`, `1.250`, `25,50`, `25,5` (coma decimal, punto de miles);
 * - `1,250.00`, `1,250`, `25.50`, `25.5` (punto decimal, coma de miles);
 * - `1250`, `Bs 25`, `Bs. 25,50`, `25 Bs`, `BOB 25.00`, `25.-`, `25,-`;
 * - espacio duro (NBSP), espacio fino o apóstrofo como separador de miles (`1 250,00`, `1'250`), con
 *   las mismas reglas de grupos de 3 dígitos que el punto y la coma.
 *
 * Reglas para decidir qué separador es el decimal:
 * - Si aparecen los dos, el último es el decimal (`1.250,00` y `1,250.00`).
 * - Si aparece uno solo **una vez** y le siguen exactamente 3 dígitos, es de miles (`1.250` = 1250).
 *   Con 1 o 2 dígitos detrás es decimal (`25,5` = 25,50).
 * - Si aparece uno solo varias veces, es de miles y cada grupo tiene que tener 3 dígitos.
 *
 * Devuelve `null` (y nunca adivina) si el texto es ambiguo o inválido: sin dígitos, dígitos separados
 * por espacios comunes (`25 50`), más de 2 decimales, grupos de miles mal formados, ceros a la
 * izquierda (`05`, `0.500`), guion sin punto ni coma (`25-`, notación de débito), símbolo `$` (en
 * Bolivia es dólar), cero, negativo o por encima de [MAX_CENTS].
 */
object BolivianAmount {
    /** Tope de cordura: Bs 1.000.000,00. Un gasto doméstico mayor casi seguro es un error de lectura. */
    const val MAX_CENTS: Long = 100_000_000L

    private const val CENTS_PER_UNIT = 100L
    private const val THOUSANDS_GROUP = 3
    private const val MAX_DECIMALS = 2

    /** Más de 7 dígitos enteros ya supera el tope; cortar antes evita desbordes al convertir. */
    private const val MAX_INTEGER_DIGITS = 7

    /** Marcas internas que reemplazan la moneda local y la extranjera en el texto de un comprobante. */
    private const val CURRENCY_MARK = '¤'
    private const val FOREIGN_MARK = '†'

    /** Lo que puede haber entre la moneda y el número que la sigue: `Bs: 25`, `Monto (Bs) 25`. */
    private const val SKIPPABLE_AFTER_CURRENCY = ":)"

    private val LEADING_CURRENCY = Regex("""(?i)^(?:bob|bs)\.?""")
    private val TRAILING_CURRENCY = Regex("""(?i)(?:bob|bs)\.?$""")
    private val TRAILING_DASH = Regex("""[.,]-+$""")
    private val AMOUNT_SHAPE = Regex("""^\d[\d.,\u00A0\u202F']*$""")
    private val TEXT_CURRENCY = Regex("""(?i)(?<!\p{L})(?:bob|bs)\.?(?!\p{L})""")
    private val TEXT_FOREIGN_CURRENCY =
        Regex("""(?i)\$[\s\u00A0\u202F]?us\.?(?!\p{L})|(?<!\p{L})us\$\.?|(?<!\p{L})usd\.?(?!\p{L})|\$""")
    private val MONEY_SUFFIX = Regex("""[.,](?:\d{2}|-+)$""")

    /**
     * Un número de un comprobante (con `.-` o `,-` opcional al final), sin pegarse a letras, barras,
     * dos puntos, guiones, asteriscos, `#` ni `%`: deja afuera fechas (`12/12/2026`), horas (`14:30`),
     * `4G`, `85%`, cuentas enmascaradas (`****4521`) y referencias (`QR-9801`).
     */
    private val NUMBER_TOKEN =
        Regex(
            """(?<![\p{L}\d/:*•#\-.,']|\d[\u00A0\u202F])\d(?:[\d.,'\u00A0\u202F]*\d)?(?:[.,]-+)?""" +
                """(?![\p{L}\d/:%*•\-]|[.,'\u00A0\u202F]\d|[.,]-)"""
        )

    /** Centavos del monto escrito en [raw], o `null` si no es un monto válido y sin ambigüedad. */
    fun parseCents(raw: String?): Long? {
        // trim() de Kotlin también saca el espacio duro y el fino, que `\s` de los regex no ve.
        val cleaned =
            raw?.trim()
                ?.replace(LEADING_CURRENCY, "")
                ?.trimStart()
                ?.replace(TRAILING_CURRENCY, "")
                ?.trimEnd()
                ?.replace(TRAILING_DASH, "")
                ?.takeIf { AMOUNT_SHAPE.matches(it) }
                ?: return null
        val (integerPart, decimalPart) = split(cleaned) ?: return null
        return toCents(integerPart, decimalPart)
    }

    /**
     * Montos que figuran en [text] (un comprobante). Sirve para comprobar que el monto que la IA dice
     * haber leído del comprobante figura de verdad en él, así que es estricto: solo cuenta un número
     * con 2 decimales o `.-` (`25,50`, `25.-`) o junto a la moneda (`Bs 25`, `25 Bs`, `Bs: 25`). Así un
     * número de operación, una fecha o una hora no "verifican" un monto inventado. Un número junto a
     * `$`, `$us`, `US$` o `USD` nunca cuenta: es otra moneda.
     */
    fun findAllCents(text: String?): Set<Long> {
        if (text.isNullOrBlank()) return emptySet()
        val normalized =
            text.replace(TEXT_FOREIGN_CURRENCY, " $FOREIGN_MARK ")
                .replace(TEXT_CURRENCY, " $CURRENCY_MARK ")
        return NUMBER_TOKEN.findAll(normalized)
            .filter { looksLikeMoney(normalized, it) }
            .mapNotNull { parseCents(it.value) }
            .toSet()
    }

    private fun looksLikeMoney(text: String, token: MatchResult): Boolean {
        val before = neighbor(text, token.range.first - 1, step = -1)
        val after = neighbor(text, token.range.last + 1, step = 1)
        // La moneda de adelante manda: en "Bs 345,00 (USD 50.00)" el 345,00 es en bolivianos.
        return when {
            before == CURRENCY_MARK -> true
            before == FOREIGN_MARK || after == FOREIGN_MARK -> false
            after == CURRENCY_MARK -> true
            else -> MONEY_SUFFIX.containsMatchIn(token.value)
        }
    }

    /**
     * Primer carácter desde [from] en la dirección [step], sin salir de la línea: salta espacios y,
     * hacia atrás, también `:` y `)` (`Bs: 25`, `Monto (Bs) 25`). Nunca cruza un salto de línea ni
     * entra en un paréntesis, para no pegar un número a la moneda de otro renglón o de otro monto.
     */
    private fun neighbor(text: String, from: Int, step: Int): Char? {
        var index = from
        while (index in text.indices && isSkippable(text[index], step)) index += step
        return text.getOrNull(index)
    }

    private fun isSkippable(char: Char, step: Int): Boolean {
        val horizontalSpace = char.isWhitespace() && char != '\n' && char != '\r'
        return horizontalSpace || (step < 0 && char in SKIPPABLE_AFTER_CURRENCY)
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
        val groups = value.split('.', ',', '\u00A0', '\u202F', '\'')
        val wellFormed =
            groups.first().length in 1..THOUSANDS_GROUP &&
                groups.first().all(Char::isDigit) &&
                groups.drop(1).all { it.length == THOUSANDS_GROUP && it.all(Char::isDigit) }
        val singleSeparatorKind = value.filterNot(Char::isDigit).toSet().size == 1
        return if (wellFormed && singleSeparatorKind) groups.joinToString("") else null
    }

    /** `null` con ceros a la izquierda (`05`, `0.500` → `0500`): un monto escrito nunca los lleva. */
    private fun toCents(integerPart: String, decimalPart: String): Long? {
        val leadingZero = integerPart.length > 1 && integerPart.startsWith('0')
        if (leadingZero || integerPart.length > MAX_INTEGER_DIGITS) return null
        val cents = integerPart.toLong() * CENTS_PER_UNIT + decimalPart.padEnd(MAX_DECIMALS, '0').toLong()
        return cents.takeIf { it in 1..MAX_CENTS }
    }
}
