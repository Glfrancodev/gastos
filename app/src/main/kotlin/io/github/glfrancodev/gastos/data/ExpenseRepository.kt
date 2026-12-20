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

/** Punto de entrada a los gastos: lectura, edición, borrado y reemplazo por reproceso. */
class ExpenseRepository(
    private val database: GastosDatabase,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    private val dao = database.expenseDao()
    private val captureDao = database.captureDao()

    /** Todos los gastos con el nombre de su categoría, del más reciente al más antiguo. */
    fun observeAll(): Flow<List<ExpenseWithCategory>> = dao.observeAll()

    /** Los gastos de una captura. */
    fun observeByCapture(captureId: String): Flow<List<ExpenseWithCategory>> = dao.observeByCapture(captureId)

    suspend fun get(id: String): Expense? = dao.get(id)

    suspend fun getByCapture(captureId: String): List<Expense> = dao.getByCapture(captureId)

    /**
     * Reemplaza los gastos de una captura con el resultado de un procesamiento nuevo, de forma
     * atómica (una sola transacción) y **sin perder ediciones**:
     *
     * 1. Borra los gastos de la captura con `editedByUser = false`.
     * 2. Conserva los gastos con `editedByUser = true`, tal cual.
     * 3. Inserta **todos** los [drafts] como gastos nuevos (`editedByUser = false`).
     *
     * Decisión (el plan solo dice "reemplaza los no editados y conserva los editados"): un gasto
     * editado **no bloquea** ningún ítem del resultado nuevo, porque los ítems no tienen identidad
     * estable entre procesamientos. Se elige la opción que nunca pierde una edición; el costo es que
     * si el reproceso vuelve a producir el ítem que ella ya corrigió, queda un duplicado que se
     * borra con dos toques. Tampoco se "resucita" nada: un gasto que ella borró vuelve a aparecer
     * si el reproceso lo produce de nuevo.
     *
     * Con [drafts] vacío solo se borran los no editados (la captura queda "sin gasto").
     *
     * @return los gastos insertados, o `null` si la captura ya no existe (se borró mientras se
     *   procesaba; no se inserta nada).
     * @throws android.database.sqlite.SQLiteConstraintException si algún `categoryId` no existe;
     *   en ese caso la transacción entera se revierte y no se pierde nada.
     */
    suspend fun replaceForCapture(captureId: String, drafts: List<ExpenseDraft>): List<Expense>? {
        drafts.forEach { require(it.amountCents > 0) { "Expense amount must be positive" } }
        return database.withTransaction {
            if (captureDao.get(captureId) == null) return@withTransaction null
            dao.deleteUneditedByCapture(captureId)
            val inserted = drafts.map { it.toExpense(captureId) }
            dao.insertAll(inserted)
            inserted
        }
    }

    /**
     * Corrige un gasto y lo marca como editado por la usuaria (`editedByUser = true`).
     * @return `true` si el gasto existía.
     */
    suspend fun edit(id: String, edit: ExpenseEdit): Boolean {
        require(edit.amountCents > 0) { "Expense amount must be positive" }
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
            ) > 0
        }
    }

    /** Borra un gasto. @return `true` si existía. */
    suspend fun delete(id: String): Boolean = dao.delete(id) > 0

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
