package io.github.glfrancodev.gastos.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.glfrancodev.gastos.processing.ProcessingTrigger
import io.github.glfrancodev.gastos.processing.openai.ExtractionRequest
import io.github.glfrancodev.gastos.processing.openai.OpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.settings.AiSettings
import io.github.glfrancodev.gastos.settings.AiSettingsStore
import io.github.glfrancodev.gastos.settings.ApiKeyRepository
import io.github.glfrancodev.gastos.settings.ApiKeyStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Por qué falló "Probar conexión", en categorías que la pantalla traduce a lenguaje claro. */
enum class ConnectionFailure {
    MISSING_KEY,
    INVALID_KEY_FORMAT,
    UNAUTHORIZED,
    QUOTA_EXCEEDED,
    RATE_LIMITED,
    NETWORK,
    TIMEOUT,
    MODEL_NOT_FOUND,
    REJECTED,
    SERVER,
    UNEXPECTED
}

/** Resultado de "Probar conexión". */
sealed interface ConnectionState {
    data object Idle : ConnectionState

    data object Testing : ConnectionState

    /** La llamada funcionó: key válida, modelo existente y red andando. */
    data object Success : ConnectionState

    /** [detail] es el mensaje de OpenAI cuando rechazó el pedido (por ejemplo, un esfuerzo que el modelo no acepta). */
    data class Failure(val reason: ConnectionFailure, val detail: String? = null) : ConnectionState
}

/** Estado de Ajustes → Inteligencia artificial. Nunca contiene la API key completa. */
data class AiSettingsUiState(
    val apiKey: ApiKeyStatus = ApiKeyStatus.NONE,
    val settings: AiSettings = AiSettings(),
    val connection: ConnectionState = ConnectionState.Idle,
    val keySaveFailed: Boolean = false,
    val isLoaded: Boolean = false
)

