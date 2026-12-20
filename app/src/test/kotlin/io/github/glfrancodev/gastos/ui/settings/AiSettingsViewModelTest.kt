package io.github.glfrancodev.gastos.ui.settings

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import io.github.glfrancodev.gastos.processing.ProcessingTrigger
import io.github.glfrancodev.gastos.processing.openai.ExtractionRequest
import io.github.glfrancodev.gastos.processing.openai.ExtractionResult
import io.github.glfrancodev.gastos.processing.openai.FakeOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.processing.openai.TranscriptionRequest
import io.github.glfrancodev.gastos.processing.openai.TranscriptionResult
import io.github.glfrancodev.gastos.settings.AiSettingsStore
import io.github.glfrancodev.gastos.settings.ApiKeyRepository
import io.github.glfrancodev.gastos.settings.ApiKeyStatus
import io.github.glfrancodev.gastos.settings.FakeKeyCipher
import io.github.glfrancodev.gastos.settings.createSettingsDataStore
import java.io.File
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AiSettingsViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val client = FakeOpenAiClient()
    private var processingRequests = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): Triple<AiSettingsViewModel, ApiKeyRepository, AiSettingsStore> {
        val dataStore = createSettingsDataStore(backgroundScope) { File(tempFolder.root, "vm.preferences_pb") }
        val keys = ApiKeyRepository(dataStore, FakeKeyCipher(), testDispatcher)
        val store = AiSettingsStore(dataStore)
        val vm = AiSettingsViewModel(keys, store, client, ProcessingTrigger { processingRequests++ })
        backgroundScope.launch { vm.uiState.collect {} }
        return Triple(vm, keys, store)
    }

    /** Dispara la prueba y espera un resultado distinto de [previous] (el DataStore corre en otro hilo). */
    private suspend fun AiSettingsViewModel.stateAfterTest(
        previous: ConnectionState = ConnectionState.Idle
    ): ConnectionState {
        onTestConnection()
        return uiState
            .first {
                it.connection != previous && it.connection != ConnectionState.Idle &&
                    it.connection != ConnectionState.Testing
            }
            .connection
    }

    @Test
    fun `saving a key exposes only its last four and deleting clears it`() = runTest(testDispatcher) {
        val (vm, _, _) = viewModel()

        vm.onSaveKey("sk-test-abcd")
        val saved = vm.uiState.first { it.apiKey.loaded }
        assertThat(saved.apiKey).isEqualTo(ApiKeyStatus(true, "abcd"))
        assertThat(saved.toString().contains("sk-test")).isFalse()
        advanceUntilIdle()
        assertThat(processingRequests, name = "procesamiento pedido al guardar la key").isEqualTo(1)

        vm.onDeleteKey()
        assertThat(vm.uiState.first { it.isLoaded && !it.apiKey.loaded }.apiKey).isEqualTo(ApiKeyStatus.NONE)
    }

    @Test
    fun `blank key marks the save as failed`() = runTest(testDispatcher) {
        val (vm, _, _) = viewModel()

        vm.onSaveKey("  ")

        assertThat(vm.uiState.first { it.keySaveFailed }.keySaveFailed).isEqualTo(true)
        advanceUntilIdle()
        assertThat(processingRequests).isEqualTo(0)
    }

    @Test
    fun `successful test uses the saved extraction model and effort with a fixed text`() = runTest(testDispatcher) {
        val (vm, keys, store) = viewModel()
        keys.save("sk-test-abcd")
        store.setModels("gpt-6.1-terra", "gpt-transcribe")
        store.setReasoningEffort("medium")
        client.enqueueExtraction(JsonObject(emptyMap()))

        assertThat(vm.stateAfterTest()).isEqualTo(ConnectionState.Success)

        val call = client.extractionCalls.single()
        assertThat(call.model).isEqualTo("gpt-6.1-terra")
        assertThat(call.reasoningEffort).isEqualTo("medium")
        assertThat(call.input).isEqualTo(AiSettingsViewModel.TEST_INPUT)
        assertThat(call.maxOutputTokens).isEqualTo(256)
    }

    private fun failure(reason: ConnectionFailure, detail: String? = null) = ConnectionState.Failure(reason, detail)

    @Test
    fun `each OpenAI error becomes its own failure state`() = runTest(testDispatcher) {
        val (vm, _, _) = viewModel()
        // Dos casos seguidos con el mismo resultado no se distinguirían: se intercalan con otro distinto.
        val maxTokens = OpenAiException.Incomplete("max_output_tokens") to ConnectionState.Success
        val cases =
            listOf(
                OpenAiException.MissingApiKey() to failure(ConnectionFailure.MISSING_KEY),
                OpenAiException.InvalidApiKeyFormat() to failure(ConnectionFailure.INVALID_KEY_FORMAT),
                OpenAiException.Unauthorized(401) to failure(ConnectionFailure.UNAUTHORIZED),
                OpenAiException.QuotaExceeded() to failure(ConnectionFailure.QUOTA_EXCEEDED),
                OpenAiException.Unauthorized(403) to failure(ConnectionFailure.UNAUTHORIZED),
                OpenAiException.RateLimited(5.seconds) to failure(ConnectionFailure.RATE_LIMITED),
                OpenAiException.Network(null) to failure(ConnectionFailure.NETWORK),
                OpenAiException.Timeout(null) to failure(ConnectionFailure.TIMEOUT),
                OpenAiException.Server(503) to failure(ConnectionFailure.SERVER),
                OpenAiException.BadRequest(404, "no model") to failure(ConnectionFailure.MODEL_NOT_FOUND),
                OpenAiException.BadRequest(400, "bad effort") to failure(ConnectionFailure.REJECTED, "bad effort"),
                OpenAiException.InvalidJson() to failure(ConnectionFailure.UNEXPECTED),
                maxTokens,
                OpenAiException.ResponseFailed("server_error") to failure(ConnectionFailure.UNEXPECTED),
                maxTokens,
                OpenAiException.ModelRefusal("no") to failure(ConnectionFailure.UNEXPECTED),
                maxTokens,
                OpenAiException.Incomplete("content_filter") to failure(ConnectionFailure.UNEXPECTED),
                maxTokens,
                OpenAiException.Incomplete(null) to failure(ConnectionFailure.UNEXPECTED)
            )

        var previous: ConnectionState = ConnectionState.Idle
        cases.forEach { (error, expected) ->
            client.enqueueExtractionFailure(error)
            previous = vm.stateAfterTest(previous)
            assertThat(previous).isEqualTo(expected)
        }
    }

    @Test
    fun `changing the key or the settings resets the previous test result`() = runTest(testDispatcher) {
        val (vm, _, _) = viewModel()
        client.enqueueExtractionFailure(OpenAiException.Network(null))
        vm.stateAfterTest()

        vm.onSelectEffort("high")

        val state = vm.uiState.first { it.settings.reasoningEffort == "high" }
        assertThat(state.connection).isEqualTo(ConnectionState.Idle)
    }

    @Test
    fun `saving the models or the effort asks to process again`() = runTest(testDispatcher) {
        val (vm, _, _) = viewModel()

        vm.onSaveModels("gpt-x", "whisper-x")
        vm.onSelectEffort("high")
        vm.uiState.first { it.settings.reasoningEffort == "high" && it.settings.extractionModel == "gpt-x" }
        advanceUntilIdle()

        assertThat(processingRequests, name = "procesamiento pedido al cambiar modelos y esfuerzo").isEqualTo(2)
    }

    /** Cliente que se queda esperando en `extract` hasta que el test lo suelta. */
    private class GatedClient(private val failure: Exception? = null) : OpenAiClient {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0

        override suspend fun transcribe(request: TranscriptionRequest): TranscriptionResult = error("no se usa")

        override suspend fun extract(request: ExtractionRequest): ExtractionResult {
            calls++
            started.complete(Unit)
            release.await()
            failure?.let { throw it }
            return ExtractionResult(JsonObject(emptyMap()))
        }
    }

    private fun TestScope.viewModelWith(gated: OpenAiClient): AiSettingsViewModel {
        val dataStore = createSettingsDataStore(backgroundScope) { File(tempFolder.root, "gated.preferences_pb") }
        val vm =
            AiSettingsViewModel(
                ApiKeyRepository(dataStore, FakeKeyCipher(), testDispatcher),
                AiSettingsStore(dataStore),
                gated
            )
        backgroundScope.launch { vm.uiState.collect {} }
        return vm
    }

    @Test
    fun `a second tap while a test is running does not start another call`() = runTest(testDispatcher) {
        val gated = GatedClient()
        val vm = viewModelWith(gated)

        vm.onTestConnection()
        gated.started.await()
        vm.onTestConnection()
        gated.release.complete(Unit)

        assertThat(vm.uiState.first { it.connection == ConnectionState.Success }.connection)
            .isEqualTo(ConnectionState.Success)
        assertThat(gated.calls).isEqualTo(1)
    }

    @Test
    fun `leaving the screen cancels the test and a late result does not overwrite the state`() =
        runTest(testDispatcher) {
            val gated = GatedClient()
            val vm = viewModelWith(gated)

            vm.onTestConnection()
            gated.started.await()
            assertThat(vm.uiState.first { it.connection == ConnectionState.Testing }.connection)
                .isEqualTo(ConnectionState.Testing)

            vm.onScreenLeft()
            gated.release.complete(Unit)
            testScheduler.advanceUntilIdle()

            assertThat(vm.uiState.first { it.isLoaded }.connection).isEqualTo(ConnectionState.Idle)
        }

    @Test
    fun `a configuration change does not cancel a test in flight`() = runTest(testDispatcher) {
        val gated = GatedClient()
        val vm = viewModelWith(gated)

        vm.onTestConnection()
        gated.started.await()
        // Rotar la pantalla no llama a onScreenLeft: el ViewModel sigue vivo y la prueba termina.
        gated.release.complete(Unit)

        assertThat(vm.uiState.first { it.connection == ConnectionState.Success }.connection)
            .isEqualTo(ConnectionState.Success)
    }

    @Test
    fun `saving the key cancels a test in flight and allows a new one`() = runTest(testDispatcher) {
        val gated = GatedClient()
        val vm = viewModelWith(gated)

        vm.onTestConnection()
        gated.started.await()
        vm.onSaveKey("sk-test-abcd")
        gated.release.complete(Unit)
        testScheduler.advanceUntilIdle()

        val state = vm.uiState.first { it.apiKey.loaded }
        assertThat(state.connection).isEqualTo(ConnectionState.Idle)

        vm.onTestConnection()
        assertThat(vm.uiState.first { it.connection == ConnectionState.Success }.connection)
            .isEqualTo(ConnectionState.Success)
        assertThat(gated.calls).isEqualTo(2)
    }

    @Test
    fun `an unexpected exception becomes an unexpected failure instead of hanging`() = runTest(testDispatcher) {
        val gated = GatedClient(failure = IllegalStateException("boom"))
        val vm = viewModelWith(gated)
        gated.release.complete(Unit)

        vm.onTestConnection()

        assertThat(vm.uiState.first { it.connection is ConnectionState.Failure }.connection)
            .isEqualTo(failure(ConnectionFailure.UNEXPECTED))
    }
}
