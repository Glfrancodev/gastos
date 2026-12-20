package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.data.ExpenseDraft

/**
 * Resultado del emparejamiento 1 a 1 entre los ítems esperados de una muestra y los borradores
 * producidos por la extracción. Solo contiene conteos (nunca montos ni textos).
 */
data class ItemMatchResult(
    val expectedCount: Int,
    val predictedCount: Int,
    val amountMatches: Int,
    val categoryMatches: Int,
    val missingItems: Int,
    val extraItems: Int
) {
    /** `true` si la cantidad de ítems coincide y todos los montos y categorías acertaron. */
    val isPerfect: Boolean
        get() = missingItems == 0 &&
            extraItems == 0 &&
            amountMatches == expectedCount &&
            categoryMatches == expectedCount
}

/**
 * Emparejamiento 1 a 1 entre ítems esperados y extraídos de una misma captura.
 *
 * **Regla:** cada ítem esperado se empareja con a lo sumo un ítem extraído mediante asignación
 * óptima de peso máximo (algoritmo húngaro sobre la matriz de pares), maximizando primero la
 * cantidad de montos exactos (`amountCents` igual) y, ante igual cantidad de montos, la cantidad
 * de categorías exactas (`categoryId` igual). El orden de los ítems en la respuesta no importa.
 *
 * - Los ítems esperados que quedan sin pareja (cuando se extrajeron menos ítems) cuentan como
 *   **faltantes** y suman al denominador de acierto como desacierto.
 * - Los ítems extraídos que sobran (cuando se extrajeron más ítems) cuentan como **sobrantes**.
 */
object ItemMatcher {
    private const val AMOUNT_WEIGHT = 1_000_000L
    private const val CATEGORY_WEIGHT = 1_000L
    private const val MAX_PAIR_WEIGHT = AMOUNT_WEIGHT + CATEGORY_WEIGHT

    fun match(expected: List<ExpectedItem>, predicted: List<ExpenseDraft>): ItemMatchResult {
        val expectedCount = expected.size
        val predictedCount = predicted.size
        if (expectedCount == 0 || predictedCount == 0) {
            return ItemMatchResult(
                expectedCount = expectedCount,
                predictedCount = predictedCount,
                amountMatches = 0,
                categoryMatches = 0,
                missingItems = expectedCount,
                extraItems = predictedCount
            )
        }
        val assignment = solveMaxWeightAssignment(expected, predicted)
        var amountMatches = 0
        var categoryMatches = 0
        for (predIdx in 0 until predictedCount) {
            val expIdx = assignment[predIdx]
            if (expIdx in 0 until expectedCount) {
                if (expected[expIdx].amountCents == predicted[predIdx].amountCents) amountMatches++
                if (expected[expIdx].categoryId == predicted[predIdx].categoryId) categoryMatches++
            }
        }
        return ItemMatchResult(
            expectedCount = expectedCount,
            predictedCount = predictedCount,
            amountMatches = amountMatches,
            categoryMatches = categoryMatches,
            missingItems = (expectedCount - predictedCount).coerceAtLeast(0),
            extraItems = (predictedCount - expectedCount).coerceAtLeast(0)
        )
    }

    /**
     * Algoritmo húngaro (asignación de costo mínimo en una matriz cuadrada `n × n` con relleno de
     * peso 0). Devuelve un arreglo indexado por `predIdx` con el `expIdx` asignado (o `>= expected.size`
     * si quedó emparejado con una fila ficticia).
     */
    private fun solveMaxWeightAssignment(expected: List<ExpectedItem>, predicted: List<ExpenseDraft>): IntArray {
        val size = maxOf(expected.size, predicted.size)
        val state = HungarianState(size, buildCostMatrix(size, expected, predicted))
        for (row in 1..size) {
            state.augment(row)
        }
        return IntArray(predicted.size) { predIdx -> state.p[predIdx + 1] - 1 }
    }

    private class HungarianState(private val size: Int, private val cost: Array<LongArray>) {
        private val u = LongArray(size + 1)
        private val v = LongArray(size + 1)
        val p = IntArray(size + 1)
        private val way = IntArray(size + 1)

        fun augment(row: Int) {
            p[0] = row
            var col0 = 0
            val minv = LongArray(size + 1) { Long.MAX_VALUE }
            val used = BooleanArray(size + 1)
            do {
                used[col0] = true
                col0 = stepPotentials(col0, minv, used)
            } while (p[col0] != 0)
            do {
                val col1 = way[col0]
                p[col0] = p[col1]
                col0 = col1
            } while (col0 != 0)
        }

        private fun stepPotentials(col0: Int, minv: LongArray, used: BooleanArray): Int {
            val row0 = p[col0]
            var delta = Long.MAX_VALUE
            var col1 = 0
            for (col in 1..size) {
                if (used[col]) continue
                val cur = cost[row0][col] - u[row0] - v[col]
                if (cur < minv[col]) {
                    minv[col] = cur
                    way[col] = col0
                }
                if (minv[col] < delta) {
                    delta = minv[col]
                    col1 = col
                }
            }
            for (col in 0..size) {
                if (used[col]) {
                    u[p[col]] += delta
                    v[col] -= delta
                } else {
                    minv[col] -= delta
                }
            }
            return col1
        }
    }

    private fun buildCostMatrix(
        size: Int,
        expected: List<ExpectedItem>,
        predicted: List<ExpenseDraft>
    ): Array<LongArray> = Array(size + 1) { row ->
        LongArray(size + 1) { col ->
            if (row in 1..expected.size && col in 1..predicted.size) {
                MAX_PAIR_WEIGHT - pairWeight(expected[row - 1], predicted[col - 1])
            } else {
                MAX_PAIR_WEIGHT
            }
        }
    }

    private fun pairWeight(expected: ExpectedItem, predicted: ExpenseDraft): Long {
        var weight = 0L
        if (expected.amountCents == predicted.amountCents) weight += AMOUNT_WEIGHT
        if (expected.categoryId == predicted.categoryId) weight += CATEGORY_WEIGHT
        return weight
    }
}
