package io.github.glfrancodev.gastos.export

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import io.github.glfrancodev.gastos.data.Capture
import io.github.glfrancodev.gastos.data.CaptureDraft
import io.github.glfrancodev.gastos.data.CaptureRepository
import io.github.glfrancodev.gastos.data.CaptureStatus
import io.github.glfrancodev.gastos.data.DiskFileStore
import io.github.glfrancodev.gastos.data.FileKind
import io.github.glfrancodev.gastos.data.FileStore
import io.github.glfrancodev.gastos.data.GastosDatabase
import io.github.glfrancodev.gastos.processing.ocr.FakeOcrEngine
import io.github.glfrancodev.gastos.processing.ocr.OcrEngine
import io.github.glfrancodev.gastos.processing.ocr.OcrError
import io.github.glfrancodev.gastos.processing.ocr.OcrResult
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** [FileStore] que delega en disco y deja inyectar una acción en cada `resolve` (para cortar a mitad). */
private class HookedFileStore(private val delegate: FileStore, private val onResolve: (FileKind, String) -> Unit) :
    FileStore by delegate {
    override fun resolve(kind: FileKind, name: String): File {
        onResolve(kind, name)
        return delegate.resolve(kind, name)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CaptureExporterTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val clock = Clock.fixed(Instant.parse("2026-12-19T19:30:05Z"), ZoneOffset.UTC)

    private val fullCapture =
        Capture(
            id = "c1",
            createdAt = Instant.parse("2026-12-19T19:00:00Z").toEpochMilli(),
            sourcePackage = "com.bank.example",
            bankAppId = "com.bank.example",
            screenshotFile = "c1.png",
            screenText = "Monto 10,00",
            audioFile = "c1.m4a",
            audioDurationMs = 4_200,
            ocrText = "ocr de prueba",
            transcriptText = "transcripción de prueba",
            status = CaptureStatus.FAILED,
            attempts = 2,
            lastError = "E_TEST",
            processingStartedAt = 123L
        )

    private val filesRoot: File by lazy { tmp.newFolder("files") }

    private fun exportDir(): File = File(tmp.root, "cache/exports")

    private fun store(root: File, vararg entries: Pair<FileKind, String>): DiskFileStore {
        val store = DiskFileStore(root)
        for ((kind, name) in entries) {
            val file = store.resolve(kind, name)
            file.parentFile!!.mkdirs()
            file.writeBytes("bytes-$name".toByteArray())
        }
        return store
    }

    private fun exporter(
        store: FileStore,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher? = null,
        ocrEngine: OcrEngine? = null,
        persistOcrText: (suspend (String, String) -> Unit)? = null
    ) = if (dispatcher == null) {
        CaptureExporter(store, exportDir(), clock, ocrEngine = ocrEngine, persistOcrText = persistOcrText)
    } else {
        CaptureExporter(store, exportDir(), clock, dispatcher, ocrEngine, persistOcrText)
    }

    private fun readJson(zip: File): JSONObject = ZipFile(zip).use {
        JSONObject(it.getInputStream(it.getEntry("captures.json")).readBytes().toString(Charsets.UTF_8))
    }

    @Test
    fun zipHasValidJsonWithAllFieldsAndTheReferencedFiles() = runTest {
        val store = store(filesRoot, FileKind.SCREENSHOT to "c1.png", FileKind.AUDIO to "c1.m4a")
        val result = exporter(store).export(listOf(fullCapture))

        assertThat(result.captureCount).isEqualTo(1)
        assertThat(result.missingFileCount).isEqualTo(0)
        assertThat(result.file.name).isEqualTo("gastos-capturas-20261219-153005.zip")
        assertThat(result.file.parentFile).isEqualTo(exportDir())

        ZipFile(result.file).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertThat(names).containsExactlyInAnyOrder("captures.json", "screenshots/c1.png", "audio/c1.m4a")
            assertThat(zip.getInputStream(zip.getEntry("screenshots/c1.png")).readBytes().toString(Charsets.UTF_8))
                .isEqualTo("bytes-c1.png")
            assertThat(zip.getInputStream(zip.getEntry("audio/c1.m4a")).readBytes().toString(Charsets.UTF_8))
                .isEqualTo("bytes-c1.m4a")
        }

        val json = readJson(result.file)
        assertThat(json.getInt("formatVersion")).isEqualTo(CaptureExporter.FORMAT_VERSION)
        assertThat(json.getLong("exportedAt")).isEqualTo(clock.millis())
        assertThat(json.getString("exportedAtLocal")).isEqualTo("2026-12-19T15:30:05-04:00")
        assertThat(json.getInt("captureCount")).isEqualTo(1)
        val row = json.getJSONArray("captures").getJSONObject(0)
        assertThat(row.getString("id")).isEqualTo("c1")
        assertThat(row.getLong("createdAt")).isEqualTo(fullCapture.createdAt)
        assertThat(row.getString("createdAtLocal")).isEqualTo("2026-12-19T15:00:00-04:00")
        assertThat(row.getString("sourcePackage")).isEqualTo("com.bank.example")
        assertThat(row.getString("bankAppId")).isEqualTo("com.bank.example")
        assertThat(row.getString("screenshotFile")).isEqualTo("c1.png")
        assertThat(row.getString("screenText")).isEqualTo("Monto 10,00")
        assertThat(row.getString("audioFile")).isEqualTo("c1.m4a")
        assertThat(row.getLong("audioDurationMs")).isEqualTo(4_200L)
        assertThat(row.getString("ocrText")).isEqualTo("ocr de prueba")
        assertThat(row.getString("transcriptText")).isEqualTo("transcripción de prueba")
        assertThat(row.getString("status")).isEqualTo("FAILED")
        assertThat(row.getInt("attempts")).isEqualTo(2)
        assertThat(row.getString("lastError")).isEqualTo("E_TEST")
        assertThat(row.getLong("processingStartedAt")).isEqualTo(123L)
        assertThat(row.getJSONArray("missingFiles").length()).isEqualTo(0)
    }

    @Test
    fun cashCaptureWritesNullsAndNoFiles() = runTest {
        val cash = Capture(id = "cash", createdAt = 1_000L, audioFile = "cash.m4a")
        val store = store(filesRoot, FileKind.AUDIO to "cash.m4a")
        val result = exporter(store).export(listOf(cash))

        val row = readJson(result.file).getJSONArray("captures").getJSONObject(0)
        assertThat(row.isNull("screenshotFile")).isTrue()
        assertThat(row.isNull("screenText")).isTrue()
        assertThat(row.isNull("processingStartedAt")).isTrue()
        assertThat(row.getString("status")).isEqualTo("PENDING")
        ZipFile(result.file).use { zip ->
            assertThat(zip.entries().toList().map { it.name })
                .containsExactlyInAnyOrder("captures.json", "audio/cash.m4a")
        }
    }

    @Test
    fun missingFilesAreSkippedAndNotedInJson() = runTest {
        // La imagen falta; el audio existe.
        val store = store(filesRoot, FileKind.AUDIO to "c1.m4a")
        val result = exporter(store).export(listOf(fullCapture))

        assertThat(result.missingFileCount).isEqualTo(1)
        ZipFile(result.file).use { zip ->
            assertThat(zip.entries().toList().map { it.name })
                .containsExactlyInAnyOrder("captures.json", "audio/c1.m4a")
        }
        val missing = readJson(result.file).getJSONArray("captures").getJSONObject(0).getJSONArray("missingFiles")
        assertThat(missing.length()).isEqualTo(1)
        assertThat(missing.getString(0)).isEqualTo("screenshot")
    }

    @Test
    fun invalidFileNamesAreTreatedAsMissing() = runTest {
        val sneaky = fullCapture.copy(screenshotFile = "../secret.png", audioFile = "a/b.m4a")
        val result = exporter(store(filesRoot)).export(listOf(sneaky))

        assertThat(result.missingFileCount).isEqualTo(2)
        ZipFile(result.file).use { zip ->
            assertThat(zip.entries().toList().map { it.name }).containsExactlyInAnyOrder("captures.json")
        }
    }

    @Test
    fun emptyListExportsAJsonWithNoCaptures() = runTest {
        val result = exporter(store(filesRoot)).export(emptyList())

        assertThat(result.captureCount).isEqualTo(0)
        assertThat(readJson(result.file).getJSONArray("captures").length()).isEqualTo(0)
    }

    @Test
    fun aNewExportReplacesThePreviousZip() = runTest {
        val exporter = exporter(store(filesRoot))
        exporter.export(emptyList())
        val stale = File(exportDir(), "old.zip").apply { writeText("x") }
        val second =
            CaptureExporter(store(filesRoot), exportDir(), Clock.offset(clock, java.time.Duration.ofSeconds(10)))
                .export(emptyList())

        assertThat(stale.exists()).isFalse()
        assertThat(exportDir().listFiles()!!.toList()).isEqualTo(listOf(second.file))
    }

    @Test
    fun failureMidwayDeletesThePartialZip() = runTest {
        var resolves = 0
        val store =
            HookedFileStore(store(filesRoot, FileKind.SCREENSHOT to "c1.png", FileKind.AUDIO to "c1.m4a")) { _, _ ->
                resolves += 1
                if (resolves == 2) throw IOException("boom")
            }

        val failure = runCatching { exporter(store).export(listOf(fullCapture)) }.exceptionOrNull()

        assertThat(failure).isNotNull().isInstanceOf(IOException::class)
        assertThat(exportDir().listFiles()!!.toList()).isEmpty()
    }

    @Test
    fun cancellationDeletesThePartialZip() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val second = fullCapture.copy(id = "c2", screenshotFile = "c2.png", audioFile = "c2.m4a")
        lateinit var job: Job
        val store =
            HookedFileStore(
                store(
                    filesRoot,
                    FileKind.SCREENSHOT to "c1.png",
                    FileKind.AUDIO to "c1.m4a",
                    FileKind.SCREENSHOT to "c2.png",
                    FileKind.AUDIO to "c2.m4a"
                )
            ) { _, name ->
                if (name == "c2.png") job.cancel()
            }
        var cancelled = false
        job =
            launch(dispatcher, start = CoroutineStart.LAZY) {
                try {
                    exporter(store, dispatcher).export(listOf(fullCapture, second))
                } catch (e: CancellationException) {
                    cancelled = true
                    throw e
                }
            }
        job.start()
        job.join()

        assertThat(cancelled).isTrue()
        assertThat(exportDir().listFiles()!!.toList()).isEmpty()
    }

    @Test
    fun clearTemporariesEmptiesTheDirectoryAndToleratesAMissingOne() = runTest {
        val exporter = exporter(store(filesRoot))
        exporter.clearTemporaries() // la carpeta todavía no existe
        exportDir().mkdirs()
        File(exportDir(), "a.zip").writeText("a")
        File(exportDir(), "sub").mkdirs()
        File(exportDir(), "sub/b.zip").writeText("b")

        exporter.clearTemporaries()

        assertThat(exportDir().listFiles()!!.toList()).hasSize(0)
    }

    @Test
    fun clearTemporariesWithAgeDeletesOnlyOldFiles() = runTest {
        val exporter = exporter(store(filesRoot))
        exportDir().mkdirs()
        val old = File(exportDir(), "old.zip").apply { writeText("x") }
        val fresh = File(exportDir(), "fresh.zip").apply { writeText("x") }
        old.setLastModified(clock.millis() - Duration.ofHours(2).toMillis())
        fresh.setLastModified(clock.millis() - Duration.ofMinutes(10).toMillis())

        exporter.clearTemporaries(CaptureExporter.CLEANUP_AGE)

        assertThat(old.exists()).isFalse()
        assertThat(fresh.exists()).isTrue()
    }

    @Test
    fun deleteRemovesOnlyZipsInsideTheExportDirectory() = runTest {
        val exporter = exporter(store(filesRoot))
        val zip = exporter.export(emptyList()).file
        val outside = tmp.newFile("fuera.zip")

        exporter.delete(outside)
        exporter.delete(zip)

        assertThat(outside.exists()).isTrue()
        assertThat(zip.exists()).isFalse()
    }

    @Test
    fun largeFileIsCopiedByteForByteAcrossSeveralBufferTurns() = runTest {
        val big = ByteArray(40 * 1024) { (it * 31 + it / 7).toByte() }
        val store = DiskFileStore(filesRoot)
        store.write(FileKind.SCREENSHOT, "c1.png", big)
        val result = exporter(store).export(listOf(fullCapture.copy(audioFile = null)))

        ZipFile(result.file).use { zip ->
            assertThat(zip.getInputStream(zip.getEntry("screenshots/c1.png")).readBytes().contentEquals(big)).isTrue()
        }
    }

    @Test
    fun capturesSharingAFileNameAddItOnlyOnce() = runTest {
        val store = store(filesRoot, FileKind.SCREENSHOT to "same.png")
        val a = Capture(id = "a", createdAt = 1L, screenshotFile = "same.png")
        val b = Capture(id = "b", createdAt = 2L, screenshotFile = "same.png")

        val result = exporter(store).export(listOf(a, b))

        assertThat(result.missingFileCount).isEqualTo(0)
        ZipFile(result.file).use { zip ->
            assertThat(zip.entries().toList().map { it.name })
                .containsExactlyInAnyOrder("captures.json", "screenshots/same.png")
        }
    }

    @Test
    fun exportedAtAndItsLocalFormAndTheNameComeFromTheSameTruncatedInstant() = runTest {
        // Un reloj que avanza 700 ms en cada lectura: si se leyera dos veces, no coincidirían.
        val ticking =
            object : Clock() {
                private var next = Instant.parse("2026-12-19T19:30:05.123456789Z")

                override fun getZone(): ZoneId = ZoneOffset.UTC

                override fun withZone(zone: ZoneId?): Clock = this

                override fun instant(): Instant = next.also { next = next.plusMillis(700) }
            }
        val result = CaptureExporter(store(filesRoot), exportDir(), ticking).export(emptyList())

        val json = readJson(result.file)
        val exportedAt = Instant.ofEpochMilli(json.getLong("exportedAt"))
        assertThat(exportedAt).isEqualTo(Instant.parse("2026-12-19T19:30:05.123Z"))
        assertThat(json.getString("exportedAtLocal"))
            .isEqualTo(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(exportedAt.atZone(Capture.ZONE)))
        assertThat(result.file.name).isEqualTo("gastos-capturas-20261219-153005.zip")
    }

    @Test
    fun exportDirectoryMatchesTheFileProviderPath() {
        assertThat(CaptureExporter.directoryIn(File("/cache"))).isEqualTo(File("/cache/exports"))
    }

    @Test
    fun exportComputesMissingOcrTextLocallyForScreenshotsWithoutScreenText() = runTest {
        val store =
            store(
                filesRoot,
                FileKind.SCREENSHOT to "needs-ocr.png",
                FileKind.SCREENSHOT to "has-screen.png",
                FileKind.SCREENSHOT to "has-ocr.png",
                FileKind.AUDIO to "cash.m4a"
            )
        val needsOcr = Capture(id = "c1", createdAt = 1_000L, screenshotFile = "needs-ocr.png")
        val hasScreen =
            Capture(
                id = "c2",
                createdAt = 2_000L,
                screenshotFile = "has-screen.png",
                screenText = "Monto Bs 30,00"
            )
        val hasOcr =
            Capture(
                id = "c3",
                createdAt = 3_000L,
                screenshotFile = "has-ocr.png",
                ocrText = "Bs 90,00 ya guardado"
            )
        val cash = Capture(id = "c4", createdAt = 4_000L, audioFile = "cash.m4a")
        val missingFile = Capture(id = "c5", createdAt = 5_000L, screenshotFile = "missing.png")
        val ocrEngine = FakeOcrEngine(OcrResult.Success("  Bs 45,00\nMercado  "))
        val progress = mutableListOf<Pair<Int, Int>>()

        val result =
            exporter(store, ocrEngine = ocrEngine).export(
                listOf(needsOcr, hasScreen, hasOcr, cash, missingFile)
            ) { current, total -> progress += current to total }

        assertThat(result.missingFileCount).isEqualTo(1)
        assertThat(result.ocrFailureCount).isEqualTo(0)
        assertThat(
            ocrEngine.recognizedFiles
        ).containsExactlyInAnyOrder(store.resolve(FileKind.SCREENSHOT, "needs-ocr.png"))
        assertThat(ocrEngine.releaseCount).isEqualTo(1)
        assertThat(progress).containsExactly(1 to 2, 2 to 2)
        val rows = readJson(result.file).getJSONArray("captures")
        assertThat(rows.getJSONObject(0).getString("ocrText")).isEqualTo("Bs 45,00\nMercado")
        assertThat(rows.getJSONObject(0).has("ocrError")).isFalse()
        assertThat(rows.getJSONObject(1).isNull("ocrText")).isTrue()
        assertThat(rows.getJSONObject(2).getString("ocrText")).isEqualTo("Bs 90,00 ya guardado")
        assertThat(rows.getJSONObject(3).isNull("ocrText")).isTrue()
        assertThat(rows.getJSONObject(4).isNull("ocrText")).isTrue()
    }

    @Test
    fun exportPersistsComputedOcrSoFollowingExportsDoNotRepeatOcr() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GastosDatabase::class.java).allowMainThreadQueries().build()
        try {
            val store = store(filesRoot, FileKind.SCREENSHOT to "c1.png")
            val repository = CaptureRepository(db, store)
            repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png"))
            val ocrEngine = FakeOcrEngine(OcrResult.Success("Bs 75,00"))
            val exporter =
                exporter(
                    store = store,
                    ocrEngine = ocrEngine,
                    persistOcrText = { id, text -> repository.saveOcrTextIfAbsent(id, text) }
                )

            val first = exporter.export(repository.observeAll().first())
            assertThat(readJson(first.file).getJSONArray("captures").getJSONObject(0).getString("ocrText"))
                .isEqualTo("Bs 75,00")
            assertThat(repository.get("c1")?.ocrText).isEqualTo("Bs 75,00")
            assertThat(ocrEngine.recognizedFiles).hasSize(1)
            assertThat(ocrEngine.releaseCount).isEqualTo(1)

            // Segundo export: ya está en Room, así que ML Kit no vuelve a correr.
            val second = exporter.export(repository.observeAll().first())
            assertThat(readJson(second.file).getJSONArray("captures").getJSONObject(0).getString("ocrText"))
                .isEqualTo("Bs 75,00")
            assertThat(ocrEngine.recognizedFiles).hasSize(1)
            assertThat(ocrEngine.releaseCount).isEqualTo(2)
        } finally {
            db.close()
        }
    }

    @Test
    fun ocrFailureDuringExportRecordsOcrErrorAndCountWithoutBreakingExport() = runTest {
        val store = store(filesRoot, FileKind.SCREENSHOT to "c1.png")
        val capture = Capture(id = "c1", createdAt = 1_000L, screenshotFile = "c1.png")
        val ocrEngine = FakeOcrEngine(OcrResult.Failure(OcrError.InvalidImage))

        val result = exporter(store, ocrEngine = ocrEngine).export(listOf(capture))

        assertThat(result.captureCount).isEqualTo(1)
        assertThat(result.missingFileCount).isEqualTo(0)
        assertThat(result.ocrFailureCount).isEqualTo(1)
        assertThat(ocrEngine.releaseCount).isEqualTo(1)
        val row = readJson(result.file).getJSONArray("captures").getJSONObject(0)
        assertThat(row.isNull("ocrText")).isTrue()
        assertThat(row.getString("ocrError")).isEqualTo(OcrError.InvalidImage.code)
    }

    @Test
    fun cancellationDuringOcrDeletesPartialExportZipAndReleasesEngine() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val store = store(filesRoot, FileKind.SCREENSHOT to "c1.png")
        val capture = Capture(id = "c1", createdAt = 1_000L, screenshotFile = "c1.png")
        lateinit var job: Job
        val ocrEngine =
            FakeOcrEngine {
                job.cancel()
                throw CancellationException("cancelled during ocr")
            }
        var cancelled = false
        job =
            launch(dispatcher, start = CoroutineStart.LAZY) {
                try {
                    exporter(store, dispatcher, ocrEngine).export(listOf(capture))
                } catch (e: CancellationException) {
                    cancelled = true
                    throw e
                }
            }
        job.start()
        job.join()

        assertThat(cancelled).isTrue()
        assertThat(ocrEngine.releaseCount).isEqualTo(1)
        assertThat(exportDir().listFiles()!!.toList()).isEmpty()
    }
}
