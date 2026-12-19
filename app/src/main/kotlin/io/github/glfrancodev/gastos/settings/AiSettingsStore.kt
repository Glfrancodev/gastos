package io.github.glfrancodev.gastos.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * Modelos y esfuerzo de razonamiento de la IA (Ajustes → IA). El worker de procesamiento (tarea 7)
 * lee esto con `settings.first()` en cada corrida.
 *
 * @property extractionModel modelo para `POST /v1/responses`.
 * @property transcriptionModel modelo para `POST /v1/audio/transcriptions`.
 * @property reasoningEffort valor de `reasoning.effort` para la extracción.
 */
data class AiSettings(
    val extractionModel: String = DEFAULT_EXTRACTION_MODEL,
    val transcriptionModel: String = DEFAULT_TRANSCRIPTION_MODEL,
    val reasoningEffort: String = DEFAULT_REASONING_EFFORT
) {
    companion object {
        /**
         * `gpt-6-luna`: "el modelo más eficiente para tareas enfocadas y de alto volumen" (US$0,10 por
         * millón de tokens de entrada, US$0,50 de salida), con salidas estructuradas y Responses API. Es el
         * candidato barato del plan que sigue vigente: `gpt-5-nano` figura como dado de baja en la
         * documentación de OpenAI. El ADR 0006 (arnés de evaluación) confirma o cambia este valor.
         */
        const val DEFAULT_EXTRACTION_MODEL = "gpt-6-luna"

        /**
         * `gpt-transcribe`: el modelo recomendado por OpenAI para transcribir; reemplaza a
         * `gpt-4o-mini-transcribe`, `gpt-4o-transcribe` y `whisper-1`, que se retiran el 2027-02-26.
         * Usa `languages` en lugar de `language` (ver `TranscriptionRequest.withLanguageHint`).
         */
        const val DEFAULT_TRANSCRIPTION_MODEL = "gpt-transcribe"

        /**
         * `low`: lo bajo que aceptan todos los modelos candidatos. `none` es más barato pero algunos modelos
         * de OpenAI lo rechazan con HTTP 400 y el plan prioriza la precisión de montos y categorías; con
         * `gpt-6-luna` el valor por defecto de la API es `medium`.
         */
        const val DEFAULT_REASONING_EFFORT = "low"

        /** Sugerencias para el campo del modelo de extracción. */
        val EXTRACTION_MODEL_SUGGESTIONS = listOf("gpt-6-luna", "gpt-6.1-terra")

        /** Sugerencias para el campo del modelo de transcripción. */
        val TRANSCRIPTION_MODEL_SUGGESTIONS = listOf("gpt-transcribe")

        /** Valores de `reasoning.effort` que se ofrecen; cuáles acepta cada modelo lo dice OpenAI. */
        val REASONING_EFFORTS = listOf("none", "low", "medium", "high")
    }
}

/** Persiste [AiSettings] en el DataStore de ajustes. Un valor en blanco vuelve al valor por defecto. */
class AiSettingsStore(private val dataStore: DataStore<Preferences>) {
    /** Configuración vigente, con los valores por defecto donde no haya nada guardado. */
    val settings: Flow<AiSettings> =
        dataStore.data
            .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
            .map { prefs ->
                AiSettings(
                    extractionModel = prefs[KEY_EXTRACTION_MODEL] ?: AiSettings.DEFAULT_EXTRACTION_MODEL,
                    transcriptionModel = prefs[KEY_TRANSCRIPTION_MODEL] ?: AiSettings.DEFAULT_TRANSCRIPTION_MODEL,
                    reasoningEffort = prefs[KEY_REASONING_EFFORT] ?: AiSettings.DEFAULT_REASONING_EFFORT
                )
            }

    /** Guarda los dos modelos de una vez; los en blanco vuelven al valor por defecto. */
    suspend fun setModels(extractionModel: String, transcriptionModel: String) {
        dataStore.edit { prefs ->
            prefs.setOrRemove(KEY_EXTRACTION_MODEL, extractionModel)
            prefs.setOrRemove(KEY_TRANSCRIPTION_MODEL, transcriptionModel)
        }
    }

    /** Guarda el esfuerzo de razonamiento; en blanco vuelve al valor por defecto. */
    suspend fun setReasoningEffort(effort: String) {
        dataStore.edit { prefs -> prefs.setOrRemove(KEY_REASONING_EFFORT, effort) }
    }

    private fun MutablePreferences.setOrRemove(key: Preferences.Key<String>, value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) remove(key) else set(key, clean)
    }

    companion object {
        internal val KEY_EXTRACTION_MODEL = stringPreferencesKey("ai_extraction_model")
        internal val KEY_TRANSCRIPTION_MODEL = stringPreferencesKey("ai_transcription_model")
        internal val KEY_REASONING_EFFORT = stringPreferencesKey("ai_reasoning_effort")

        fun from(context: Context): AiSettingsStore = AiSettingsStore(context.applicationContext.settingsDataStore)
    }
}
