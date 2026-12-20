package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.processing.openai.TokenUsage

/**
 * Precio por millón de tokens de un modelo de extracción (en dólares estadounidenses).
 *
 * En `/v1/responses`, `output_tokens` ya incluye los tokens de razonamiento y `input_tokens` ya
 * incluye los de caché, así que multiplicar por estos valores da una cota conservadora sin contar
 * doble el razonamiento.
 */
data class ExtractionModelPrice(val inputPerMillionUsd: Double, val outputPerMillionUsd: Double) {
    init {
        require(inputPerMillionUsd >= 0.0 && outputPerMillionUsd >= 0.0) {
            "Los precios de tokens no pueden ser negativos"
        }
    }
}

/** Precio por minuto de audio de un modelo de transcripción (en dólares estadounidenses). */
data class TranscriptionModelPrice(val perMinuteUsd: Double) {
    init {
        require(perMinuteUsd >= 0.0) { "El precio por minuto no puede ser negativo" }
    }
}

/**
 * Tabla de precios para estimar el costo de una corrida del arnés (ADR 0006). Si un modelo no está
 * en la tabla ni en los overrides, las estimaciones devuelven `null` en vez de inventar un costo.
 */
data class ModelPricingTable(
    val extractionPrices: Map<String, ExtractionModelPrice>,
    val transcriptionPrices: Map<String, TranscriptionModelPrice>,
    val sourceNote: String
) {
    /** Costo estimado en USD de las llamadas de extracción, o `null` si el modelo no tiene precio. */
    fun estimateExtractionCostUsd(model: String, inputTokens: Long, outputTokens: Long): Double? {
        val price = extractionPrices[model] ?: return null
        val inputCost = inputTokens * price.inputPerMillionUsd / TOKENS_PER_MILLION
        val outputCost = outputTokens * price.outputPerMillionUsd / TOKENS_PER_MILLION
        return inputCost + outputCost
    }

    /** Conveniencia para un único [TokenUsage]. */
    fun estimateExtractionCostUsd(model: String, usage: TokenUsage): Double? =
        estimateExtractionCostUsd(model, usage.inputTokens.toLong(), usage.outputTokens.toLong())

    /**
     * Costo estimado en USD de las transcripciones según la duración total del audio en milisegundos,
     * o `null` si el modelo no tiene precio o no hay duración registrada.
     */
    fun estimateTranscriptionCostUsd(model: String, totalAudioDurationMs: Long): Double? {
        val price = transcriptionPrices[model] ?: return null
        if (totalAudioDurationMs <= 0L) return null
        return (totalAudioDurationMs / MILLIS_PER_MINUTE) * price.perMinuteUsd
    }

    /** Devuelve una copia con precios agregados o sobrescritos. */
    fun withOverrides(
        extractionOverrides: Map<String, ExtractionModelPrice>,
        transcriptionOverrides: Map<String, TranscriptionModelPrice> = emptyMap(),
        hasOverridesNote: Boolean = extractionOverrides.isNotEmpty() || transcriptionOverrides.isNotEmpty()
    ): ModelPricingTable = copy(
        extractionPrices = extractionPrices + extractionOverrides,
        transcriptionPrices = transcriptionPrices + transcriptionOverrides,
        sourceNote = if (hasOverridesNote) "$sourceNote (+ precios configurados por parámetro)" else sourceNote
    )

    companion object {
        private const val TOKENS_PER_MILLION = 1_000_000.0
        private const val MILLIS_PER_MINUTE = 60_000.0
        private const val TRANSCRIBE_PREFIX = "transcribe:"

        /**
         * Precios de referencia verificados en `https://developers.openai.com/api/docs/pricing`
         * (investigación inicial del 2026-12-03 y actualización de ajustes de IA del 2026-12-19).
         */
        const val DEFAULT_SOURCE_NOTE =
            "OpenAI API pricing (2026-12-03 / 2026-12-19, https://developers.openai.com/api/docs/pricing)"

        val DEFAULT = ModelPricingTable(
            extractionPrices = mapOf(
                // Dado de baja según la doc revisada en #27; se mantiene en la tabla por si se prueba explícitamente.
                "gpt-5-nano" to ExtractionModelPrice(inputPerMillionUsd = 0.05, outputPerMillionUsd = 0.40),
                "gpt-6-luna" to ExtractionModelPrice(inputPerMillionUsd = 0.10, outputPerMillionUsd = 0.50),
                "gpt-5-mini" to ExtractionModelPrice(inputPerMillionUsd = 0.25, outputPerMillionUsd = 2.00)
            ),
            transcriptionPrices = mapOf(
                "gpt-transcribe" to TranscriptionModelPrice(perMinuteUsd = 0.0045),
                "gpt-4o-mini-transcribe" to TranscriptionModelPrice(perMinuteUsd = 0.003)
            ),
            sourceNote = DEFAULT_SOURCE_NOTE
        )

        /**
         * Parsea overrides separados por coma:
         * - Extracción: `<modelo>:<entradaUsdPorMillon>:<salidaUsdPorMillon>` (ej. `gpt-6-luna:0.10:0.50`)
         * - Transcripción: `transcribe:<modelo>:<usdPorMinuto>` (ej. `transcribe:gpt-transcribe:0.0045`)
         */
        fun parseOverrides(raw: String?, base: ModelPricingTable = DEFAULT): ModelPricingTable {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return base
            val extraction = linkedMapOf<String, ExtractionModelPrice>()
            val transcription = linkedMapOf<String, TranscriptionModelPrice>()
            for (entry in trimmed.split(",").map { it.trim() }.filter { it.isNotEmpty() }) {
                if (entry.startsWith(TRANSCRIBE_PREFIX)) {
                    val (model, price) = parseTranscriptionOverride(entry)
                    transcription[model] = price
                } else {
                    val (model, price) = parseExtractionOverride(entry)
                    extraction[model] = price
                }
            }
            return base.withOverrides(extraction, transcription)
        }

        private fun parseTranscriptionOverride(entry: String): Pair<String, TranscriptionModelPrice> {
            val parts = entry.removePrefix(TRANSCRIBE_PREFIX).split(":")
            require(parts.size == 2 && parts[0].isNotBlank()) {
                "Formato inválido en eval.prices ('$entry'): usar transcribe:<modelo>:<usdPorMin>"
            }
            val perMin = requireNotNull(parts[1].toDoubleOrNull()) {
                "Precio por minuto inválido en eval.prices ('$entry')"
            }
            return parts[0].trim() to TranscriptionModelPrice(perMin)
        }

        private fun parseExtractionOverride(entry: String): Pair<String, ExtractionModelPrice> {
            val parts = entry.split(":")
            require(parts.size == 3 && parts[0].isNotBlank()) {
                "Formato inválido en eval.prices ('$entry'): usar <modelo>:<entradaUsd>:<salidaUsd>"
            }
            val input = requireNotNull(parts[1].toDoubleOrNull()) {
                "Precio de entrada inválido en eval.prices ('$entry')"
            }
            val output = requireNotNull(parts[2].toDoubleOrNull()) {
                "Precio de salida inválido en eval.prices ('$entry')"
            }
            return parts[0].trim() to ExtractionModelPrice(input, output)
        }
    }
}
