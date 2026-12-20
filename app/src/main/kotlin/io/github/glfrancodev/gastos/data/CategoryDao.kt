package io.github.glfrancodev.gastos.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a la tabla `categories`. Las categorías nunca se borran, solo se habilitan o
 * deshabilitan para que los gastos históricos conserven su categoría (plan, sección 3).
 * La guarda sobre "Otros" (`otros`) vive en el propio `UPDATE` para que no se pueda deshabilitar
 * desde ningún llamador.
 */
@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<Category>>

    /** Categorías habilitadas en orden de presentación (usado por la extracción en F4 tarea 6). */
    @Query("SELECT * FROM categories WHERE enabled = 1 ORDER BY sortOrder ASC, id ASC")
    suspend fun getEnabled(): List<Category>

    @Query("UPDATE categories SET enabled = :enabled WHERE id = :id AND (:enabled = 1 OR id != 'otros')")
    suspend fun updateEnabled(id: String, enabled: Boolean): Int
}
