package io.github.glfrancodev.gastos.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a la tabla `categories`. Las categorías nunca se borran, solo se habilitan o
 * deshabilitan para que los gastos históricos conserven su categoría (plan, sección 3).
 */
@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories WHERE enabled = 1 ORDER BY sortOrder ASC, id ASC")
    fun observeEnabled(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAll(): List<Category>

    @Query("SELECT * FROM categories WHERE enabled = 1 ORDER BY sortOrder ASC, id ASC")
    suspend fun getEnabled(): List<Category>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun get(id: String): Category?

    @Query("UPDATE categories SET enabled = :enabled WHERE id = :id")
    suspend fun updateEnabled(id: String, enabled: Boolean): Int
}
