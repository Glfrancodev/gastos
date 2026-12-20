package io.github.glfrancodev.gastos.data

import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/**
 * Un gasto nuevo, tal como lo arma el procesamiento (F4 tarea 6). El id y `editedByUser = false` los
 * pone [ExpenseRepository].
 */
data class ExpenseDraft(
    val amountCents: Long,
    val occurredAt: Long,
    val payee: String? = null,
    val categoryId: String,
    val paymentMethod: PaymentMethod,
    val bankAppId: String? = null,
    val description: String,
    val confidence: Double
)

/** Campos que la usuaria puede corregir desde la lista de gastos (plan, tarea 10). */
data class ExpenseEdit(
    val amountCents: Long,
    val categoryId: String,
    val payee: String?,
    val occurredAt: Long,
    val description: String
)

/** Resultado atómico de [ExpenseRepository.completeWithExpenses]. */
sealed interface CompleteWithExpensesResult {
    /** Los gastos quedaron guardados y la captura pasó a `DONE`. */
    data class Saved(val capture: Capture, val expenses: List<Expense>) : CompleteWithExpensesResult

    /**
     * La captura tiene gastos editados o borrados por la usuaria ([Capture.expensesModifiedByUser]) y
     * no se pidió pisarlos: los gastos quedaron intactos y la captura pasó a `DONE`.
     */
    data class SkippedUserModified(val capture: Capture) : CompleteWithExpensesResult

    /** La captura ya no estaba en `PROCESSING` (otra corrida la movió); no se tocó nada. */
    data class NotProcessing(val current: Capture) : CompleteWithExpensesResult

    /** La captura se borró mientras se procesaba; no se insertó nada. */
    data object Deleted : CompleteWithExpensesResult
}

/** Punto de entrada a los gastos: lectura, edición, borrado y cierre del procesamiento. */
class ExpenseRepository(
    private val database: GastosDatabase,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    private val dao = database.expenseDao()
    private val captureDao = database.captureDao()

    /** Todos los gastos con el nombre de su categoría, del más reciente al más antiguo. */
    fun observeAll(): Flow<List<ExpenseWithCategory>> = dao.observeAll()

    /** Los gastos de una captura, del más reciente al más antiguo (como la lista). */
    fun observeByCapture(captureId: String): Flow<List<ExpenseWithCategory>> = dao.observeByCapture(captureId)

    suspend fun get(id: String): Expense? = dao.get(id)

    /** Los gastos de una captura en orden cronológico (más antiguo primero). */
    suspend fun getByCapture(captureId: String): List<Expense> = dao.getByCapture(captureId)

    /**
     * Si la usuaria editó o borró algún gasto de la captura. La tarea 10 lo usa para pedir confirmación
     * antes de un reproceso manual que pise sus correcciones.
     */
    suspend fun hasUserChanges(captureId: String): Boolean = captureDao.get(captureId)?.expensesModifiedByUser == true

    /**
     * Única vía del procesamiento para guardar el resultado: en **una sola transacción** verifica que
     * la captura siga en `PROCESSING`, reemplaza sus gastos y la pasa a `DONE` (`Capture.complete`).
     * Si el proceso muere a mitad, no queda nada a medias; y una corrida rezagada (la captura ya no
     * está en `PROCESSING`) no toca nada.
     *
     * Reglas:
     * - **Automático** ([overwriteUserChanges] = `false`): si la captura está marcada
     *   ([Capture.expensesModifiedByUser]), **no inserta nada** y solo la pasa a `DONE`
     *   ([CompleteWithExpensesResult.SkippedUserModified]); así nunca duplica un gasto corregido ni
     *   resucita uno borrado (plan: "el procesamiento nunca duplica gastos"). Si no está marcada,
     *   reemplaza todos los gastos (ninguno fue editado, porque editar marca la captura).
     * - **Reproceso manual confirmado** ([overwriteUserChanges] = `true`, acción explícita de la
     *   usuaria o del autor tras `hasUserChanges`): borra los no editados, **conserva los editados**
     *   (nunca se pierde una edición) e inserta los nuevos, así que puede quedar un duplicado de un
     *   gasto ya corregido, que se borra con dos toques. La marca no se modifica.
     *
     * Con [drafts] vacío solo se borran los no editados (la captura queda "sin gasto").
     *
     * @throws android.database.sqlite.SQLiteConstraintException si algún `categoryId` no existe; la
     *   transacción entera se revierte (los gastos previos y el estado siguen como estaban).
     */
    suspend fun completeWithExpenses(
        captureId: String,
        drafts: List<ExpenseDraft>,
        overwriteUserChanges: Boolean = false
    ): CompleteWithExpensesResult {
        drafts.forEach { it.validate() }
        return database.withTransaction {
            val current = captureDao.get(captureId) ?: return@withTransaction CompleteWithExpensesResult.Deleted
            if (current.status != CaptureStatus.PROCESSING) {
                return@withTransaction CompleteWithExpensesResult.NotProcessing(current)
            }
            val done = current.complete()
            if (current.expensesModifiedByUser && !overwriteUserChanges) {
                captureDao.update(done)
                return@withTransaction CompleteWithExpensesResult.SkippedUserModified(done)
            }
            dao.deleteUneditedByCapture(captureId)
            val inserted = drafts.map { it.toExpense(captureId) }
            dao.insertAll(inserted)
            captureDao.update(done)
            CompleteWithExpensesResult.Saved(done, inserted)
        }
    }

    /**
     * Corrige un gasto, lo marca como editado (`editedByUser = true`) y marca su captura
     * ([Capture.expensesModifiedByUser]), todo en la misma transacción.
     * @return `true` si el gasto existía.
     */
    suspend fun edit(id: String, edit: ExpenseEdit): Boolean {
        require(edit.amountCents > 0) { "Expense amount must be positive" }
        require(edit.occurredAt >= 0) { "Negative expense time" }
        return database.withTransaction {
            val current = dao.get(id) ?: return@withTransaction false
            dao.update(
                current.copy(
                    amountCents = edit.amountCents,
                    categoryId = edit.categoryId,
                    payee = edit.payee,
                    occurredAt = edit.occurredAt,
                    description = edit.description,
                    editedByUser = true
                )
            )
            captureDao.markExpensesModified(current.captureId)
            true
        }
    }

    /** Borra un gasto y marca su captura ([Capture.expensesModifiedByUser]). @return `true` si existía. */
    suspend fun delete(id: String): Boolean = database.withTransaction {
        val current = dao.get(id) ?: return@withTransaction false
        dao.delete(id)
        captureDao.markExpensesModified(current.captureId)
        true
    }

    private fun ExpenseDraft.validate() {
        require(amountCents > 0) { "Expense amount must be positive" }
        require(occurredAt >= 0) { "Negative expense time" }
        require(confidence in 0.0..1.0) { "Confidence must be between 0 and 1" }
    }

    private fun ExpenseDraft.toExpense(captureId: String) = Expense(
        id = newId(),
        captureId = captureId,
        amountCents = amountCents,
        occurredAt = occurredAt,
        payee = payee,
        categoryId = categoryId,
        paymentMethod = paymentMethod,
        bankAppId = bankAppId,
        description = description,
        confidence = confidence
    )
}
