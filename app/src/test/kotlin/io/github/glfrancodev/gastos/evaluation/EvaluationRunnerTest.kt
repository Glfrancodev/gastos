package io.github.glfrancodev.gastos.evaluation

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isCloseTo
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.DefaultCategories
import io.github.glfrancodev.gastos.processing.openai.FakeOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.processing.openai.TokenUsage
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EvaluationRunnerTest {
    @get:Rule val temp = TemporaryFolder()

    private val fixedClock = Clock.fixed(Instant.parse("2026-12-20T14:00:00Z"), ZoneOffset.UTC)
    private val createdAt = Instant.parse("2026-12-20T13:30:00Z").toEpochMilli()

    private fun json(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

    private fun itemJson(
        receiptAmount: String? = null,
        spokenAmount: String? = null,
        category: String = "mercado_comida",
        description: String = "compra",
        payee: String? = null
    ): String {
        fun str(value: String?) = value?.let { "\"$it\"" } ?: "null"
        return """{"receiptAmount":${str(receiptAmount)},"spokenAmount":${str(spokenAmount)},""" +
            """"payee":${str(payee)},"category":"$category","description":"$description",""" +
            """"confidence":0.9,"occurredDate":null}"""
    }

    private fun itemsOutput(vararg items: String): JsonObject = json("""{"items":[${items.joinToString(",")}]}""")

    private fun config(
        models: List<String> = listOf("gpt-6-luna", "gpt-5-mini"),
        transcriptionModel: String = "gpt-transcribe",
        reuseExportTranscript: Boolean = false
    ) = EvaluationConfig(
        samplesDir = temp.root,
        outputDir = File(temp.root, "out"),
        modelSettings = EvaluationModelSettings(
            models = models,
            reasoningEffort = "low",
            transcriptionModel = transcriptionModel
        ),
        reuseExportTranscript = reuseExportTranscript
    )

    private fun mixedDataset(cashAudio: File): LoadedSamples {
        val qrSample = EvaluationSample(
            captureId = "qr-01",
            capture = Capture(
                id = "qr-01",
                createdAt = createdAt,
                bankAppId = "com.bancounion.unimovilplus",
                screenshotFile = "qr-01.png",
                ocrText = "Banco Unión\nPago QR\nMonto: Bs 50,00"
            ),
            categories = DefaultCategories.ALL,
            expectedItems = listOf(ExpectedItem(amountCents = 5_000L, categoryId = "mercado_comida")),
            audioFile = null,
            ocrError = null
        )
        val cashSample = EvaluationSample(
            captureId = "cash-01",
            capture = Capture(
                id = "cash-01",
                createdAt = createdAt,
                audioFile = "cash-01.m4a",
                audioDurationMs = 15_000L
            ),
            categories = DefaultCategories.ALL,
            expectedItems = listOf(
                ExpectedItem(amountCents = 1_000L, categoryId = "mercado_comida"),
                ExpectedItem(amountCents = 1_500L, categoryId = "transporte")
            ),
            audioFile = cashAudio,
            ocrError = null
        )
        val imageWithoutTextSample = EvaluationSample(
            captureId = "qr-notext",
            capture = Capture(
                id = "qr-notext",
                createdAt = createdAt,
                bankAppId = "com.bancounion.unimovilplus",
                screenshotFile = "qr-notext.png",
                screenText = null,
                ocrText = ""
            ),
            categories = DefaultCategories.ALL,
            expectedItems = listOf(ExpectedItem(amountCents = 3_000L, categoryId = "casa")),
            audioFile = null,
            ocrError = "unreadable_image"
        )
        return LoadedSamples(
            samples = listOf(qrSample, cashSample, imageWithoutTextSample),
            unlabeledCount = 2,
            totalAvailableLabeled = 3
        )
    }

    private fun enqueueTwoModelResponses(fakeClient: FakeOpenAiClient) {
        fakeClient.enqueueTranscription("pan diez y micro quince")
        // Modelo 1 (gpt-6-luna): acierta QR y ambos ítems de efectivo; qr-notext no tiene contenido.
        fakeClient.enqueueExtraction(
            itemsOutput(itemJson(receiptAmount = "50,00", spokenAmount = "99", category = "mercado_comida")),
            usage = TokenUsage(inputTokens = 1_000, outputTokens = 200, reasoningTokens = 50)
        )
        fakeClient.enqueueExtraction(
            itemsOutput(
                itemJson(spokenAmount = "10", category = "mercado_comida"),
                itemJson(spokenAmount = "15", category = "transporte")
            ),
            usage = TokenUsage(inputTokens = 800, outputTokens = 300, reasoningTokens = 100)
        )
        // Modelo 2 (gpt-5-mini): falla categoría en QR, acierta 1 de 2 en efectivo y 1 ítem descartado.
        fakeClient.enqueueExtraction(
            itemsOutput(itemJson(receiptAmount = "50,00", category = "otros")),
            usage = TokenUsage(inputTokens = 1_000, outputTokens = 200)
        )
        fakeClient.enqueueExtraction(
            itemsOutput(
                itemJson(spokenAmount = "10", category = "mercado_comida"),
                itemJson(spokenAmount = "veinte", category = "transporte")
            ),
            usage = TokenUsage(inputTokens = 800, outputTokens = 200)
        )
    }

    @Test
    fun transcribesAudioOnceAcrossModelsAndComputesAccuracyTokensAndCost() = runTest {
        val fakeClient = FakeOpenAiClient()
        enqueueTwoModelResponses(fakeClient)

        val report = EvaluationRunner(fakeClient, fixedClock).run(
            mixedDataset(temp.newFile("cash-01.m4a")),
            config()
        )

        assertThat(fakeClient.transcriptionCalls).hasSize(1)
        assertThat(fakeClient.transcriptionCalls.single().language).isNull()
        assertThat(fakeClient.transcriptionCalls.single().languages).containsExactly("es")
        assertThat(report.transcription.counts.transcribedCount).isEqualTo(1)
        assertThat(report.transcription.estimatedCostUsd!!).isCloseTo(0.001125, 1e-9)

        assertThat(report.dataset.counts.evaluatedSamples).isEqualTo(3)
        assertThat(report.dataset.counts.unlabeledSkipped).isEqualTo(2)
        assertThat(report.dataset.counts.imagesWithoutTextSamples).isEqualTo(1)
        assertThat(report.dataset.counts.ocrErrorSamples).isEqualTo(1)
        assertThat(report.dataset.qrWithText).isEqualTo(BucketCount(samples = 1, expectedItems = 1))
        assertThat(report.dataset.cashAudio).isEqualTo(BucketCount(samples = 1, expectedItems = 2))
        assertThat(fakeClient.extractionCalls).hasSize(4)

        val luna = report.models[0]
        assertThat(luna.accuracy.qrAmount).isEqualTo(AccuracyMetric(1, 1))
        assertThat(luna.accuracy.cashAmount).isEqualTo(AccuracyMetric(2, 2))
        assertThat(luna.accuracy.category).isEqualTo(AccuracyMetric(3, 4))
        assertThat(luna.items.missingItems).isEqualTo(1)
        assertThat(luna.usage.tokens).isEqualTo(
            TokenSummary(inputTokens = 1_800, outputTokens = 500, reasoningTokens = 150)
        )
        assertThat(luna.usage.estimatedExtractionCostUsd!!).isCloseTo(0.00043, 1e-9)

        val mini = report.models[1]
        assertThat(mini.accuracy.qrAmount).isEqualTo(AccuracyMetric(1, 1))
        assertThat(mini.accuracy.cashAmount).isEqualTo(AccuracyMetric(1, 2))
        assertThat(mini.accuracy.category).isEqualTo(AccuracyMetric(1, 4))
        assertThat(mini.items.missingItems).isEqualTo(2)
        assertThat(mini.items.droppedItems).isEqualTo(1)
    }

    @Test
    fun reuseExportTranscriptSkipsTranscriptionApiCall() = runTest {
        val fakeClient = FakeOpenAiClient()
        val audioFile = temp.newFile("reuse.m4a")
        val sample = EvaluationSample(
            captureId = "cash-reuse",
            capture = Capture(
                id = "cash-reuse",
                createdAt = createdAt,
                audioFile = "reuse.m4a",
                audioDurationMs = 10_000L,
                transcriptText = "diez de pan"
            ),
            categories = DefaultCategories.ALL,
            expectedItems = listOf(ExpectedItem(1_000L, "mercado_comida")),
            audioFile = audioFile,
            ocrError = null
        )
        fakeClient.enqueueExtraction(itemsOutput(itemJson(spokenAmount = "10", category = "mercado_comida")))

        val report = EvaluationRunner(fakeClient, fixedClock).run(
            LoadedSamples(listOf(sample), unlabeledCount = 0, totalAvailableLabeled = 1),
            config(models = listOf("gpt-6-luna"), reuseExportTranscript = true)
        )

        assertThat(fakeClient.transcriptionCalls).isEmpty()
        assertThat(report.transcription.counts.reusedCount).isEqualTo(1)
        assertThat(report.transcription.counts.transcribedCount).isEqualTo(0)
        assertThat(report.models.single().accuracy.cashAmount).isEqualTo(AccuracyMetric(1, 1))
    }

    @Test
    fun legacyTranscriptionModelUsesLanguageField() = runTest {
        val fakeClient = FakeOpenAiClient()
        val audioFile = temp.newFile("legacy.m4a")
        val sample = EvaluationSample(
            captureId = "cash-legacy",
            capture = Capture(id = "cash-legacy", createdAt = createdAt, audioFile = "legacy.m4a"),
            categories = DefaultCategories.ALL,
            expectedItems = emptyList(),
            audioFile = audioFile,
            ocrError = null
        )
        fakeClient.enqueueTranscription("hola")
        fakeClient.enqueueExtraction(itemsOutput())

        EvaluationRunner(fakeClient, fixedClock).run(
            LoadedSamples(listOf(sample), unlabeledCount = 0, totalAvailableLabeled = 1),
            config(models = listOf("gpt-6-luna"), transcriptionModel = "gpt-4o-mini-transcribe")
        )

        val req = fakeClient.transcriptionCalls.single()
        assertThat(req.language).isEqualTo("es")
        assertThat(req.languages).isEmpty()
    }

    @Test
    fun recordsNonFatalErrorsPerCodeAndContinuesBatch() = runTest {
        val fakeClient = FakeOpenAiClient()
        val s1 = EvaluationSample(
            captureId = "c1",
            capture = Capture(id = "c1", createdAt = createdAt, bankAppId = "bank", screenText = "Bs 20,00"),
            categories = DefaultCategories.ALL,
            expectedItems = listOf(ExpectedItem(2_000L, "otros")),
            audioFile = null,
            ocrError = null
        )
        val s2 = EvaluationSample(
            captureId = "c2",
            capture = Capture(id = "c2", createdAt = createdAt, bankAppId = "bank", screenText = "Bs 30,00"),
            categories = DefaultCategories.ALL,
            expectedItems = listOf(ExpectedItem(3_000L, "otros")),
            audioFile = null,
            ocrError = null
        )
        // Timeout en la llamada y en los dos reintentos: queda en el reporte.
        repeat(3) { fakeClient.enqueueExtractionFailure(OpenAiException.Timeout(null)) }
        fakeClient.enqueueExtraction(json("""{"wrong":[]}"""))

        val report = EvaluationRunner(fakeClient, fixedClock).run(
            LoadedSamples(listOf(s1, s2), unlabeledCount = 0, totalAvailableLabeled = 2),
            config(models = listOf("modelo-sin-precio"))
        )

        val model = report.models.single()
        assertThat(model.diagnostics.errorsByCode).isEqualTo(
            mapOf("malformed_extraction" to 1, "timeout" to 1)
        )
        assertThat(model.diagnostics.abortedErrorCode).isNull()
        assertThat(model.accuracy.qrAmount).isEqualTo(AccuracyMetric(0, 2))
        assertThat(model.usage.estimatedExtractionCostUsd).isNull()
        assertThat(fakeClient.extractionCalls).hasSize(4)
    }

    @Test
    fun transientErrorsAreRetriedSoTheyDoNotCountAsMisses() = runTest {
        val fakeClient = FakeOpenAiClient()
        val audioFile = temp.newFile("retry.m4a")
        val sample = EvaluationSample(
            captureId = "cash-retry",
            capture = Capture(id = "cash-retry", createdAt = createdAt, audioFile = "retry.m4a"),
            categories = DefaultCategories.ALL,
            expectedItems = listOf(ExpectedItem(1_000L, "mercado_comida")),
            audioFile = audioFile,
            ocrError = null
        )
        fakeClient.enqueueTranscriptionFailure(OpenAiException.Network(null))
        fakeClient.enqueueTranscription("diez de pan")
        fakeClient.enqueueExtractionFailure(OpenAiException.Server(503))
        fakeClient.enqueueExtractionFailure(OpenAiException.RateLimited(null))
        fakeClient.enqueueExtraction(itemsOutput(itemJson(spokenAmount = "10", category = "mercado_comida")))

        val report = EvaluationRunner(fakeClient, fixedClock).run(
            LoadedSamples(listOf(sample), unlabeledCount = 0, totalAvailableLabeled = 1),
            config(models = listOf("gpt-6-luna"))
        )

        assertThat(fakeClient.transcriptionCalls).hasSize(2)
        assertThat(fakeClient.extractionCalls).hasSize(3)
        assertThat(report.transcription.errorsByCode).isEmpty()
        val model = report.models.single()
        assertThat(model.diagnostics.errorsByCode).isEqualTo(emptyMap<String, Int>())
        assertThat(model.accuracy.cashAmount).isEqualTo(AccuracyMetric(1, 1))
    }

    @Test
    fun abortsImmediatelyOnFatalAccountError() = runTest {
        val fakeClient = FakeOpenAiClient()
        val samples = (1..3).map { i ->
            EvaluationSample(
                captureId = "c$i",
                capture = Capture(id = "c$i", createdAt = createdAt, bankAppId = "bank", screenText = "Bs 10,00"),
                categories = DefaultCategories.ALL,
                expectedItems = listOf(ExpectedItem(1_000L, "otros")),
                audioFile = null,
                ocrError = null
            )
        }
        fakeClient.enqueueExtractionFailure(OpenAiException.Unauthorized(401))

        val report = EvaluationRunner(fakeClient, fixedClock).run(
            LoadedSamples(samples, unlabeledCount = 0, totalAvailableLabeled = 3),
            config(models = listOf("gpt-6-luna", "gpt-5-mini"))
        )

        assertThat(fakeClient.extractionCalls).hasSize(1)
        assertThat(report.models).hasSize(1)
        assertThat(report.models.single().diagnostics.abortedErrorCode).isEqualTo("unauthorized")
    }
}