/** Coordina la key, los modelos y "Probar conexión" (usa [OpenAiClient] con los modelos guardados). */
class AiSettingsViewModel(
    private val apiKeys: ApiKeyRepository,
    private val settingsStore: AiSettingsStore,
    private val client: OpenAiClient,
    private val processingTrigger: ProcessingTrigger = ProcessingTrigger {}
) : ViewModel() {
    private val connection = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    private val keySaveFailed = MutableStateFlow(false)

    val uiState: StateFlow<AiSettingsUiState> =
        combine(apiKeys.status, settingsStore.settings, connection, keySaveFailed) { key, settings, conn, failed ->
            AiSettingsUiState(key, settings, conn, failed, isLoaded = true)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = AiSettingsUiState()
        )

    private var testJob: Job? = null

    /**
     * Guarda la key cifrada. Si cambia la key, el resultado de la prueba anterior deja de valer. Con la
     * key guardada se procesan las capturas que esperaban (plan, sección 3, "Disparadores").
     */
    fun onSaveKey(rawKey: String) {
        cancelTest()
        viewModelScope.launch {
            val saved = apiKeys.save(rawKey)
            keySaveFailed.value = !saved
            if (saved) processingTrigger.requestProcessing()
        }
    }

    fun onDeleteKey() {
        cancelTest()
        keySaveFailed.value = false
        viewModelScope.launch {
            keySaveFailed.value = !apiKeys.clear()
        }
    }

    /** Un modelo corregido destraba las capturas frenadas por un pedido rechazado: se pide procesarlas. */
    fun onSaveModels(extractionModel: String, transcriptionModel: String) {
        cancelTest()
        viewModelScope.launch {
            settingsStore.setModels(extractionModel, transcriptionModel)
            processingTrigger.requestProcessing()
        }
    }

    fun onSelectEffort(effort: String) {
        cancelTest()
        viewModelScope.launch {
            settingsStore.setReasoningEffort(effort)
            processingTrigger.requestProcessing()
        }
    }

    /**
     * Se salió de la pantalla (no fue una rotación): el ViewModel vive con la Activity, así que hay que
     * cortar la llamada en vuelo a mano.
     */
    fun onScreenLeft() = cancelTest()

    private fun cancelTest() {
        testJob?.cancel()
        testJob = null
        connection.value = ConnectionState.Idle
    }

    /**
     * Hace una extracción mínima (texto fijo, esquema trivial y pocos tokens) con el modelo de
     * extracción y el esfuerzo guardados. Una respuesta cortada por `max_output_tokens` cuenta como
     * éxito: la key, el modelo y la red funcionaron. Otro motivo de `incomplete` es un fallo.
     */
    // Lo que no sea OpenAiException no debería pasar, pero la pantalla no puede quedar en "Probando…".
    @Suppress("TooGenericExceptionCaught")
    fun onTestConnection() {
        if (testJob?.isActive == true) return
        connection.value = ConnectionState.Testing
        testJob =
            viewModelScope.launch {
                val result =
                    try {
                        val settings = settingsStore.settings.first()
                        client.extract(testRequest(settings))
                        ConnectionState.Success
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: OpenAiException) {
                        failureFor(e)
                    } catch (_: Exception) {
                        ConnectionState.Failure(ConnectionFailure.UNEXPECTED)
                    }
                connection.value = result
            }
    }

    private fun testRequest(settings: AiSettings) = ExtractionRequest(
        model = settings.extractionModel,
        instructions = TEST_INSTRUCTIONS,
        input = TEST_INPUT,
        schemaName = "connection_test",
        schema =
            buildJsonObject {
                put("type", "object")
                putJsonObject("properties") { putJsonObject("ok") { put("type", "boolean") } }
                put("required", buildJsonArray { add(JsonPrimitive("ok")) })
                put("additionalProperties", false)
            },
        reasoningEffort = settings.reasoningEffort,
        maxOutputTokens = TEST_MAX_OUTPUT_TOKENS
    )

    private fun failureFor(error: OpenAiException): ConnectionState = when (error) {
        is OpenAiException.Incomplete ->
            if (error.reason == MAX_OUTPUT_TOKENS_REASON) {
                ConnectionState.Success
            } else {
                ConnectionState.Failure(ConnectionFailure.UNEXPECTED)
            }

        is OpenAiException.MissingApiKey -> ConnectionState.Failure(ConnectionFailure.MISSING_KEY)

        is OpenAiException.InvalidApiKeyFormat -> ConnectionState.Failure(ConnectionFailure.INVALID_KEY_FORMAT)

        is OpenAiException.Unauthorized -> ConnectionState.Failure(ConnectionFailure.UNAUTHORIZED)

        is OpenAiException.QuotaExceeded -> ConnectionState.Failure(ConnectionFailure.QUOTA_EXCEEDED)

        is OpenAiException.RateLimited -> ConnectionState.Failure(ConnectionFailure.RATE_LIMITED)

        is OpenAiException.Network -> ConnectionState.Failure(ConnectionFailure.NETWORK)

        is OpenAiException.Timeout -> ConnectionState.Failure(ConnectionFailure.TIMEOUT)

        is OpenAiException.Server -> ConnectionState.Failure(ConnectionFailure.SERVER)

        is OpenAiException.BadRequest ->
            if (error.httpStatus == HTTP_NOT_FOUND) {
                ConnectionState.Failure(ConnectionFailure.MODEL_NOT_FOUND)
            } else {
                ConnectionState.Failure(ConnectionFailure.REJECTED, error.apiMessage)
            }

        else -> ConnectionState.Failure(ConnectionFailure.UNEXPECTED)
    }

    companion object {
        private const val STOP_TIMEOUT_MS = 5_000L
        private const val HTTP_NOT_FOUND = 404
        private const val MAX_OUTPUT_TOKENS_REASON = "max_output_tokens"
        private const val TEST_MAX_OUTPUT_TOKENS = 256

        /** Texto fijo de la prueba: nada de la persona ni de sus gastos sale en esta llamada. */
        internal const val TEST_INSTRUCTIONS = "Prueba de conexión. Respondé con ok en true."
        internal const val TEST_INPUT = "ping"

        fun factory(
            apiKeys: ApiKeyRepository,
            settingsStore: AiSettingsStore,
            client: OpenAiClient,
            processingTrigger: ProcessingTrigger
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { AiSettingsViewModel(apiKeys, settingsStore, client, processingTrigger) }
        }
    }
}
