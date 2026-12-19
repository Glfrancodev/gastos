package io.github.glfrancodev.gastos.ui.captures

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.FakeFileStore
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.settings.AppLabelResolver
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

class CapturesFormattingTest {
    @Test
    fun resolvesOriginFromInstalledAppsKnownBanksOrPackageAndCash() {
        val installed = mapOf("com.custom.bank" to "Mi Banco", "com.bancosol.altoke" to "Altoke")

        assertThat(resolveCaptureOrigin(null, installed)).isEqualTo(CaptureOrigin.Cash)
        assertThat(resolveCaptureOrigin("  ", installed)).isEqualTo(CaptureOrigin.Cash)
        assertThat(resolveCaptureOrigin("com.custom.bank", installed))
            .isEqualTo(CaptureOrigin.Bank("Mi Banco"))
        assertThat(resolveCaptureOrigin("com.bancosol.altoke", installed))
            .isEqualTo(CaptureOrigin.Bank("Altoke"))
        assertThat(resolveCaptureOrigin("com.bcp.bo.wallet", installed))
            .isEqualTo(CaptureOrigin.Bank("Yape Bolivia"))
        assertThat(resolveCaptureOrigin("com.uninstalled.bank", installed))
            .isEqualTo(CaptureOrigin.Bank("com.uninstalled.bank"))
    }

    @Test
    fun formatsDateTimeInLaPazTimezone() {
        // 2026-12-19T19:30:00Z is 15:30 in America/La_Paz (UTC-4).
        val epochMs = Instant.parse("2026-12-19T19:30:00Z").toEpochMilli()
        val capture = Capture(id = "c1", createdAt = epochMs)
        assertThat(formatCaptureDateTime(capture)).isEqualTo("19/12/2026 · 15:30")
    }

    @Test
    fun formatsAudioDurationInSeconds() {
        assertThat(formatAudioDurationSeconds(0L)).isNull()
        assertThat(formatAudioDurationSeconds(-100L)).isNull()
        assertThat(formatAudioDurationSeconds(400L)).isEqualTo(1)
        assertThat(formatAudioDurationSeconds(7_200L)).isEqualTo(7)
        assertThat(formatAudioDurationSeconds(7_600L)).isEqualTo(8)
    }
}

private class FakeCaptureAudioPlayer : CaptureAudioPlayer {
    var shouldFailStart: Boolean = false
    var stopCount: Int = 0
    val playedFiles = mutableListOf<File>()
    var activeOnCompletion: (() -> Unit)? = null
    var activeOnError: (() -> Unit)? = null

    override fun play(file: File, onCompletion: () -> Unit, onError: () -> Unit): Boolean {
        if (shouldFailStart) {
            onError()
            return false
        }
        playedFiles += file
        activeOnCompletion = onCompletion
        activeOnError = onError
        return true
    }

    override fun stop() {
        stopCount += 1
        activeOnCompletion = null
        activeOnError = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CapturesViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var database: GastosDatabase
    private lateinit var fileStore: FakeFileStore
    private lateinit var repository: CaptureRepository
    private lateinit var audioPlayer: FakeCaptureAudioPlayer

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database =
            Room.inMemoryDatabaseBuilder(context, GastosDatabase::class.java).allowMainThreadQueries().build()
        fileStore = FakeFileStore()
        repository = CaptureRepository(database, fileStore)
        audioPlayer = FakeCaptureAudioPlayer()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        labels: Map<String, String> = mapOf("com.bancosol.altoke" to "Altoke"),
        onResolve: (String) -> Unit = {}
    ): CapturesViewModel = CapturesViewModel(
        captureRepository = repository,
        fileStore = fileStore,
        appLabelResolver =
            AppLabelResolver { pkg ->
                onResolve(pkg)
                labels[pkg]
            },
        audioPlayer = audioPlayer
    )

    @Test
    fun emitsEmptyListThenCapturesWithOriginTimestampAndStatus() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        assertThat(viewModel.uiState.first { !it.isLoading }.items).isEmpty()

        repository.create(
            CaptureDraft(
                id = "cash-1",
                createdAtMs = Instant.parse("2026-12-19T14:00:00Z").toEpochMilli(),
                sourcePackage = "com.whatsapp",
                audioFile = "cash-1.m4a",
                audioDurationMs = 5_000L
            )
        )
        repository.create(
            CaptureDraft(
                id = "bank-1",
                createdAtMs = Instant.parse("2026-12-19T19:30:00Z").toEpochMilli(),
                sourcePackage = "com.bancosol.altoke",
                bankAppId = "com.bancosol.altoke",
                screenshotFile = "bank-1.png",
                audioFile = "bank-1.m4a",
                audioDurationMs = 8_000L
            )
        )

        val populated =
            viewModel.uiState.first { state ->
                state.items.size == 2 && state.items.first().origin == CaptureOrigin.Bank("Altoke")
            }
        assertThat(populated.items)
            .containsExactly(
                CaptureItemUi(
                    id = "bank-1",
                    formattedDateTime = "19/12/2026 · 15:30",
                    origin = CaptureOrigin.Bank("Altoke"),
                    screenshotFile = "bank-1.png",
                    hasAudio = true,
                    audioDurationSeconds = 8,
                    status = CaptureStatus.PENDING,
                    isPlaying = false
                ),
                CaptureItemUi(
                    id = "cash-1",
                    formattedDateTime = "19/12/2026 · 10:00",
                    origin = CaptureOrigin.Cash,
                    screenshotFile = null,
                    hasAudio = true,
                    audioDurationSeconds = 5,
                    status = CaptureStatus.PENDING,
                    isPlaying = false
                )
            )

