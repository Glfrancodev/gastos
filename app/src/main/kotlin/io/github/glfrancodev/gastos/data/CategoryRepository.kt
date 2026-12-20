package io.github.glfrancodev.gastos.data

import kotlinx.coroutines.flow.Flow

/**
 * Punto de entrada a las categorías de gasto (D6 y D12).
 *
 * Las categorías nunca se borran, solo se habilitan o deshabilitan. La categoría de respaldo
 * "Otros" ([Category.OTHER_ID]) no se puede deshabilitar para garantizar que la extracción de F4
 * siempre tenga adónde enviar los gastos que no encajen en otra categoría habilitada.
 */
class CategoryRepository(database: GastosDatabase) {
    private val dao = database.categoryDao()

    /** Todas las categorías (habilitadas y deshabilitadas), en su orden de presentación. */
    fun observeAll(): Flow<List<Category>> = dao.observeAll()

    /** Solo las categorías habilitadas, en su orden de presentación. */
    fun observeEnabled(): Flow<List<Category>> = dao.observeEnabled()

    suspend fun getAll(): List<Category> = dao.getAll()

    /** Categorías habilitadas que la IA puede usar al clasificar un gasto. */
    suspend fun getEnabled(): List<Category> = dao.getEnabled()

    suspend fun get(id: String): Category? = dao.get(id)

    /**
     * Habilita o deshabilita la categoría con [id].
     *
     * @return `true` si se actualizó una fila existente; `false` si la categoría no existe o si se
     *   intentó deshabilitar "Otros" ([Category.OTHER_ID]).
     */
    suspend fun setEnabled(id: String, enabled: Boolean): Boolean {
        if (!enabled && id == Category.OTHER_ID) return false
        return dao.updateEnabled(id = id, enabled = enabled) > 0
    }
}
