package io.github.glfrancodev.gastos.ui.export

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.export.CaptureExporter
import java.io.File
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
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ExportViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var database: GastosDatabase
    private lateinit var fileStore: DiskFileStore
    private lateinit var repository: CaptureRepository
    private lateinit var exportDir: File

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room.inMemoryDatabaseBuilder(context, GastosDatabase::class.java).allowMainThreadQueries().build()
        fileStore = DiskFileStore(tmp.newFolder("files"), testDispatcher)
        repository = CaptureRepository(database, fileStore)
        exportDir = File(tmp.root, "cache/exports")
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(dir: File = exportDir) =
        ExportViewModel(repository, CaptureExporter(fileStore, dir, ioDispatcher = testDispatcher))

    private suspend fun addCapture(id: String) {
        fileStore.write(FileKind.AUDIO, "$id.m4a", byteArrayOf(1, 2, 3))
        repository.create(CaptureDraft(id = id, createdAtMs = 1_000L, audioFile = "$id.m4a", audioDurationMs = 1_000))
    }

    /** Espera (sin leer `value` a ciegas: Room emite desde su propio hilo) a que el estado cumpla [predicate]. */
    private suspend fun ExportViewModel.awaitState(predicate: (ExportUiState) -> Boolean): ExportUiState =
        uiState.first(predicate)

    private suspend fun TestScope.exportAndAwaitReady(vm: ExportViewModel): ExportPhase.ReadyToShare {
        vm.onExportClicked()
        advanceUntilIdle()
        return vm.awaitState { it.phase is ExportPhase.ReadyToShare }.phase as ExportPhase.ReadyToShare
    }

    @Test
    fun startsLoadingThenShowsTheCaptureCount() = runTest(testDispatcher) {
        val vm = viewModel()
        assertThat(vm.uiState.value.captureCount).isEqualTo(null)
        backgroundScope.launch { vm.uiState.collect {} }
        assertThat(vm.awaitState { it.captureCount != null }.captureCount).isEqualTo(0)

        addCapture("c1")
        addCapture("c2")

        assertThat(vm.awaitState { it.captureCount == 2 }.phase).isEqualTo(ExportPhase.Idle)
    }

    @Test
    fun exportGoesToReadyToShareThenSharingThenIdleAndDeletesTheZip() = runTest(testDispatcher) {
        addCapture("c1")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }

        val zip = exportAndAwaitReady(vm).file
        assertThat(zip.exists()).isTrue()
        assertThat(zip.parentFile).isEqualTo(exportDir)

        vm.onShareLaunched()
        assertThat(vm.awaitState { it.phase is ExportPhase.Sharing }.phase).isInstanceOf(ExportPhase.Sharing::class)
        assertThat(zip.exists()).isTrue()

        // Volver a la app libera el botón pero NO borra el zip (Drive sube la URI después).
        vm.onResumed()
        advanceUntilIdle()
        assertThat(vm.awaitState { it.phase == ExportPhase.Idle }.phase).isEqualTo(ExportPhase.Idle)
        assertThat(zip.exists()).isTrue()
    }

    @Test
    fun clicksWhileExportingOrSharingAreIgnored() = runTest(testDispatcher) {
        addCapture("c1")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }

        vm.onExportClicked()
        vm.onExportClicked() // durante Exporting: se ignora (no lanza una segunda exportación)
        advanceUntilIdle()
        val ready = vm.awaitState { it.phase is ExportPhase.ReadyToShare }.phase as ExportPhase.ReadyToShare
        assertThat(exportDir.listFiles()!!.toList()).isEqualTo(listOf(ready.file))

        vm.onShareLaunched()
        vm.onExportClicked() // durante Sharing: se ignora
        advanceUntilIdle()
        assertThat(vm.awaitState { it.phase is ExportPhase.Sharing }.phase).isEqualTo(ExportPhase.Sharing(ready.file))
        assertThat(ready.file.exists()).isTrue()
    }

    @Test
    fun leavingTheScreenWhileExportingCancelsAndLeavesNothing() = runTest(testDispatcher) {
        addCapture("c1")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }

        vm.onExportClicked()
        vm.onScreenLeft()
        advanceUntilIdle()

        assertThat(vm.awaitState { it.phase == ExportPhase.Idle }.omittedFiles).isEqualTo(0)
        assertThat(exportDir.listFiles()?.toList().orEmpty().isEmpty()).isTrue()
    }

    @Test
    fun leavingTheScreenWithAnUnsharedZipDeletesItAndGoesIdle() = runTest(testDispatcher) {
        addCapture("c1")
        fileStore.delete(FileKind.AUDIO, "c1.m4a")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        val zip = exportAndAwaitReady(vm).file

        vm.onScreenLeft()
        advanceUntilIdle()

        val state = vm.awaitState { it.phase == ExportPhase.Idle }
        assertThat(state.omittedFiles).isEqualTo(0)
        assertThat(zip.exists()).isFalse()
    }

    @Test
    fun leavingTheScreenWhileSharingKeepsTheZipForDeferredUploads() = runTest(testDispatcher) {
        addCapture("c1")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        val zip = exportAndAwaitReady(vm).file
        vm.onShareLaunched()

        vm.onScreenLeft()
        advanceUntilIdle()

        assertThat(vm.awaitState { it.phase == ExportPhase.Idle }.phase).isEqualTo(ExportPhase.Idle)
        assertThat(zip.exists()).isTrue()
    }

    @Test
    fun enteringTheScreenDeletesOnlyOldZips() = runTest(testDispatcher) {
        exportDir.mkdirs()
        val old = File(exportDir, "old.zip").apply { writeText("x") }
        val fresh = File(exportDir, "fresh.zip").apply { writeText("x") }
        old.setLastModified(System.currentTimeMillis() - 2 * 60 * 60 * 1000L)

        viewModel()
        advanceUntilIdle()

        assertThat(old.exists()).isFalse()
        assertThat(fresh.exists()).isTrue()
    }

    @Test
    fun resumingWithoutSharingKeepsTheZipAndAnExtraClickWhileReadyIsIgnored() = runTest(testDispatcher) {
        addCapture("c1")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        val ready = exportAndAwaitReady(vm)

        vm.onResumed()
        vm.onExportClicked()
        advanceUntilIdle()

        assertThat(vm.awaitState { true }.phase).isEqualTo(ready)
        assertThat(ready.file.exists()).isTrue()
    }

    @Test
    fun omittedFilesAreReported() = runTest(testDispatcher) {
        addCapture("c1")
        fileStore.delete(FileKind.AUDIO, "c1.m4a")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }

        exportAndAwaitReady(vm)

        assertThat(vm.awaitState { true }.omittedFiles).isEqualTo(1)
    }

    @Test
    fun failureShowsErrorAndAllowsRetry() = runTest(testDispatcher) {
        addCapture("c1")
        // Un archivo donde debería estar la carpeta de exportación: no se puede crear.
        val blocked = tmp.newFile("blocked")
        val vm = viewModel(File(blocked, "exports"))
        backgroundScope.launch { vm.uiState.collect {} }

        vm.onExportClicked()
        advanceUntilIdle()
        assertThat(vm.awaitState { it.phase == ExportPhase.Failed }.phase).isEqualTo(ExportPhase.Failed)

        // Se destraba el problema y el reintento funciona.
        assertThat(blocked.delete()).isTrue()
        vm.onExportClicked()
        advanceUntilIdle()
        val ready = vm.awaitState { it.phase is ExportPhase.ReadyToShare }.phase as ExportPhase.ReadyToShare
        assertThat(ready.file.exists()).isTrue()
    }

    @Test
    fun shareUnavailableFailsAndDeletesTheZip() = runTest(testDispatcher) {
        addCapture("c1")
        val vm = viewModel()
        backgroundScope.launch { vm.uiState.collect {} }
        val zip = exportAndAwaitReady(vm).file

        vm.onShareUnavailable()
        advanceUntilIdle()

        assertThat(vm.awaitState { it.phase == ExportPhase.Failed }.phase).isEqualTo(ExportPhase.Failed)
        assertThat(zip.exists()).isFalse()
    }
}
