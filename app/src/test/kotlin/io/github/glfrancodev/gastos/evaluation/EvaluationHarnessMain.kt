package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.processing.openai.HttpOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiClient
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.time.Clock
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

/** Entorno inyectable para el CLI del arnés (permite testearlo sin red ni `exitProcess`). */
data class HarnessEnvironment(
    val workingDir: File = File(System.getProperty("user.dir") ?: "."),
    val defaultOutputDir: File = File(
        System.getProperty("eval.defaultOutputDir") ?: "app/build/reports/evaluation"
    ),
    val properties: (String) -> String? = System::getProperty,
    val env: (String) -> String? = System::getenv,
    val io: HarnessIo = HarnessIo(),
    val clientFactory: ((suspend () -> String?) -> OpenAiClient)? = null
)

/** Salidas y reloj del CLI del arnés. */
data class HarnessIo(
    val out: PrintStream = System.out,
    val err: PrintStream = System.err,
    val clock: Clock = Clock.systemUTC()
)

/**
 * Punto de entrada JVM de la tarea Gradle `:app:evaluateExtraction` (F4, tarea 8).
 *
 * No lleva `@Test`, así que `testDebugUnitTest` y el CI nunca lo ejecutan. Lee `OPENAI_API_KEY`
 * únicamente de la variable de entorno (jamás la imprime ni la loguea), valida que exista `samples/`
 * antes de abrir red y escribe el reporte numérico tanto en stdout como en `app/build/reports/evaluation/`.
 */
object EvaluationHarnessCli {
    const val LATEST_REPORT_NAME = "latest.md"
    private val FILE_TIMESTAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    fun run(environment: HarnessEnvironment = HarnessEnvironment()): Int {
        val ready = prepareInputs(environment) ?: return 1
        val report = executeWithClient(ready, environment)
        val markdown = EvaluationReportFormatter.formatMarkdown(report)
        val savedPath = writeReports(ready.config.outputDir, report, markdown, environment.io.err)
        environment.io.out.println()
        environment.io.out.print(markdown)
        if (savedPath != null) {
            environment.io.out.println()
            environment.io.out.println("Reporte guardado en: ${savedPath.path}")
        }
        return if (hasFatalAbort(report)) 1 else 0
    }

    private fun prepareInputs(environment: HarnessEnvironment): ReadyInputs? {
        val config = resolveConfigOrReport(environment) ?: return null
        val apiKey = EvaluationConfig.readApiKey(environment.env)
        if (apiKey == null) {
            environment.io.err.println(
                "Falta la variable de entorno ${EvaluationConfig.API_KEY_ENV}. " +
                    "Exportala antes de correr el arnés (por ejemplo: OPENAI_API_KEY=... ./gradlew evaluateExtraction)."
            )
            return null
        }
        return loadSamplesOrReport(config, environment.io.err)?.let { loaded ->
            ReadyInputs(config = config, apiKey = apiKey, loaded = loaded)
        }
    }

    private fun resolveConfigOrReport(environment: HarnessEnvironment): EvaluationConfig? = try {
        EvaluationConfig.resolve(
            workingDir = environment.workingDir,
            defaultOutputDir = environment.defaultOutputDir,
            properties = environment.properties,
            env = environment.env
        )
    } catch (e: IllegalArgumentException) {
        environment.io.err.println("Configuración inválida del arnés: ${e.message}")
        null
    }

    private fun loadSamplesOrReport(config: EvaluationConfig, err: PrintStream): LoadedSamples? {
        val loaded = try {
            SampleLoader.load(config.samplesDir, limit = config.sampleLimit)
        } catch (e: SampleLoadException) {
            err.println("No se pudieron cargar las muestras: ${e.message}")
            return null
        }
        if (loaded.samples.isEmpty()) {
            err.println(
                "No se encontraron muestras etiquetadas en ${config.samplesDir.path} " +
                    "(sin etiquetar omitidas: ${loaded.unlabeledCount}). " +
                    "Cada muestra requiere capture.json y expected.json dentro de samples/<captureId>/."
            )
            return null
        }
        return loaded
    }

    private fun executeWithClient(ready: ReadyInputs, environment: HarnessEnvironment): EvaluationReport {
        val provider: suspend () -> String? = { ready.apiKey }
        val clock = environment.io.clock
        val out = environment.io.out
        val customFactory = environment.clientFactory
        if (customFactory != null) {
            val runner = EvaluationRunner(customFactory(provider), clock)
            return runBlocking { runner.run(ready.loaded, ready.config, onProgress = out::println) }
        }
        val httpClient = OkHttpClient()
        return try {
            val client = HttpOpenAiClient(apiKeyProvider = provider, httpClient = httpClient, clock = clock)
            val runner = EvaluationRunner(client, clock)
            runBlocking { runner.run(ready.loaded, ready.config, onProgress = out::println) }
        } finally {
            // Libera hilos no-daemon de OkHttp para que la JVM salga apenas termina el arnés.
            httpClient.dispatcher.executorService.shutdown()
            httpClient.connectionPool.evictAll()
        }
    }

    private fun writeReports(outputDir: File, report: EvaluationReport, markdown: String, err: PrintStream): File? =
        try {
            if (!outputDir.isDirectory && !outputDir.mkdirs() && !outputDir.isDirectory) {
                throw IOException("No se pudo crear la carpeta de reportes: ${outputDir.path}")
            }
            val stamp = FILE_TIMESTAMP.format(report.generatedAt.atZone(Capture.ZONE))
            val timestamped = File(outputDir, "report-$stamp.md")
            timestamped.writeText(markdown, Charsets.UTF_8)
            File(outputDir, LATEST_REPORT_NAME).writeText(markdown, Charsets.UTF_8)
            timestamped
        } catch (e: IOException) {
            err.println("No se pudo escribir el reporte en disco: ${e.message}")
            null
        }

    private fun hasFatalAbort(report: EvaluationReport): Boolean = report.transcription.abortedErrorCode != null ||
        report.models.any { it.diagnostics.abortedErrorCode != null }

    private class ReadyInputs(val config: EvaluationConfig, val apiKey: String, val loaded: LoadedSamples)
}

fun main() {
    val exitCode = EvaluationHarnessCli.run()
    if (exitCode != 0) exitProcess(exitCode)
}
