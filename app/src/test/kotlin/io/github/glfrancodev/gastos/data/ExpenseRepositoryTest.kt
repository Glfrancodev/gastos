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
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Clock
import java.time.Instant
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

    @Test
    fun replaceInsertsAllDraftsAsUneditedWithCategoryName(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))

        val inserted = checkNotNull(repository.replaceForCapture("c1", listOf(draft(1_000), draft(2_000, "casa"))))

        assertThat(inserted.map { it.id }).containsExactly("expense-1", "expense-2")
        assertThat(inserted.all { !it.editedByUser && it.captureId == "c1" }).isTrue()
        val listed = repository.observeAll().first()
        assertThat(listed.map { it.categoryName }).containsExactlyInAnyOrder("Otros", "Casa")
        assertThat(repository.observeByCapture("c1").first().size).isEqualTo(2)
        assertThat(repository.observeByCapture("other").first()).isEmpty()
    }

    @Test
    fun amountIsStoredExactlyInCents(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        val cents = 9_007_199_254_740_993L // 2^53 + 1: un Double lo redondearía

        repository.replaceForCapture("c1", listOf(draft(cents)))

        assertThat(repository.getByCapture("c1").single().amountCents).isEqualTo(cents)
    }

    @Test
    fun editUpdatesFieldsAndMarksEditedByUser(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        repository.replaceForCapture("c1", listOf(draft(1_000)))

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
        assertThat(repository.edit("missing", ExpenseEdit(1, "casa", null, NOW, ""))).isFalse()
    }

    @Test
    fun deleteRemovesOnlyThatExpense(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        repository.replaceForCapture("c1", listOf(draft(1_000), draft(2_000)))

        assertThat(repository.delete("expense-1")).isTrue()
        assertThat(repository.delete("expense-1")).isFalse()
        assertThat(repository.getByCapture("c1").map { it.id }).containsExactly("expense-2")
    }

    @Test
    fun reprocessKeepsEditedExpensesReplacesUneditedAndAddsNewOnes(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        captures.create(CaptureDraft(id = "c2"))
        repository.replaceForCapture("c1", listOf(draft(1_000), draft(2_000), draft(3_000)))
        repository.replaceForCapture("c2", listOf(draft(7_000)))
        repository.edit("expense-2", ExpenseEdit(2_500, "salud", "Farmacia", NOW, "Remedio"))

        val inserted = checkNotNull(repository.replaceForCapture("c1", listOf(draft(4_000))))

        assertThat(inserted.map { it.id }).containsExactly("expense-5")
        val current = repository.getByCapture("c1")
        assertThat(current.map { it.id }).containsExactlyInAnyOrder("expense-2", "expense-5")
        val kept = current.first { it.id == "expense-2" }
        assertThat(kept.amountCents).isEqualTo(2_500L)
        assertThat(kept.editedByUser).isTrue()
        assertThat(current.first { it.id == "expense-5" }.editedByUser).isFalse()
        // Los gastos de otra captura no se tocan.
        assertThat(repository.getByCapture("c2").map { it.id }).containsExactly("expense-4")
    }

    @Test
    fun reprocessWithNoItemsOnlyRemovesUneditedExpenses(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        repository.replaceForCapture("c1", listOf(draft(1_000), draft(2_000)))
        repository.edit("expense-1", ExpenseEdit(1_100, "casa", null, NOW, "x"))

        val inserted = repository.replaceForCapture("c1", emptyList())

        assertThat(inserted).isNotNull()
        assertThat(repository.getByCapture("c1").map { it.id }).containsExactly("expense-1")
    }

    @Test
    fun failedReplaceRollsBackAndKeepsPreviousExpenses(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        repository.replaceForCapture("c1", listOf(draft(1_000)))

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking {
                repository.replaceForCapture("c1", listOf(draft(2_000), draft(3_000, categoryId = "no_existe")))
            }
        }

        assertThat(repository.getByCapture("c1").map { it.amountCents }).containsExactly(1_000L)
    }

    @Test
    fun replaceOnMissingCaptureInsertsNothingAndReturnsNull(): Unit = runBlocking {
        assertThat(repository.replaceForCapture("gone", listOf(draft(1_000)))).isNull()
        assertThat(repository.observeAll().first()).isEmpty()
    }

    @Test
    fun nonPositiveAmountsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.replaceForCapture("c1", listOf(draft(0))) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.edit("expense-1", ExpenseEdit(-5, "casa", null, NOW, "")) }
        }
    }

    @Test
    fun categoryForeignKeyRejectsUnknownCategoryOnInsertAndEdit(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.replaceForCapture("c1", listOf(draft(1_000, categoryId = "no_existe"))) }
        }
        repository.replaceForCapture("c1", listOf(draft(1_000)))
        val id = repository.getByCapture("c1").single().id
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { repository.edit(id, ExpenseEdit(1_000, "no_existe", null, NOW, "")) }
        }
    }

    @Test
    fun disabledCategoryKeepsHistoricalExpensesAndTheirName(): Unit = runBlocking {
        captures.create(CaptureDraft(id = "c1"))
        repository.replaceForCapture("c1", listOf(draft(1_000, "ropa")))

        CategoryRepository(database).setEnabled("ropa", false)

        val listed = repository.observeAll().first().single()
        assertThat(listed.expense.categoryId).isEqualTo("ropa")
        assertThat(listed.categoryName).isEqualTo("Ropa")
    }

    @Test
    fun deletingCaptureCascadesToExpensesAndStillDeletesFiles(): Unit = runBlocking {
        fileStore.write(FileKind.AUDIO, "c1.m4a", byteArrayOf(1))
        captures.create(CaptureDraft(id = "c1", audioFile = "c1.m4a"))
        captures.create(CaptureDraft(id = "c2"))
        repository.replaceForCapture("c1", listOf(draft(1_000), draft(2_000)))
        repository.replaceForCapture("c2", listOf(draft(3_000)))

        assertThat(captures.delete("c1")).isTrue()

        assertThat(repository.getByCapture("c1")).isEmpty()
        assertThat(repository.getByCapture("c2").size).isEqualTo(1)
        assertThat(fileStore.files.containsKey(FileKind.AUDIO to "c1.m4a")).isFalse()
    }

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
