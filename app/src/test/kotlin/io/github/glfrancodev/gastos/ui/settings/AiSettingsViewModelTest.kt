package io.github.glfrancodev.gastos.ui.settings

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import io.github.glfrancodev.gastos.processing.openai.FakeOpenAiClient
import io.github.glfrancodev.gastos.processing.openai.OpenAiException
import io.github.glfrancodev.gastos.settings.AiSettingsStore
import io.github.glfrancodev.gastos.settings.ApiKeyRepository
import io.github.glfrancodev.gastos.settings.ApiKeyStatus
import io.github.glfrancodev.gastos.settings.FakeKeyCipher
import io.github.glfrancodev.gastos.settings.createSettingsDataStore
import java.io.File
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
        val vm = AiSettingsViewModel(keys, store, client)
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

        vm.onDeleteKey()
        assertThat(vm.uiState.first { it.isLoaded && !it.apiKey.loaded }.apiKey).isEqualTo(ApiKeyStatus.NONE)
    }

    @Test
    fun `blank key marks the save as failed`() = runTest(testDispatcher) {
        val (vm, _, _) = viewModel()

        vm.onSaveKey("  ")

        assertThat(vm.uiState.first { it.keySaveFailed }.keySaveFailed).isEqualTo(true)
    }

    @Test
    fun `successful test uses the saved extraction model and effort with a fixed text`() = runTest(testDispatcher) {
        val (vm, keys, store) = viewModel()
        keys.save("sk-test-abcd")
        store.setModels("gpt-5-mini", "gpt-transcribe")
        store.setReasoningEffort("medium")
        client.enqueueExtraction(JsonObject(emptyMap()))

        assertThat(vm.stateAfterTest()).isEqualTo(ConnectionState.Success)

        val call = client.extractionCalls.single()
        assertThat(call.model).isEqualTo("gpt-5-mini")
        assertThat(call.reasoningEffort).isEqualTo("medium")
        assertThat(call.input).isEqualTo(AiSettingsViewModel.TEST_INPUT)
        assertThat(call.maxOutputTokens).isEqualTo(256)
    }

    private fun failure(reason: ConnectionFailure, detail: String? = null) = ConnectionState.Failure(reason, detail)

    @Test
    fun `each OpenAI error becomes its own failure state`() = runTest(testDispatcher) {
        val (vm, _, _) = viewModel()
        val cases =
            listOf(
                OpenAiException.MissingApiKey() to failure(ConnectionFailure.MISSING_KEY),
                OpenAiException.InvalidApiKeyFormat() to failure(ConnectionFailure.INVALID_KEY_FORMAT),
                OpenAiException.Unauthorized(401) to failure(ConnectionFailure.UNAUTHORIZED),
                OpenAiException.QuotaExceeded() to failure(ConnectionFailure.QUOTA_EXCEEDED),
                OpenAiException.RateLimited(5.seconds) to failure(ConnectionFailure.RATE_LIMITED),
                OpenAiException.Network(null) to failure(ConnectionFailure.NETWORK),
                OpenAiException.Timeout(null) to failure(ConnectionFailure.TIMEOUT),
                OpenAiException.Server(503) to failure(ConnectionFailure.SERVER),
                OpenAiException.BadRequest(404, "no model") to failure(ConnectionFailure.MODEL_NOT_FOUND),
                OpenAiException.BadRequest(400, "bad effort") to failure(ConnectionFailure.REJECTED, "bad effort"),
                OpenAiException.InvalidJson() to failure(ConnectionFailure.UNEXPECTED),
                OpenAiException.Incomplete("max_output_tokens") to ConnectionState.Success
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
}
