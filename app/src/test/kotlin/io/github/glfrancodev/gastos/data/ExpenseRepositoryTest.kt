package io.github.glfrancodev.gastos.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExpenseRepositoryTest {
    private lateinit var database: GastosDatabase
    private lateinit var fileStore: FakeFileStore
    private lateinit var captures: CaptureRepository
    private lateinit var repository: ExpenseRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = GastosDatabase.inMemoryBuilder(context).allowMainThreadQueries().build()
        fileStore = FakeFileStore()
        captures = CaptureRepository(database, fileStore, Clock.fixed(Instant.ofEpochMilli(NOW), Capture.ZONE))
        val counter = AtomicInteger()
        repository = ExpenseRepository(database) { "expense-${counter.incrementAndGet()}" }
    }

    @After
    fun tearDown() {
        database.close()
    }

    /** Procesa [captureId] como lo haría el worker: `PENDING → PROCESSING` y guarda con la vía atómica. */
    private suspend fun process(
        captureId: String,
        drafts: List<ExpenseDraft>,
        overwrite: Boolean = false
    ): CompleteWithExpensesResult {
        val status = checkNotNull(captures.get(captureId)).status
        if (status == CaptureStatus.DONE || status == CaptureStatus.FAILED) captures.requeue(captureId)
        captures.startProcessing(captureId)
        return repository.completeWithExpenses(captureId, drafts, overwrite)
    }

    private fun CompleteWithExpensesResult.saved(): List<Expense> = (this as CompleteWithExpensesResult.Saved).expenses

    @Test
    fun completeSavesExpensesAndMovesCaptureToDoneInOneStep() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))

        val result = process("c1", listOf(draft(1_000), draft(2_000, "casa")))

        assertThat(result.saved().map { it.id }).containsExactly("expense-1", "expense-2")
        assertThat(checkNotNull(captures.get("c1")).status).isEqualTo(CaptureStatus.DONE)
        assertThat(repository.getByCapture("c1").all { !it.editedByUser && it.captureId == "c1" }).isTrue()
        val listed = repository.observeAll().first()
        assertThat(listed.map { it.categoryName }).containsExactlyInAnyOrder("Otros", "Casa")
        assertThat(repository.observeByCapture("c1").first().size).isEqualTo(2)
        assertThat(repository.observeByCapture("other").first()).isEmpty()
    }

    @Test
    fun completeWhenNotProcessingTouchesNothing() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))

        val result = repository.completeWithExpenses("c1", listOf(draft(1_000)))

        assertThat(result).isInstanceOf(CompleteWithExpensesResult.NotProcessing::class)
        assertThat(repository.getByCapture("c1")).isEmpty()
        assertThat(checkNotNull(captures.get("c1")).status).isEqualTo(CaptureStatus.PENDING)

        // Una corrida rezagada tras otra ya terminada tampoco pisa nada.
        process("c1", listOf(draft(1_000)))
        val stale = repository.completeWithExpenses("c1", listOf(draft(9_000)))
        assertThat(stale).isInstanceOf(CompleteWithExpensesResult.NotProcessing::class)
        assertThat(repository.getByCapture("c1").map { it.amountCents }).containsExactly(1_000L)
    }

    @Test
    fun completeOnMissingCaptureReturnsDeleted() = runBlocking {
        val result = repository.completeWithExpenses("gone", listOf(draft(1_000)))

        assertThat(result).isEqualTo(CompleteWithExpensesResult.Deleted)
        assertThat(repository.observeAll().first()).isEmpty()
    }

    @Test
    fun failedCompleteRollsBackExpensesAndLeavesCaptureProcessing() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000)))

        captures.requeue("c1")
        captures.startProcessing("c1")
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking {
                repository.completeWithExpenses("c1", listOf(draft(2_000), draft(3_000, categoryId = "no_existe")))
            }
        }

        assertThat(repository.getByCapture("c1").map { it.amountCents }).containsExactly(1_000L)
        assertThat(checkNotNull(captures.get("c1")).status).isEqualTo(CaptureStatus.PROCESSING)
    }

    @Test
    fun amountIsStoredExactlyInCents() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        val cents = 9_007_199_254_740_993L // 2^53 + 1: un Double lo redondearía

        process("c1", listOf(draft(cents)))

        assertThat(repository.getByCapture("c1").single().amountCents).isEqualTo(cents)
    }

    @Test
    fun editUpdatesFieldsMarksExpenseAndCapture() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000)))
        assertThat(repository.hasUserChanges("c1")).isFalse()

        val updated =
            repository.edit(
                "expense-1",
                ExpenseEdit(
                    amountCents = 1_250,
                    categoryId = "transporte",
                    payee = "Micro",
                    occurredAt = NOW - 1,
                    description = "Pasaje"
                )
            )

        assertThat(updated).isTrue()
        val expense = checkNotNull(repository.get("expense-1"))
        assertThat(expense.amountCents).isEqualTo(1_250L)
        assertThat(expense.categoryId).isEqualTo("transporte")
        assertThat(expense.payee).isEqualTo("Micro")
        assertThat(expense.occurredAt).isEqualTo(NOW - 1)
        assertThat(expense.description).isEqualTo("Pasaje")
        assertThat(expense.editedByUser).isTrue()
        assertThat(expense.paymentMethod).isEqualTo(PaymentMethod.QR)
        assertThat(repository.hasUserChanges("c1")).isTrue()
        assertThat(repository.edit("missing", ExpenseEdit(1, "casa", null, NOW, ""))).isFalse()
    }

    @Test
    fun deleteRemovesOnlyThatExpenseAndMarksCapture() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000), draft(2_000)))

        assertThat(repository.delete("expense-1")).isTrue()
        assertThat(repository.delete("expense-1")).isFalse()
        assertThat(repository.getByCapture("c1").map { it.id }).containsExactly("expense-2")
        assertThat(repository.hasUserChanges("c1")).isTrue()
    }

    @Test
    fun automaticReprocessAfterEditDoesNotDuplicate() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000)))
        repository.edit("expense-1", ExpenseEdit(1_500, "casa", "Tienda", NOW, "Corregido"))

        val result = process("c1", listOf(draft(1_000)))

        assertThat(result).isInstanceOf(CompleteWithExpensesResult.SkippedUserModified::class)
        val current = repository.getByCapture("c1")
        assertThat(current.map { it.id }).containsExactly("expense-1")
        assertThat(current.single().amountCents).isEqualTo(1_500L)
        assertThat(checkNotNull(captures.get("c1")).status).isEqualTo(CaptureStatus.DONE)
    }

    @Test
    fun automaticReprocessAfterDeleteDoesNotResurrect() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000)))
        repository.delete("expense-1")

        val result = process("c1", listOf(draft(1_000)))

        assertThat(result).isInstanceOf(CompleteWithExpensesResult.SkippedUserModified::class)
        assertThat(repository.getByCapture("c1")).isEmpty()
        assertThat(checkNotNull(captures.get("c1")).status).isEqualTo(CaptureStatus.DONE)
    }

    @Test
    fun automaticReprocessWithoutUserChangesReplacesEverything() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000), draft(2_000)))

        process("c1", listOf(draft(3_000)))

        assertThat(repository.getByCapture("c1").map { it.amountCents }).containsExactly(3_000L)
    }

    @Test
    fun confirmedManualReprocessKeepsEditedReplacesUneditedAndAddsNew() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        captures.create(CaptureDraft(id = "c2"))
        process("c1", listOf(draft(1_000), draft(2_000), draft(3_000)))
        process("c2", listOf(draft(7_000)))
        repository.edit("expense-2", ExpenseEdit(2_500, "salud", "Farmacia", NOW, "Remedio"))
        repository.delete("expense-3")
        assertThat(repository.hasUserChanges("c1")).isTrue()

        val result = process("c1", listOf(draft(4_000)), overwrite = true)

        assertThat(result.saved().map { it.id }).containsExactly("expense-5")
        val current = repository.getByCapture("c1")
        assertThat(current.map { it.id }).containsExactlyInAnyOrder("expense-2", "expense-5")
        val kept = current.first { it.id == "expense-2" }
        assertThat(kept.amountCents).isEqualTo(2_500L)
        assertThat(kept.editedByUser).isTrue()
        assertThat(current.first { it.id == "expense-5" }.editedByUser).isFalse()
        assertThat(repository.hasUserChanges("c1")).isTrue()
        // Los gastos de otra captura no se tocan.
        assertThat(repository.getByCapture("c2").map { it.id }).containsExactly("expense-4")
    }

    @Test
    fun confirmedManualReprocessWithNoItemsOnlyRemovesUneditedExpenses() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000), draft(2_000)))
        repository.edit("expense-1", ExpenseEdit(1_100, "casa", null, NOW, "x"))

        val result = process("c1", emptyList(), overwrite = true)

        assertThat(result).isInstanceOf(CompleteWithExpensesResult.Saved::class)
        assertThat(repository.getByCapture("c1").map { it.id }).containsExactly("expense-1")
    }

    @Test
    fun invalidDraftsAndEditsAreRejected() {
        val bad =
            listOf(
                draft(0),
                draft(1_000).copy(confidence = Double.NaN),
                draft(1_000).copy(confidence = 1.5),
                draft(1_000).copy(confidence = Double.POSITIVE_INFINITY),
                draft(1_000).copy(occurredAt = -1)
            )
        bad.forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repository.completeWithExpenses("c1", listOf(invalid)) }
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.edit("expense-1", ExpenseEdit(-5, "casa", null, NOW, "")) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.edit("expense-1", ExpenseEdit(5, "casa", null, -1, "")) }
        }
    }

    @Test
    fun categoryForeignKeyRejectsUnknownCategoryOnInsertAndEdit() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { process("c1", listOf(draft(1_000, categoryId = "no_existe"))) }
        }
        captures.releaseForRetry("c1")
        process("c1", listOf(draft(1_000)))
        val id = repository.getByCapture("c1").single().id
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.edit(id, ExpenseEdit(1_000, "no_existe", null, NOW, "")) }
        }
        // El edit fallido se revierte: ni el gasto ni la captura quedan marcados.
        assertThat(checkNotNull(repository.get(id)).editedByUser).isFalse()
        assertThat(repository.hasUserChanges("c1")).isFalse()
    }

    @Test
    fun disabledCategoryKeepsHistoricalExpensesAndTheirName() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process("c1", listOf(draft(1_000, "ropa")))

        CategoryRepository(database).setEnabled("ropa", false)

        val listed = repository.observeAll().first().single()
        assertThat(listed.expense.categoryId).isEqualTo("ropa")
        assertThat(listed.categoryName).isEqualTo("Ropa")
    }

    @Test
    fun observeAllOrdersByOccurredAtDescendingThenId() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process(
            "c1",
            listOf(
                draft(1_000).copy(occurredAt = NOW - 2_000),
                draft(2_000).copy(occurredAt = NOW),
                draft(3_000).copy(occurredAt = NOW - 1_000),
                draft(4_000).copy(occurredAt = NOW)
            )
        )

        val all = repository.observeAll().first().map { it.expense.id }
        assertThat(all).containsExactly("expense-2", "expense-4", "expense-3", "expense-1")
        assertThat(repository.observeByCapture("c1").first().map { it.expense.id }).containsExactly(*all.toTypedArray())
        // getByCapture va en orden cronológico.
        assertThat(repository.getByCapture("c1").map { it.id }).containsExactly(
            "expense-1",
            "expense-3",
            "expense-2",
            "expense-4"
        )
    }

    @Test
    fun occurredAtLocalCrossesMidnightInLaPaz() {
        // 2023-11-15 03:30 UTC es 2023-11-14 23:30 en La Paz (UTC-4); una hora después ya es el 15.
        val beforeMidnight = Instant.parse("2023-11-15T03:30:00Z").toEpochMilli()
        val afterMidnight = Instant.parse("2023-11-15T04:30:00Z").toEpochMilli()
        val a = expense(beforeMidnight)
        val b = expense(afterMidnight)

        assertThat(a.occurredAtLocal.toLocalDate().toString()).isEqualTo("2023-11-14")
        assertThat(a.occurredAtLocal.toLocalTime().toString()).isEqualTo("23:30")
        assertThat(b.occurredAtLocal.toLocalDate().toString()).isEqualTo("2023-11-15")
        assertThat(a.occurredAtLocal.offset).isEqualTo(ZoneOffset.ofHours(-4))
    }

    @Test
    fun cashPaymentMethodBankAndPayeeRoundTrip() = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        process(
            "c1",
            listOf(draft(1_000).copy(paymentMethod = PaymentMethod.CASH, bankAppId = null, payee = null))
        )

        val stored = repository.getByCapture("c1").single()
        assertThat(stored.paymentMethod).isEqualTo(PaymentMethod.CASH)
        assertThat(stored.bankAppId).isNull()
        assertThat(stored.payee).isNull()
    }

    @Test
    fun deletingCaptureCascadesToExpensesAndStillDeletesFiles() = runBlocking {
        fileStore.write(FileKind.AUDIO, "c1.m4a", byteArrayOf(1))
        captures.create(CaptureDraft(id = "c1", audioFile = "c1.m4a"))
        captures.create(CaptureDraft(id = "c2"))
        process("c1", listOf(draft(1_000), draft(2_000)))
        process("c2", listOf(draft(3_000)))

        assertThat(captures.delete("c1")).isTrue()

        assertThat(repository.getByCapture("c1")).isEmpty()
        assertThat(repository.getByCapture("c2").size).isEqualTo(1)
        assertThat(fileStore.files.containsKey(FileKind.AUDIO to "c1.m4a")).isFalse()
    }

    private fun expense(occurredAt: Long) = Expense(
        id = "e",
        captureId = "c",
        amountCents = 1,
        occurredAt = occurredAt,
        categoryId = Category.OTHER_ID,
        paymentMethod = PaymentMethod.QR,
        description = "",
        confidence = 1.0
    )

    private fun draft(amountCents: Long, categoryId: String = Category.OTHER_ID) = ExpenseDraft(
        amountCents = amountCents,
        occurredAt = NOW,
        categoryId = categoryId,
        paymentMethod = PaymentMethod.QR,
        description = "d",
        confidence = 0.9
    )

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}