        collector.cancel()
    }

    @Test
    fun resolvesEachDistinctBankPackageOnlyOnce() = runTest(testDispatcher) {
        val resolvedQueries = mutableListOf<String>()
        val viewModel = createViewModel(onResolve = resolvedQueries::add)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.uiState.first { !it.isLoading }
        assertThat(resolvedQueries).isEmpty()

        repository.create(CaptureDraft(id = "c1", bankAppId = "com.bancosol.altoke"))
        repository.create(CaptureDraft(id = "c2", bankAppId = "com.bancosol.altoke"))
        repository.create(CaptureDraft(id = "c3"))
        viewModel.uiState.first { it.items.size == 3 }
        advanceUntilIdle()
        assertThat(resolvedQueries).containsExactly("com.bancosol.altoke")

        repository.create(CaptureDraft(id = "c4", bankAppId = "com.bancosol.altoke"))
        viewModel.uiState.first { it.items.size == 4 }
        advanceUntilIdle()
        assertThat(resolvedQueries).containsExactly("com.bancosol.altoke")

        collector.cancel()
    }

    @Test
    fun togglesSwitchesCompletesAndHandlesErrorsInAudioPlayback() = runTest(testDispatcher) {
        repository.create(CaptureDraft(id = "c1", audioFile = "c1.m4a", audioDurationMs = 3_000L))
        repository.create(CaptureDraft(id = "c2", audioFile = "c2.m4a", audioDurationMs = 4_000L))
        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.uiState.first { it.items.size == 2 }

        viewModel.onTogglePlayAudio("c1")
        val playingC1 = viewModel.uiState.first { state -> state.items.any { it.id == "c1" && it.isPlaying } }
        assertThat(playingC1.items.first { it.id == "c2" }.isPlaying).isFalse()
        assertThat(audioPlayer.playedFiles.last().name).isEqualTo("c1.m4a")

        viewModel.onTogglePlayAudio("c2")
        val playingC2 = viewModel.uiState.first { state -> state.items.any { it.id == "c2" && it.isPlaying } }
        assertThat(playingC2.items.first { it.id == "c1" }.isPlaying).isFalse()
        assertThat(audioPlayer.playedFiles.last().name).isEqualTo("c2.m4a")

        audioPlayer.activeOnCompletion?.invoke()
        val finished = viewModel.uiState.first { state -> state.items.none { it.isPlaying } }
        assertThat(finished.playbackError).isFalse()

        audioPlayer.shouldFailStart = true
        viewModel.onTogglePlayAudio("c1")
        val errored = viewModel.uiState.first { it.playbackError }
        assertThat(errored.items.none { it.isPlaying }).isTrue()

        viewModel.onDismissPlaybackError()
        val dismissed = viewModel.uiState.first { !it.playbackError }
        assertThat(dismissed.playbackError).isFalse()

        collector.cancel()
    }

    @Test
    fun deletingPlayingCaptureStopsAudioAndDeletesFilesInCascade() = runTest(testDispatcher) {
        fileStore.write(FileKind.SCREENSHOT, "c1.png", byteArrayOf(1, 2, 3))
        fileStore.write(FileKind.AUDIO, "c1.m4a", byteArrayOf(4, 5, 6))
        repository.create(
            CaptureDraft(
                id = "c1",
                bankAppId = "com.bancosol.altoke",
                screenshotFile = "c1.png",
                audioFile = "c1.m4a",
                audioDurationMs = 6_000L
            )
        )
        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.uiState.first { it.items.size == 1 }
        viewModel.onTogglePlayAudio("c1")
        viewModel.uiState.first { state -> state.items.first().isPlaying }

        val stopsBeforeDelete = audioPlayer.stopCount
        viewModel.onDeleteCapture("c1")
        advanceUntilIdle()

        val afterDelete = viewModel.uiState.first { it.items.isEmpty() }
        assertThat(afterDelete.items).isEmpty()
        assertThat(audioPlayer.stopCount).isEqualTo(stopsBeforeDelete + 1)
        assertThat(repository.get("c1")).isNull()
        assertThat(fileStore.files).isEmpty()

        collector.cancel()
    }

    @Test
    fun externalDatabaseDeleteWhilePlayingStopsAudio() = runTest(testDispatcher) {
        repository.create(CaptureDraft(id = "c1", audioFile = "c1.m4a", audioDurationMs = 5_000L))
        val viewModel = createViewModel()
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.uiState.first { it.items.size == 1 }
        viewModel.onTogglePlayAudio("c1")
        viewModel.uiState.first { state -> state.items.first().isPlaying }

        val stopsBeforeDelete = audioPlayer.stopCount
        repository.delete("c1")
        advanceUntilIdle()

        viewModel.uiState.first { it.items.isEmpty() }
        assertThat(audioPlayer.stopCount).isEqualTo(stopsBeforeDelete + 1)

        collector.cancel()
    }
}
