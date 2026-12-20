package io.github.glfrancodev.gastos.data

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Reloj que se mueve a mano. */
private class MutableClock(var nowMs: Long) : Clock() {
    override fun getZone() = ZoneOffset.UTC

    override fun withZone(zone: java.time.ZoneId?): Clock = this

    override fun instant(): Instant = Instant.ofEpochMilli(nowMs)
}

@RunWith(AndroidJUnit4::class)
class CaptureRepositoryTest {
    private lateinit var database: GastosDatabase
    private lateinit var files: FakeFileStore
    private val clock = MutableClock(1_000_000)
    private var nextId = 0
    private lateinit var repository: CaptureRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, GastosDatabase::class.java).allowMainThreadQueries().build()
        files = FakeFileStore()
        repository = CaptureRepository(database, files, clock, newId = { "id-${nextId++}" })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun savingACaptureRequestsProcessingOnlyWhenSomethingWasStored() = runBlocking {
        var requests = 0
        val notifying = CaptureRepository(database, files, clock, newId = { "n-${nextId++}" }) { requests++ }

        notifying.create(CaptureDraft(id = "a"))
        assertThat(requests).isEqualTo(1)
        notifying.createOrMerge(CaptureDraft(id = "b", bankAppId = "bank", screenText = "x"))
        assertThat(requests).isEqualTo(2)
        notifying.createOrMerge(CaptureDraft(id = "b", bankAppId = "bank", screenText = "x"))
        assertThat(requests, name = "fila ya completa: no se toca").isEqualTo(2)
        notifying.attachAudioOrCreate("b", "b.m4a", 1_000)
        assertThat(requests).isEqualTo(3)
        notifying.attachAudioOrCreate("b", "b2.m4a", 1_000)
        assertThat(requests, name = "ya tenía audio").isEqualTo(3)
        notifying.attachAudioOrCreate("late", "late.m4a", 1_000)
        assertThat(requests).isEqualTo(4)
    }

    @Test
    fun createSavesAPendingCaptureWithEveryField() = runBlocking {
        val created =
            repository.create(
                CaptureDraft(
                    sourcePackage = "bank.pkg",
                    bankAppId = "bank.pkg",
                    screenshotFile = "s.png",
                    screenText = "texto",
                    audioFile = "a.m4a",
                    audioDurationMs = 4_200
                )
            )
        assertThat(created.id).isEqualTo("id-0")
        assertThat(repository.get("id-0")).isEqualTo(created)
        assertThat(created.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(created.createdAt).isEqualTo(1_000_000L)
        assertThat(created.attempts).isEqualTo(0)
    }

    @Test
    fun cashCaptureKeepsScreenFieldsEmpty() = runBlocking {
        val created = repository.create(CaptureDraft(audioFile = "a.m4a", audioDurationMs = 1_000))
        val loaded = repository.get(created.id)
        assertThat(loaded?.screenshotFile).isNull()
        assertThat(loaded?.screenText).isNull()
        assertThat(loaded?.ocrText).isNull()
    }

    @Test
    fun observeAllListsNewestFirst() = runBlocking {
        repository.create(CaptureDraft(id = "old"))
        clock.nowMs += 10
        repository.create(CaptureDraft(id = "new"))
        assertThat(repository.observeAll().first().map { it.id }).containsExactly("new", "old")
    }

    @Test
    fun processingLifecyclePersistsEachStep() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        val started = repository.startProcessing(id)
        assertThat(started.attempts).isEqualTo(1)
        assertThat(started.processingStartedAt).isEqualTo(1_000_000L)
        repository.saveOcrTextWhileProcessing(id, "ocr")
        repository.saveTranscript(id, "habla")
        repository.complete(id)
        val done = repository.get(id)
        assertThat(done?.status).isEqualTo(CaptureStatus.DONE)
        assertThat(done?.ocrText).isEqualTo("ocr")
        assertThat(done?.transcriptText).isEqualTo("habla")
        assertThat(done?.processingStartedAt).isNull()
    }

    @Test
    fun failedCanBeRequeuedAndRetriedKeepingTheStages() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        repository.startProcessing(id)
        repository.saveTranscript(id, "habla")
        repository.fail(id, "HTTP_500")
        assertThat(repository.get(id)?.lastError).isEqualTo("HTTP_500")
        repository.requeue(id)
        val retried = repository.startProcessing(id)
        assertThat(retried.attempts).isEqualTo(1)
        assertThat(retried.transcriptText).isEqualTo("habla")
    }

    @Test
    fun invalidTransitionLeavesTheCaptureUntouched() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        assertThrows(InvalidCaptureTransitionException::class.java) { runBlocking { repository.complete(id) } }
        assertThat(repository.get(id)?.status).isEqualTo(CaptureStatus.PENDING)
    }

    @Test
    fun stagesCanOnlyBeSavedWhileProcessing() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        assertThat(repository.saveTranscript(id, "x")).isNull()
        assertThat(repository.saveTranscript("nope", "x")).isNull()
        assertThat(repository.get(id)?.transcriptText).isNull()
    }

    @Test
    fun failAndReleaseDoNothingOutsideProcessing() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        assertThat(repository.fail(id, "E")).isNull()
        assertThat(repository.releaseForRetry(id, "E")).isNull()
        assertThat(repository.fail("nope", "E")).isNull()
        assertThat(repository.get(id)?.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(repository.get(id)?.lastError).isNull()
    }

    @Test
    fun tryStartProcessingOnlyTakesPendingCaptures() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        assertThat(repository.tryStartProcessing(id)?.attempts).isEqualTo(1)
        assertThat(repository.tryStartProcessing(id)).isNull()
        assertThat(repository.tryStartProcessing("nope")).isNull()
        assertThat(repository.get(id)?.attempts).isEqualTo(1)
    }

    @Test
    fun releaseCanRefundTheAttempt() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        repository.startProcessing(id)
        val released = repository.releaseForRetry(id, "missing_api_key", refundAttempt = true)
        assertThat(released?.attempts).isEqualTo(0)
        assertThat(released?.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(released?.lastError).isEqualTo("missing_api_key")
    }

    @Test
    fun unknownIdFails() {
        assertThrows(NoSuchElementException::class.java) { runBlocking { repository.startProcessing("nope") } }
    }

    @Test
    fun recoversOnlyCapturesStuckForMoreThanTenMinutes() = runBlocking {
        val stuck = repository.create(CaptureDraft(id = "stuck")).id
        repository.startProcessing(stuck)
        clock.nowMs += CaptureRepository.STUCK_AFTER_MS / 2
        val recent = repository.create(CaptureDraft(id = "recent")).id
        repository.startProcessing(recent)
        clock.nowMs += CaptureRepository.STUCK_AFTER_MS / 2 + 1

        assertThat(repository.recoverStuckProcessing()).isEqualTo(1)
        assertThat(repository.get(stuck)?.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(repository.get(stuck)?.processingStartedAt).isNull()
        assertThat(repository.get(stuck)?.attempts).isEqualTo(1)
        assertThat(repository.get(recent)?.status).isEqualTo(CaptureStatus.PROCESSING)
        assertThat(repository.getByStatus(CaptureStatus.PENDING).map { it.id }).containsExactly("stuck")
    }

    @Test
    fun deleteRemovesTheRowAndBothFiles() = runBlocking {
        files.write(FileKind.SCREENSHOT, "s.png", byteArrayOf(1))
        files.write(FileKind.AUDIO, "a.m4a", byteArrayOf(2))
        files.write(FileKind.AUDIO, "other.m4a", byteArrayOf(3))
        val id = repository.create(CaptureDraft(screenshotFile = "s.png", audioFile = "a.m4a")).id

        assertThat(repository.delete(id)).isTrue()
        assertThat(repository.get(id)).isNull()
        assertThat(files.files.keys.toList()).containsExactly(FileKind.AUDIO to "other.m4a")
    }

    @Test
    fun deleteOfAudioOnlyCaptureWorksAndMissingIdReturnsFalse() = runBlocking {
        files.write(FileKind.AUDIO, "a.m4a", byteArrayOf(2))
        val id = repository.create(CaptureDraft(audioFile = "a.m4a")).id
        assertThat(repository.delete(id)).isTrue()
        assertThat(files.files).isEmpty()
        assertThat(repository.delete(id)).isFalse()
        assertThat(repository.observeAll().first()).isEmpty()
    }

    @Test
    fun fileNamesDeriveFromTheCaptureId() {
        assertThat(repository.screenshotFileName("x")).isEqualTo("x.png")
        assertThat(repository.audioFileName("x")).isEqualTo("x.m4a")
        assertThat(repository.newCaptureId()).isNotNull()
    }

    @Test
    fun getByStatusIsFifo() = runBlocking {
        repository.create(CaptureDraft(id = "first"))
        clock.nowMs += 5
        repository.create(CaptureDraft(id = "second"))
        assertThat(repository.getByStatus(CaptureStatus.PENDING).map { it.id }).containsExactly("first", "second")
    }

    @Test
    fun recoveryAtTheExactBoundaryDoesNotRecover() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        repository.startProcessing(id)
        clock.nowMs += CaptureRepository.STUCK_AFTER_MS
        assertThat(repository.recoverStuckProcessing()).isEqualTo(0)
        assertThat(repository.get(id)?.status).isEqualTo(CaptureStatus.PROCESSING)
    }

    @Test
    fun recoveryWithNothingStuckReturnsZeroAndLeavesOtherStatesAlone() = runBlocking {
        val old = clock.nowMs
        val pendingId = repository.create(CaptureDraft(id = "p")).id
        val doneId = repository.create(CaptureDraft(id = "d")).id
        val failedId = repository.create(CaptureDraft(id = "f")).id
        repository.startProcessing(doneId)
        repository.complete(doneId)
        repository.startProcessing(failedId)
        repository.fail(failedId, "E")
        clock.nowMs = old + 10 * CaptureRepository.STUCK_AFTER_MS
        assertThat(repository.recoverStuckProcessing()).isEqualTo(0)
        assertThat(repository.get(pendingId)?.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(repository.get(doneId)?.status).isEqualTo(CaptureStatus.DONE)
        assertThat(repository.get(failedId)?.status).isEqualTo(CaptureStatus.FAILED)
    }

    @Test
    fun recoveryWithZeroIgnoresTheClockEvenIfItWentBack() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        repository.startProcessing(id)
        clock.nowMs -= 60_000 // el celular se reinició con la hora atrasada

        assertThat(repository.recoverStuckProcessing(olderThanMs = 0)).isEqualTo(1)
        assertThat(repository.get(id)?.status).isEqualTo(CaptureStatus.PENDING)
    }

    @Test
    fun recoversProcessingWithoutStartTimestamp() = runBlocking {
        database.captureDao().insert(
            Capture(id = "odd", createdAt = 1, status = CaptureStatus.PROCESSING, processingStartedAt = null)
        )
        assertThat(repository.recoverStuckProcessing()).isEqualTo(1)
        assertThat(repository.get("odd")?.status).isEqualTo(CaptureStatus.PENDING)
    }

    @Test
    fun requeueRejectsProcessingAndAcceptsDone() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        repository.startProcessing(id)
        assertThrows(InvalidCaptureTransitionException::class.java) { runBlocking { repository.requeue(id) } }
        repository.complete(id)
        assertThat(repository.requeue(id).status).isEqualTo(CaptureStatus.PENDING)
    }

    @Test
    fun releaseForRetryWithAndWithoutErrorCode() = runBlocking {
        val id = repository.create(CaptureDraft()).id
        repository.startProcessing(id)
        val released = repository.releaseForRetry(id, "HTTP_429")!!
        assertThat(released.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(released.lastError).isEqualTo("HTTP_429")
        assertThat(released.processingStartedAt).isNull()
        assertThat(released.attempts).isEqualTo(1)
        repository.startProcessing(id)
        assertThat(repository.releaseForRetry(id)?.lastError).isEqualTo("HTTP_429")
        assertThat(repository.releaseForRetry(id)).isNull()
        assertThat(repository.get(id)?.status).isEqualTo(CaptureStatus.PENDING)
    }

    @Test
    fun deleteStillRemovesAudioAndReturnsTrueWhenTheImageFails() = runBlocking {
        files.write(FileKind.SCREENSHOT, "s.png", byteArrayOf(1))
        files.write(FileKind.AUDIO, "a.m4a", byteArrayOf(2))
        files.failingDeletes += FileKind.SCREENSHOT to "s.png"
        val id = repository.create(CaptureDraft(screenshotFile = "s.png", audioFile = "a.m4a")).id
        assertThat(repository.delete(id)).isTrue()
        assertThat(repository.get(id)).isNull()
        assertThat(files.files.keys.toList()).containsExactly(FileKind.SCREENSHOT to "s.png")
    }

    @Test
    fun duplicateIdDoesNotOverwrite() = runBlocking {
        repository.create(CaptureDraft(id = "dup", sourcePackage = "first"))
        assertThrows(SQLiteException::class.java) {
            runBlocking { repository.create(CaptureDraft(id = "dup", sourcePackage = "second")) }
        }
        assertThat(repository.get("dup")?.sourcePackage).isEqualTo("first")
    }

    @Test
    fun createValidatesItsInput() {
        listOf(
            CaptureDraft(id = " "),
            CaptureDraft(audioDurationMs = -1),
            CaptureDraft(audioFile = "../a.m4a"),
            CaptureDraft(screenshotFile = "a/b.png"),
            CaptureDraft(audioFile = " ")
        ).forEach { draft ->
            assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.create(draft) } }
        }
        assertThat(runBlocking { repository.observeAll().first() }).isEmpty()
    }

    @Test
    fun createUsesTheTapTimeWhenGiven() = runBlocking {
        val created = repository.create(CaptureDraft(createdAtMs = 42))

        assertThat(created.createdAt).isEqualTo(42)
        assertThat(repository.get(created.id)?.createdAt).isEqualTo(42)
    }

    @Test
    fun createRejectsANegativeTapTime() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.create(CaptureDraft(createdAtMs = -1)) }
        }
    }

    @Test
    fun attachAudioOrCreateAddsTheAudioToAPendingCaptureWithoutIt() = runBlocking {
        val created = repository.create(CaptureDraft(bankAppId = "com.bank", screenshotFile = "a.png"))

        val updated = repository.attachAudioOrCreate(created.id, "a.m4a", 3_000)

        assertThat(updated?.audioFile).isEqualTo("a.m4a")
        assertThat(repository.get(created.id)?.audioDurationMs).isEqualTo(3_000)
        assertThat(repository.get(created.id)?.screenshotFile).isEqualTo("a.png")
    }

    @Test
    fun attachAudioOrCreateSavesAnAudioOnlyCaptureWhenThereIsNone() = runBlocking {
        val saved = repository.attachAudioOrCreate("late", "late.m4a", 2_000)

        assertThat(saved?.id).isEqualTo("late")
        assertThat(repository.get("late")?.audioFile).isEqualTo("late.m4a")
        assertThat(repository.get("late")?.bankAppId).isNull()
    }

    @Test
    fun attachAudioOrCreateDoesNotTouchProcessingOrAlreadyRecordedCaptures() = runBlocking {
        val withAudio = repository.create(CaptureDraft(audioFile = "old.m4a", audioDurationMs = 1))
        val processing = repository.create(CaptureDraft(bankAppId = "com.bank"))
        repository.startProcessing(processing.id)

        assertThat(repository.attachAudioOrCreate(withAudio.id, "new.m4a", 2)).isNull()
        assertThat(repository.attachAudioOrCreate(processing.id, "new.m4a", 2)).isNull()
        assertThat(repository.get(withAudio.id)?.audioFile).isEqualTo("old.m4a")
        assertThat(repository.get(processing.id)?.audioFile).isNull()
    }

    @Test
    fun createOrMergeInsertsWhenThereIsNoCapture() = runBlocking {
        val saved = repository.createOrMerge(CaptureDraft(id = "g", createdAtMs = 5, bankAppId = "com.bank"))

        assertThat(saved.createdAt).isEqualTo(5)
        assertThat(repository.get("g")?.bankAppId).isEqualTo("com.bank")
    }

    @Test
    fun aLateAudioSavedFirstIsMergedWithTheGesture() = runBlocking {
        repository.attachAudioOrCreate("g", "g.m4a", 4_000)

        repository.createOrMerge(
            CaptureDraft(
                id = "g",
                createdAtMs = 5,
                sourcePackage = "com.bank",
                bankAppId = "com.bank",
                screenshotFile = "g.png",
                screenText = "Bs 25"
            )
        )

        val capture = repository.get("g")!!
        assertThat(capture.createdAt).isEqualTo(5)
        assertThat(capture.bankAppId).isEqualTo("com.bank")
        assertThat(capture.screenshotFile).isEqualTo("g.png")
        assertThat(capture.screenText).isEqualTo("Bs 25")
        assertThat(capture.audioFile).isEqualTo("g.m4a")
        assertThat(capture.audioDurationMs).isEqualTo(4_000)
    }

    @Test
    fun createOrMergeDoesNotOverwriteAGestureAlreadySaved() = runBlocking {
        repository.createOrMerge(CaptureDraft(id = "g", sourcePackage = "com.bank", bankAppId = "com.bank"))

        val again = repository.createOrMerge(CaptureDraft(id = "g", sourcePackage = "com.other"))

        assertThat(again.bankAppId).isEqualTo("com.bank")
        assertThat(repository.get("g")?.sourcePackage).isEqualTo("com.bank")
    }

    @Test
    fun saveOcrTextIfAbsentWritesInAnyStatusOnlyWhenNullAndIgnoresMissingRow() = runBlocking {
        val pendingId = repository.create(CaptureDraft(id = "p", screenshotFile = "p.png")).id
        val doneId = repository.create(CaptureDraft(id = "d", screenshotFile = "d.png")).id
        repository.startProcessing(doneId)
        repository.complete(doneId)

        assertThat(repository.saveOcrTextIfAbsent(pendingId, "Bs 45,00")).isTrue()
        assertThat(repository.get(pendingId)?.ocrText).isEqualTo("Bs 45,00")
        // No sobrescribe un ocrText ya guardado.
        assertThat(repository.saveOcrTextIfAbsent(pendingId, "otro")).isFalse()
        assertThat(repository.get(pendingId)?.ocrText).isEqualTo("Bs 45,00")

        // Cadena vacía ("corrió sin texto") tampoco se sobrescribe.
        assertThat(repository.saveOcrTextIfAbsent(doneId, "")).isTrue()
        assertThat(repository.get(doneId)?.ocrText).isEqualTo("")
        assertThat(repository.saveOcrTextIfAbsent(doneId, "nuevo")).isFalse()
        assertThat(repository.get(doneId)?.ocrText).isEqualTo("")

        // Si la fila se borró, no falla y devuelve false.
        assertThat(repository.saveOcrTextIfAbsent("inexistente", "x")).isFalse()
    }

    @Test
    fun saveOcrTextWhileProcessingDistinguishesSavedNotProcessingAndDeleted() = runBlocking {
        val id = repository.create(CaptureDraft(id = "c1", screenshotFile = "c1.png")).id

        val whilePending = repository.saveOcrTextWhileProcessing(id, "x")
        assertThat(whilePending).isEqualTo(SaveOcrWhileProcessingResult.NotProcessing(repository.get(id)!!))

        repository.startProcessing(id)
        val saved = repository.saveOcrTextWhileProcessing(id, "Bs 80,00")
        assertThat(saved).isEqualTo(SaveOcrWhileProcessingResult.Saved(repository.get(id)!!))
        assertThat(repository.get(id)?.ocrText).isEqualTo("Bs 80,00")

        repository.delete(id)
        assertThat(repository.saveOcrTextWhileProcessing(id, "tarde")).isEqualTo(SaveOcrWhileProcessingResult.Deleted)
    }
}
