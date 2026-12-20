package io.github.glfrancodev.gastos.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Categoría de gasto (plan, sección 3; D6 y D12).
 *
 * - Se siembra con las categorías iniciales de D12 en [GastosMigrations.MIGRATION_1_2] y en el
 *   callback `onCreate` de [GastosDatabase] usando [DefaultCategories] como fuente única.
 * - Nunca se borra, solo se deshabilita: los gastos históricos conservan su categoría.
 * - "Otros" ([OTHER_ID]) es fija y no se puede deshabilitar porque sirve de respaldo cuando un
 *   gasto no encaja en ninguna otra categoría habilitada.
 */
@Entity(tableName = "categories")
data class Category(@PrimaryKey val id: String, val name: String, val enabled: Boolean = true, val sortOrder: Int) {
    /** Si esta categoría es fija ("Otros") y no se puede deshabilitar. */
    val isFixed: Boolean
        get() = id == OTHER_ID

    companion object {
        /** Identificador estable de la categoría de respaldo "Otros". */
        const val OTHER_ID = "otros"
    }
}

/**
 * Fuente única de las categorías sugeridas en D12. La usan tanto [GastosMigrations.MIGRATION_1_2]
 * como el callback `onCreate` de [GastosDatabase] para instalaciones nuevas.
 */
object DefaultCategories {
    /** Lista ordenada de categorías iniciales de D12, todas premarcadas al comienzo. */
    val ALL: List<Category> =
        listOf(
            Category(id = "mercado_comida", name = "Mercado/comida", enabled = true, sortOrder = 0),
            Category(id = "casa", name = "Casa", enabled = true, sortOrder = 1),
            Category(id = "transporte", name = "Transporte", enabled = true, sortOrder = 2),
            Category(id = "salud", name = "Salud", enabled = true, sortOrder = 3),
            Category(id = "servicios", name = "Servicios (luz, agua, internet)", enabled = true, sortOrder = 4),
            Category(id = "ropa", name = "Ropa", enabled = true, sortOrder = 5),
            Category(id = Category.OTHER_ID, name = "Otros", enabled = true, sortOrder = 6)
        )

    /**
     * Siembra [ALL] en la tabla `categories` sin duplicar ni sobrescribir filas existentes
     * (`INSERT OR IGNORE`).
     */
    fun seedInto(db: SupportSQLiteDatabase) {
        ALL.forEach { category ->
            db.execSQL(
                "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) VALUES (?, ?, ?, ?)",
                arrayOf<Any>(
                    category.id,
                    category.name,
                    if (category.enabled) 1 else 0,
                    category.sortOrder
                )
            )
        }
    }
}
