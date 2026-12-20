package io.github.glfrancodev.gastos.evaluation

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.processing.openai.FakeOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.processing.openai.TokenUsage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EvaluationHarnessCliTest {
    @get:Rule val temp = TemporaryFolder()

    private val fixedClock = Clock.fixed(Instant.parse("2026-12-20T18:00:00Z"), ZoneOffset.UTC)

    private fun runCli(
        envMap: Map<String, String> = emptyMap(),
        propsMap: Map<String, String> = emptyMap(),
        clientFactory: ((suspend () -> String?) -> io.github.glfrancodev.gastos.processing.openai.OpenAiClient)? = null
    ): CliOutput {
        val outBuf = ByteArrayOutputStream()
        val errBuf = ByteArrayOutputStream()
        val code = EvaluationHarnessCli.run(
            HarnessEnvironment(
                workingDir = temp.root,
                defaultOutputDir = File(temp.root, "build/reports/evaluation"),
                properties = propsMap::get,
                env = envMap::get,
                io = HarnessIo(
                    out = PrintStream(outBuf, true, Charsets.UTF_8),
                    err = PrintStream(errBuf, true, Charsets.UTF_8),
                    clock = fixedClock
                ),
                clientFactory = clientFactory
            )
        )
        return CliOutput(
            exitCode = code,
            stdout = outBuf.toString(Charsets.UTF_8),
            stderr = errBuf.toString(Charsets.UTF_8)
        )
    }

    @Test
    fun failsClearlyWithoutApiKeyAndNeverTouchesClient() {
        var clientCreated = false
        val result = runCli(
            envMap = emptyMap(),
            clientFactory = {
                clientCreated = true
                FakeOpenAiClient()
            }
        )

        assertThat(result.exitCode).isEqualTo(1)
        assertThat(clientCreated).isFalse()
        assertThat(result.stderr).contains("OPENAI_API_KEY")
    }

    @Test
    fun failsClearlyWithoutSamplesDirAndNeverTouchesClientOrLogsKey() {
        val secretKey = "sk-super-secreto-9999"
        var clientCreated = false
        val result = runCli(
            envMap = mapOf("OPENAI_API_KEY" to secretKey),
            clientFactory = {
                clientCreated = true
                FakeOpenAiClient()
            }
        )

        assertThat(result.exitCode).isEqualTo(1)
        assertThat(clientCreated).isFalse()
        assertThat(result.stderr).contains("No existe la carpeta de muestras")
        assertThat(result.stderr).doesNotContain(secretKey)
        assertThat(result.stderr).doesNotContain("9999")
    }

    @Test
    fun writesReportFilesAndNeverPrintsApiKeyOnSuccessfulRun() {
        val secretKey = "sk-super-secreto-7777"
        val sampleDir = File(temp.root, "samples/cap-01").apply { mkdirs() }
        File(sampleDir, SampleLoader.CAPTURE_JSON).writeText(
            """
            {
              "id": "cap-01",
              "createdAt": 1734652800000,
              "bankAppId": "com.bancounion.unimovilplus",
              "screenText": "Monto: Bs 40,00"
            }
            """.trimIndent(),
            Charsets.UTF_8
        )
        File(sampleDir, SampleLoader.EXPECTED_JSON).writeText(
            """{"items":[{"amountCents":4000,"category":"Mercado/comida"}]}""",
            Charsets.UTF_8
        )

        val fakeClient = FakeOpenAiClient().apply {
            enqueueExtraction(
                output = Json.parseToJsonElement(
                    """
                    {
                      "items": [
                        {
                          "receiptAmount": "40,00",
                          "spokenAmount": null,
                          "payee": null,
                          "category": "mercado_comida",
                          "description": "almuerzo",
                          "confidence": 0.95,
                          "occurredDate": null
                        }
                      ]
                    }
                    """.trimIndent()
                ).jsonObject,
                usage = TokenUsage(inputTokens = 500, outputTokens = 100)
            )
        }

        val result = runCli(
            envMap = mapOf("OPENAI_API_KEY" to secretKey),
            propsMap = mapOf("eval.models" to "gpt-6-luna"),
            clientFactory = { fakeClient }
        )

        assertThat(result.exitCode).isEqualTo(0)
        assertThat(result.stdout).contains("# Reporte del arnés de evaluación")
        assertThat(result.stdout).contains("1/1 (100.0 %) [OK]")
        assertThat(result.stdout).doesNotContain(secretKey)
        assertThat(result.stdout).doesNotContain("7777")
        assertThat(result.stderr).doesNotContain(secretKey)

        val latest = File(temp.root, "build/reports/evaluation/latest.md")
        assertThat(latest.isFile).isTrue()
        val savedText = latest.readText(Charsets.UTF_8)
        assertThat(savedText).contains("1/1 (100.0 %) [OK]")
        assertThat(savedText).doesNotContain(secretKey)
        assertThat(savedText).doesNotContain("almuerzo")
    }

    @Test
    fun returnsNonZeroExitCodeWhenAbortedByFatalAccountError() {
        val sampleDir = File(temp.root, "samples/cap-01").apply { mkdirs() }
        File(sampleDir, SampleLoader.CAPTURE_JSON).writeText(
            """{"id":"cap-01","createdAt":1734652800000,"bankAppId":"bank","screenText":"Bs 10,00"}""",
            Charsets.UTF_8
        )
        File(sampleDir, SampleLoader.EXPECTED_JSON).writeText(
            """{"items":[{"amountCents":1000,"category":"Otros"}]}""",
            Charsets.UTF_8
        )
        val fakeClient = FakeOpenAiClient().apply {
            enqueueExtractionFailure(OpenAiException.QuotaExceeded())
        }

        val result = runCli(
            envMap = mapOf("OPENAI_API_KEY" to "sk-test"),
            propsMap = mapOf("eval.models" to "gpt-6-luna"),
            clientFactory = { fakeClient }
        )

        assertThat(result.exitCode).isEqualTo(1)
        assertThat(result.stdout).contains("insufficient_quota")
    }

    private data class CliOutput(val exitCode: Int, val stdout: String, val stderr: String)
}
