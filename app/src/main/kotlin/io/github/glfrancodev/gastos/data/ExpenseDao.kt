package io.github.glfrancodev.gastos.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Un gasto junto con el nombre de su categoría (aunque esté deshabilitada), para la lista. */
data class ExpenseWithCategory(@Embedded val expense: Expense, val categoryName: String)

/** Acceso a la tabla `expenses`. Las reglas de reproceso viven en [ExpenseRepository]. */
@Dao
interface ExpenseDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(expenses: List<Expense>)

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun get(id: String): Expense?

    /** En orden cronológico (más antiguo primero), para procesar; la lista de [observeByCapture] va al revés. */
    @Query("SELECT * FROM expenses WHERE captureId = :captureId ORDER BY occurredAt ASC, id ASC")
    suspend fun getByCapture(captureId: String): List<Expense>

    /** Todos los gastos, del más reciente al más antiguo, con el nombre de su categoría. */
    @Query(
        "SELECT e.*, c.name AS categoryName FROM expenses e " +
            "JOIN categories c ON c.id = e.categoryId ORDER BY e.occurredAt DESC, e.id ASC"
    )
    fun observeAll(): Flow<List<ExpenseWithCategory>>

    @Query(
        "SELECT e.*, c.name AS categoryName FROM expenses e " +
            "JOIN categories c ON c.id = e.categoryId WHERE e.captureId = :captureId " +
            "ORDER BY e.occurredAt DESC, e.id ASC"
    )
    fun observeByCapture(captureId: String): Flow<List<ExpenseWithCategory>>

    @Update
    suspend fun update(expense: Expense): Int

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("DELETE FROM expenses WHERE captureId = :captureId AND editedByUser = 0")
    suspend fun deleteUneditedByCapture(captureId: String): Int
}
