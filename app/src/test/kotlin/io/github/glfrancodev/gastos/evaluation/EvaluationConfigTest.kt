package io.github.glfrancodev.gastos.evaluation

import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.settings.AiSettings
import java.io.File
import org.junit.Test

class EvaluationConfigTest {
    private val workDir = File("/tmp/gastos-work")
    private val defaultOut = File("/tmp/gastos-work/app/build/reports/evaluation")

    @Test
    fun defaultsWhenNoPropertiesOrEnvProvided() {
        val config = EvaluationConfig.resolve(
            workingDir = workDir,
            defaultOutputDir = defaultOut,
            properties = { null },
            env = { null }
        )

        assertThat(config.samplesDir).isEqualTo(File(workDir, "samples"))
        assertThat(config.outputDir).isEqualTo(defaultOut)
        assertThat(config.models).isEqualTo(EvaluationConfig.DEFAULT_MODELS)
        assertThat(config.reasoningEffort).isEqualTo(AiSettings.DEFAULT_REASONING_EFFORT)
        assertThat(config.transcriptionModel).isEqualTo(AiSettings.DEFAULT_TRANSCRIPTION_MODEL)
        assertThat(config.sampleLimit).isNull()
        assertThat(config.reuseExportTranscript).isFalse()
    }

    @Test
    fun gradlePropertiesOverrideEnvironmentVariables() {
        val props = mapOf(
            "eval.models" to "gpt-5-nano, gpt-6-luna, gpt-5-mini, gpt-6-luna",
            "eval.effort" to "medium",
            "eval.limit" to "5",
            "eval.reuseTranscript" to "true",
            "eval.samplesDir" to "custom-samples"
        )
        val env = mapOf(
            "EVAL_MODELS" to "gpt-5-mini",
            "EVAL_REASONING_EFFORT" to "high",
            "EVAL_TRANSCRIPTION_MODEL" to "gpt-4o-mini-transcribe",
            "EVAL_LIMIT" to "20",
            "EVAL_OUTPUT_DIR" to "/tmp/eval-out"
        )

        val config = EvaluationConfig.resolve(
            workingDir = workDir,
            defaultOutputDir = defaultOut,
            properties = props::get,
            env = env::get
        )

        assertThat(config.models).containsExactly("gpt-5-nano", "gpt-6-luna", "gpt-5-mini")
        assertThat(config.reasoningEffort).isEqualTo("medium")
        assertThat(config.transcriptionModel).isEqualTo("gpt-4o-mini-transcribe")
        assertThat(config.sampleLimit).isEqualTo(5)
        assertThat(config.reuseExportTranscript).isTrue()
        assertThat(config.samplesDir).isEqualTo(File(workDir, "custom-samples"))
        assertThat(config.outputDir).isEqualTo(File("/tmp/eval-out"))
    }

    @Test
    fun effortUnsetOrDefaultMapsToNull() {
        val unset = EvaluationConfig.resolve(workDir, defaultOut, properties = {
            if (it == "eval.effort") "unset" else null
        }, env = { null })
        val default = EvaluationConfig.resolve(workDir, defaultOut, properties = {
            if (it == "eval.effort") "default" else null
        }, env = { null })

        assertThat(unset.reasoningEffort).isNull()
        assertThat(default.reasoningEffort).isNull()
    }

    @Test
    fun invalidLimitAndBooleanThrowIllegalArgument() {
        assertFailure {
            EvaluationConfig.resolve(workDir, defaultOut, properties = {
                if (it == "eval.limit") "0" else null
            }, env = { null })
        }.isInstanceOf<IllegalArgumentException>()

        assertFailure {
            EvaluationConfig.resolve(workDir, defaultOut, properties = {
                if (it == "eval.limit") "diez" else null
            }, env = { null })
        }.isInstanceOf<IllegalArgumentException>()

        assertFailure {
            EvaluationConfig.resolve(workDir, defaultOut, properties = {
                if (it == "eval.reuseTranscript") "talvez" else null
            }, env = { null })
        }.isInstanceOf<IllegalArgumentException>()
    }

    @Test
    fun readApiKeyTrimsAndIgnoresBlankValues() {
        assertThat(EvaluationConfig.readApiKey { "  sk-abc  " }).isEqualTo("sk-abc")
        assertThat(EvaluationConfig.readApiKey { "   " }).isNull()
        assertThat(EvaluationConfig.readApiKey { null }).isNull()
    }
}
