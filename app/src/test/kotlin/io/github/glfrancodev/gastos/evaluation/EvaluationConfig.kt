package io.github.glfrancodev.gastos.evaluation

import io.github.glfrancodev.gastos.settings.AiSettings
import java.io.File

/** Modelos y esfuerzo de razonamiento a usar en una corrida del arnés. */
data class EvaluationModelSettings(
    val models: List<String> = EvaluationConfig.DEFAULT_MODELS,
    val reasoningEffort: String? = AiSettings.DEFAULT_REASONING_EFFORT,
    val transcriptionModel: String = AiSettings.DEFAULT_TRANSCRIPTION_MODEL
) {
    init {
        require(models.isNotEmpty()) { "Tenés que indicar al menos un modelo de extracción" }
        require(transcriptionModel.isNotBlank()) { "El modelo de transcripción no puede estar vacío" }
    }
}

/**
 * Configuración de una corrida del arnés de evaluación.
 *
 * A propósito **no** contiene `OPENAI_API_KEY`: la clave se lee aparte desde la variable de entorno
 * solo para el encabezado `Authorization` y nunca entra en objetos imprimibles ni en el reporte.
 */
data class EvaluationConfig(
    val samplesDir: File,
    val outputDir: File,
    val modelSettings: EvaluationModelSettings = EvaluationModelSettings(),
    val sampleLimit: Int? = null,
    val reuseExportTranscript: Boolean = false,
    val pricingTable: ModelPricingTable = ModelPricingTable.DEFAULT
) {
    init {
        require(sampleLimit == null || sampleLimit > 0) { "El tope de muestras (eval.limit) debe ser mayor a 0" }
    }

    val models: List<String>
        get() = modelSettings.models

    val reasoningEffort: String?
        get() = modelSettings.reasoningEffort

    val transcriptionModel: String
        get() = modelSettings.transcriptionModel

    companion object {
        const val API_KEY_ENV = "OPENAI_API_KEY"
        const val DEFAULT_SAMPLES_DIR_NAME = "samples"

        /**
         * Modelos por defecto a comparar: los candidatos activos del plan (`gpt-6-luna` y
         * `gpt-5-mini`). `gpt-5-nano` figura dado de baja según #27, pero se puede agregar con
         * `-Peval.models=gpt-5-nano,gpt-6-luna,gpt-5-mini`.
         */
        val DEFAULT_MODELS: List<String> = listOf("gpt-6-luna", "gpt-5-mini")

        private const val UNSET_EFFORT_KEYWORD = "unset"
        private const val DEFAULT_EFFORT_KEYWORD = "default"

        /**
         * Lee la API key exclusivamente de la variable de entorno [API_KEY_ENV] (nunca de
         * propiedades `-P` ni argumentos de línea de comandos).
         */
        fun readApiKey(env: (String) -> String? = System::getenv): String? = env(API_KEY_ENV)?.trim()?.ifEmpty { null }

        /**
         * Arma la configuración combinando propiedades de Gradle (`-Peval.*`, propagadas como
         * propiedades del sistema) y variables de entorno (`EVAL_*`). Las propiedades `-P` tienen
         * prioridad sobre las variables de entorno.
         */
        fun resolve(
            workingDir: File,
            defaultOutputDir: File,
            properties: (String) -> String? = System::getProperty,
            env: (String) -> String? = System::getenv
        ): EvaluationConfig {
            fun option(propKey: String, envKey: String): String? =
                properties(propKey)?.trim()?.ifEmpty { null } ?: env(envKey)?.trim()?.ifEmpty { null }

            val samplesDir = resolvePath(
                raw = option("eval.samplesDir", "EVAL_SAMPLES_DIR"),
                baseDir = workingDir,
                default = File(workingDir, DEFAULT_SAMPLES_DIR_NAME)
            )
            val outputDir = resolvePath(
                raw = option("eval.outputDir", "EVAL_OUTPUT_DIR"),
                baseDir = workingDir,
                default = defaultOutputDir
            )
            val modelSettings = EvaluationModelSettings(
                models = parseModels(option("eval.models", "EVAL_MODELS")),
                reasoningEffort = parseEffort(option("eval.effort", "EVAL_REASONING_EFFORT")),
                transcriptionModel = option("eval.transcriptionModel", "EVAL_TRANSCRIPTION_MODEL")
                    ?: AiSettings.DEFAULT_TRANSCRIPTION_MODEL
            )
            val limit = parseLimit(option("eval.limit", "EVAL_LIMIT"))
            val reuseTranscript = parseBoolean(option("eval.reuseTranscript", "EVAL_REUSE_TRANSCRIPT"))
            val pricing = ModelPricingTable.parseOverrides(option("eval.prices", "EVAL_PRICES"))

            return EvaluationConfig(
                samplesDir = samplesDir,
                outputDir = outputDir,
                modelSettings = modelSettings,
                sampleLimit = limit,
                reuseExportTranscript = reuseTranscript,
                pricingTable = pricing
            )
        }

        private fun resolvePath(raw: String?, baseDir: File, default: File): File {
            if (raw == null) return default
            val file = File(raw)
            return if (file.isAbsolute) file else File(baseDir, raw)
        }

        private fun parseModels(raw: String?): List<String> {
            if (raw == null) return DEFAULT_MODELS
            val parsed = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            require(parsed.isNotEmpty()) { "eval.models no puede quedar vacío" }
            return parsed
        }

        private fun parseEffort(raw: String?): String? {
            if (raw == null) return AiSettings.DEFAULT_REASONING_EFFORT
            return when (raw.lowercase()) {
                UNSET_EFFORT_KEYWORD, DEFAULT_EFFORT_KEYWORD -> null
                else -> raw
            }
        }

        private fun parseLimit(raw: String?): Int? {
            if (raw == null) return null
            val parsed = raw.toIntOrNull()
                ?: throw IllegalArgumentException("eval.limit debe ser un entero positivo")
            require(parsed > 0) { "eval.limit debe ser mayor a 0" }
            return parsed
        }

        private fun parseBoolean(raw: String?): Boolean {
            if (raw == null) return false
            return when (raw.lowercase()) {
                "true", "1", "yes", "si", "sí" -> true
                "false", "0", "no" -> false
                else -> throw IllegalArgumentException("eval.reuseTranscript debe ser true o false")
            }
        }
    }
}
