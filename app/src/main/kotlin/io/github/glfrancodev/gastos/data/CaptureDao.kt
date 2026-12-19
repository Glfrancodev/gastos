package io.github.glfrancodev.gastos.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CaptureDao {
    @Insert
    suspend fun insert(capture: Capture)

    @Update
    suspend fun update(capture: Capture)

    @Query("SELECT * FROM captures WHERE id = :id")
    suspend fun get(id: String): Capture?

    @Query("SELECT * FROM captures ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Capture>>

    @Query("SELECT * FROM captures WHERE status = :status ORDER BY createdAt ASC")
    suspend fun getByStatus(status: CaptureStatus): List<Capture>

    @Query("SELECT * FROM captures WHERE status = 'PROCESSING' AND processingStartedAt < :cutoffMs")
    suspend fun getStuckProcessing(cutoffMs: Long): List<Capture>

    @Query("DELETE FROM captures WHERE id = :id")
    suspend fun delete(id: String)
}
