package io.github.glfrancodev.gastos.evaluation

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.ExpenseDraft
import io.github.glfrancodev.gastos.data.PaymentMethod
import org.junit.Test

class ItemMatcherTest {
    private fun draft(amountCents: Long, categoryId: String) = ExpenseDraft(
        amountCents = amountCents,
        occurredAt = 1_734_652_800_000L,
        payee = null,
        categoryId = categoryId,
        paymentMethod = PaymentMethod.CASH,
        bankAppId = null,
        description = "item",
        confidence = 0.9
    )

    @Test
    fun emptyExpectedAndPredictedIsPerfect() {
        val result = ItemMatcher.match(emptyList(), emptyList())

        assertThat(result).isEqualTo(
            ItemMatchResult(
                expectedCount = 0,
                predictedCount = 0,
                amountMatches = 0,
                categoryMatches = 0,
                missingItems = 0,
                extraItems = 0
            )
        )
        assertThat(result.isPerfect).isTrue()
    }

    @Test
    fun orderDoesNotMatterWhenMatchingMultipleItems() {
        val expected = listOf(
            ExpectedItem(amountCents = 1_000L, categoryId = "mercado_comida"),
            ExpectedItem(amountCents = 1_550L, categoryId = "transporte")
        )
        val predicted = listOf(
            draft(1_550L, "transporte"),
            draft(1_000L, "mercado_comida")
        )

        val result = ItemMatcher.match(expected, predicted)

        assertThat(result.amountMatches).isEqualTo(2)
        assertThat(result.categoryMatches).isEqualTo(2)
        assertThat(result.missingItems).isEqualTo(0)
        assertThat(result.extraItems).isEqualTo(0)
        assertThat(result.isPerfect).isTrue()
    }

    @Test
    fun optimalMatchingBeatsNaiveGreedyOnSharedAmountAndCategory() {
        // Caso donde un emparejamiento codicioso por monto podría emparejar e0 con p0 y desperdiciar
        // la categoría de e0 con p1; la asignación óptima empareja (e1, p0) y (e0, p1) -> 1 monto + 1 categoría.
        val expected = listOf(
            ExpectedItem(amountCents = 1_000L, categoryId = "mercado_comida"),
            ExpectedItem(amountCents = 1_000L, categoryId = "ropa")
        )
        val predicted = listOf(
            draft(1_000L, "salud"),
            draft(2_000L, "mercado_comida")
        )

        val result = ItemMatcher.match(expected, predicted)

        assertThat(result.amountMatches).isEqualTo(1)
        assertThat(result.categoryMatches).isEqualTo(1)
        assertThat(result.missingItems).isEqualTo(0)
        assertThat(result.extraItems).isEqualTo(0)
        assertThat(result.isPerfect).isFalse()
    }

    @Test
    fun prioritizesExactAmountOverCategoryOnlyMatch() {
        val expected = listOf(
            ExpectedItem(amountCents = 1_000L, categoryId = "mercado_comida"),
            ExpectedItem(amountCents = 2_000L, categoryId = "ropa")
        )
        val predicted = listOf(
            draft(1_000L, "ropa"),
            draft(3_000L, "mercado_comida")
        )

        val result = ItemMatcher.match(expected, predicted)

        // (e0, p0) da 1 monto + 0 cat; (e1, p1) da 0 -> total 1 monto (gana sobre 0 montos + 2 categorías).
        assertThat(result.amountMatches).isEqualTo(1)
        assertThat(result.categoryMatches).isEqualTo(0)
    }

    @Test
    fun countsMissingItemsWhenPredictedHasFewerItems() {
        val expected = listOf(
            ExpectedItem(amountCents = 1_000L, categoryId = "mercado_comida"),
            ExpectedItem(amountCents = 2_500L, categoryId = "salud")
        )
        val predicted = listOf(draft(2_500L, "salud"))

        val result = ItemMatcher.match(expected, predicted)

        assertThat(result.amountMatches).isEqualTo(1)
        assertThat(result.categoryMatches).isEqualTo(1)
        assertThat(result.missingItems).isEqualTo(1)
        assertThat(result.extraItems).isEqualTo(0)
        assertThat(result.isPerfect).isFalse()
    }

    @Test
    fun countsExtraItemsWhenPredictedHasMoreItems() {
        val expected = listOf(ExpectedItem(amountCents = 1_000L, categoryId = "mercado_comida"))
        val predicted = listOf(
            draft(500L, "otros"),
            draft(1_000L, "mercado_comida"),
            draft(300L, "ropa")
        )

        val result = ItemMatcher.match(expected, predicted)

        assertThat(result.amountMatches).isEqualTo(1)
        assertThat(result.categoryMatches).isEqualTo(1)
        assertThat(result.missingItems).isEqualTo(0)
        assertThat(result.extraItems).isEqualTo(2)
        assertThat(result.isPerfect).isFalse()
    }

    @Test
    fun handlesDuplicateIdenticalItemsWithoutDoubleCounting() {
        val expected = listOf(
            ExpectedItem(amountCents = 500L, categoryId = "mercado_comida"),
            ExpectedItem(amountCents = 500L, categoryId = "mercado_comida")
        )
        val predicted = listOf(draft(500L, "mercado_comida"))

        val result = ItemMatcher.match(expected, predicted)

        assertThat(result.amountMatches).isEqualTo(1)
        assertThat(result.categoryMatches).isEqualTo(1)
        assertThat(result.missingItems).isEqualTo(1)
        assertThat(result.extraItems).isEqualTo(0)
    }
}
