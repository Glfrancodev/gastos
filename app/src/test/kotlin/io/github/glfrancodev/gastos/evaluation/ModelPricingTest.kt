package io.github.glfrancodev.gastos.evaluation

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isCloseTo
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.processing.openai.TokenUsage
import org.junit.Test

class ModelPricingTest {
    @Test
    fun defaultTableEstimatesKnownExtractionModels() {
        val usage = TokenUsage(inputTokens = 1_000_000, outputTokens = 500_000, reasoningTokens = 100_000)

        val lunaCost = ModelPricingTable.DEFAULT.estimateExtractionCostUsd("gpt-6-luna", usage)
        val miniCost = ModelPricingTable.DEFAULT.estimateExtractionCostUsd("gpt-5-mini", usage)
        val nanoCost = ModelPricingTable.DEFAULT.estimateExtractionCostUsd("gpt-5-nano", usage)

        // output_tokens ya incluye reasoning_tokens: no se cobra doble.
        assertThat(lunaCost!!).isCloseTo(0.35, 1e-9)
        assertThat(miniCost!!).isCloseTo(1.25, 1e-9)
        assertThat(nanoCost!!).isCloseTo(0.25, 1e-9)
    }

    @Test
    fun unknownModelReturnsNullCost() {
        val cost = ModelPricingTable.DEFAULT.estimateExtractionCostUsd("modelo-futuro-x", 10_000L, 2_000L)
        val transcribeCost = ModelPricingTable.DEFAULT.estimateTranscriptionCostUsd("transcriber-x", 60_000L)

        assertThat(cost).isNull()
        assertThat(transcribeCost).isNull()
    }

    @Test
    fun transcriptionCostUsesAudioDurationAndReturnsNullWhenZero() {
        val cost = ModelPricingTable.DEFAULT.estimateTranscriptionCostUsd("gpt-transcribe", 120_000L)
        val zeroCost = ModelPricingTable.DEFAULT.estimateTranscriptionCostUsd("gpt-transcribe", 0L)

        assertThat(cost!!).isCloseTo(0.009, 1e-9)
        assertThat(zeroCost).isNull()
    }

    @Test
    fun parseOverridesAddsAndReplacesPrices() {
        val table = ModelPricingTable.parseOverrides(
            "gpt-6.1-terra:0.30:1.20, gpt-6-luna:0.12:0.60, transcribe:gpt-transcribe:0.005"
        )

        assertThat(table.estimateExtractionCostUsd("gpt-6.1-terra", 1_000_000L, 1_000_000L)!!).isCloseTo(1.50, 1e-9)
        assertThat(table.estimateExtractionCostUsd("gpt-6-luna", 1_000_000L, 0L)!!).isCloseTo(0.12, 1e-9)
        assertThat(table.estimateTranscriptionCostUsd("gpt-transcribe", 60_000L)!!).isCloseTo(0.005, 1e-9)
        assertThat(table.sourceNote).contains("precios configurados")
    }

    @Test
    fun parseOverridesRejectsMalformedEntriesAndNegativePrices() {
        assertFailure { ModelPricingTable.parseOverrides("modelo-roto:0.10") }
            .isInstanceOf<IllegalArgumentException>()
        assertFailure { ModelPricingTable.parseOverrides("modelo:-0.10:0.50") }
            .isInstanceOf<IllegalArgumentException>()
        assertFailure { ModelPricingTable.parseOverrides("transcribe:gpt-transcribe:abc") }
            .isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun blankOverridesKeepDefaultTableUnchanged() {
        assertThat(ModelPricingTable.parseOverrides("   ")).isEqualTo(ModelPricingTable.DEFAULT)
    }
}
