package io.github.glfrancodev.gastos.evaluation

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.processing.openai.FakeOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.TokenUsage
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EvaluationReportFormatterTest {
    @get:Rule val temp = TemporaryFolder()

    private fun sensitiveSample(receipt: String, transcript: String, payee: String) = EvaluationSample(
        captureId = "cap-priv-01",
        capture = Capture(
            id = "cap-priv-01",
            createdAt = Instant.parse("2026-12-20T15:00:00Z").toEpochMilli(),
            bankAppId = "com.bancounion.unimovilplus",
            screenshotFile = "cap-priv-01.png",
            screenText = receipt,
            transcriptText = transcript
        ),
        categories = DefaultCategories.ALL,
        expectedItems = listOf(ExpectedItem(amountCents = 87_345L, categoryId = "mercado_comida", payee = payee)),
        audioFile = null,
        ocrError = null
    )

    private fun modelOutputFor(payee: String) = Json.parseToJsonElement(
        """
        {
          "items": [
            {
              "receiptAmount": "873,45",
              "spokenAmount": "873",
              "payee": "$payee",
              "category": "otros",
              "description": "carne de res",
              "confidence": 0.92,
              "occurredDate": null
            }
          ]
        }
        """.trimIndent()
    ).jsonObject

    @Test
    fun reportContainsOnlyNumbersAndNeverLeaksPersonalData() = runTest {
        val fakeClient = FakeOpenAiClient()
        val sensitivePayee = "Carniceria Don Carlos SRL"
        val sample = sensitiveSample(
            receipt = "COMPROBANTE-PRIVADO-88291 Destinatario: Maria Quispe Bs 873,45",
            transcript = "Compré carne de Don Carlos por ochocientos setenta y tres",
            payee = sensitivePayee
        )
        fakeClient.enqueueExtraction(
            output = modelOutputFor(sensitivePayee),
            usage = TokenUsage(inputTokens = 1_200, outputTokens = 300, reasoningTokens = 80)
        )

        val runner = EvaluationRunner(
            openAiClient = fakeClient,
            clock = Clock.fixed(Instant.parse("2026-12-20T16:00:00Z"), ZoneOffset.UTC)
        )
        val report = runner.run(
            loaded = LoadedSamples(listOf(sample), unlabeledCount = 0, totalAvailableLabeled = 1),
            config = EvaluationConfig(
                samplesDir = temp.root,
                outputDir = File(temp.root, "out"),
                modelSettings = EvaluationModelSettings(models = listOf("gpt-6-luna")),
                reuseExportTranscript = true
            )
        )

        val markdown = EvaluationReportFormatter.formatMarkdown(report)

        assertThat(markdown).contains("`gpt-6-luna`")
        assertThat(markdown).contains("1/1 (100.0 %) [OK]")
        assertThat(markdown).contains("0/1 (0.0 %) [NO]")
        assertThat(markdown).contains("N/D (0/0)")
        assertThat(markdown).contains("`cap-priv-01`")
        assertThat(markdown).contains("OpenAI API pricing")
        assertThat(markdown).contains("US$ 0.0003")

        assertThat(markdown).doesNotContain("COMPROBANTE-PRIVADO")
        assertThat(markdown).doesNotContain("Maria Quispe")
        assertThat(markdown).doesNotContain("Don Carlos")
        assertThat(markdown).doesNotContain("carne de res")
        assertThat(markdown).doesNotContain("873,45")
        assertThat(markdown).doesNotContain("87345")
        assertThat(markdown).doesNotContain("ochocientos")
    }
}
