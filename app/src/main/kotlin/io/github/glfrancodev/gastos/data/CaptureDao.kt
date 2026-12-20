package io.github.glfrancodev.gastos.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CaptureDao {
    /** Aborta si el id ya existe (nunca sobrescribe). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(capture: Capture)

    @Update
    suspend fun update(capture: Capture)

    @Query("SELECT * FROM captures WHERE id = :id")
    suspend fun get(id: String): Capture?

    @Query("SELECT * FROM captures ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Capture>>

    @Query("SELECT * FROM captures WHERE status = :status ORDER BY createdAt ASC")
    suspend fun getByStatus(status: CaptureStatus): List<Capture>

    @Query(
        "SELECT * FROM captures WHERE status = :status " +
            "AND (processingStartedAt IS NULL OR processingStartedAt < :cutoffMs)"
    )
    suspend fun getStuckProcessing(cutoffMs: Long, status: CaptureStatus = CaptureStatus.PROCESSING): List<Capture>

    @Query("UPDATE captures SET ocrText = :text WHERE id = :id AND ocrText IS NULL")
    suspend fun setOcrTextIfAbsent(id: String, text: String): Int

    @Query("UPDATE captures SET expensesModifiedByUser = 1 WHERE id = :id")
    suspend fun markExpensesModified(id: String): Int

    @Query("DELETE FROM captures WHERE id = :id")
    suspend fun delete(id: String)
}
