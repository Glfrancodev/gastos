package io.github.glfrancodev.gastos.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migraciones manuales de Room para [GastosDatabase], registradas en [GastosDatabase.builder].
 *
 * ## Pasos para cambiar el esquema de la base
 * 1. Subí [GastosDatabase.VERSION] en 1 (la anotación `@Database` ya usa esa constante).
 * 2. Compilá para que KSP y el plugin de Room exporten `<N>.json` en `app/schemas/` y versioná ese
 *    archivo nuevo. **Nunca edites un esquema ya publicado** (por ejemplo `1.json`): si lo tocás,
 *    rompés la validación de migraciones contra las bases reales ya instaladas en los celulares.
 * 3. Elegí el tipo de migración según el cambio:
 *    - **Automática:** agregá `@Database(autoMigrations = [AutoMigration(from = n, to = n + 1)])`
 *      en [GastosDatabase], **sin** agregar nada a [ALL]. Si el cambio renombra o borra tablas o
 *      columnas, sumá un `AutoMigrationSpec` (y si usa `@ProvidedAutoMigrationSpec`, registralo
 *      tanto en [GastosDatabase.builder] como en `MigrationTestHelper`).
 *    - **Manual:** escribí un `Migration(n, n + 1)` acá y sumalo al final de [ALL].
 * 4. Agregá un caso en `GastosDatabaseMigrationTest` para la transición nueva verificando que los
 *    datos previos siguen intactos, y sumá la siembra y expectativa de la versión nueva en
 *    `GastosDatabaseAllMigrationsTest`.
 *
 * ## Cuándo elegir `@AutoMigration` vs. `Migration` manual
 * - Preferí **`@AutoMigration`** para cambios puramente estructurales y aditivos (una columna
 *   nullable, una columna con `defaultValue`, una tabla nueva vacía): Room genera y valida el SQL
 *   a partir de los esquemas exportados, evitando errores de SQL a mano.
 * - Usá una **`Migration` manual** en [ALL] cuando necesités SQL a medida o sembrar datos (como
 *   [MIGRATION_1_2], que crea y siembra las categorías iniciales de D12, o al transformar valores
 *   existentes o reconstruir una tabla con claves foráneas complejas).
 *
 * Las migraciones destructivas (`fallbackToDestructiveMigration*`) están terminantemente
 * prohibidas (plan, sección 4) y [GastosDatabase.init] las rechaza al construir la base.
 */
object GastosMigrations {
    /**
     * Versión 1 → 2 (F4, `feat/f4-categorias`): crea la tabla `categories` y siembra las 7
     * categorías iniciales de D12 con SQL literal congelado.
     *
     * No reutiliza [DefaultCategories] a propósito: una migración ya publicada debe ser inmutable.
     * Si en el futuro cambia [DefaultCategories] para instalaciones nuevas, esta migración debe
     * seguir produciendo exactamente las mismas filas e identificadores (importante para claves
     * foráneas como `Expense.categoryId` en F4 tarea 5).
     */
    val MIGRATION_1_2: Migration =
        object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) " +
                        "VALUES ('mercado_comida', 'Mercado/comida', 1, 0)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) " +
                        "VALUES ('casa', 'Casa', 1, 1)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) " +
                        "VALUES ('transporte', 'Transporte', 1, 2)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) " +
                        "VALUES ('salud', 'Salud', 1, 3)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) " +
                        "VALUES ('servicios', 'Servicios (luz, agua, internet)', 1, 4)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) " +
                        "VALUES ('ropa', 'Ropa', 1, 5)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `categories` (`id`, `name`, `enabled`, `sortOrder`) " +
                        "VALUES ('otros', 'Otros', 1, 6)"
                )
            }
        }

    /**
     * Versión 2 → 3 (F4, `feat/f4-modelo-gasto`): crea la tabla `expenses` (vacía) con sus claves
     * foráneas (`captureId` con `ON DELETE CASCADE`, `categoryId` sin acción) e índices, con SQL
     * literal congelado que coincide con `3.json`, y agrega a `captures` la columna
     * `expensesModifiedByUser` (`INTEGER NOT NULL DEFAULT 0`). Las capturas existentes quedan sin marca.
     */
    val MIGRATION_2_3: Migration =
        object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expenses` (" +
                        "`id` TEXT NOT NULL, " +
                        "`captureId` TEXT NOT NULL, " +
                        "`amountCents` INTEGER NOT NULL, " +
                        "`occurredAt` INTEGER NOT NULL, " +
                        "`payee` TEXT, " +
                        "`categoryId` TEXT NOT NULL, " +
                        "`paymentMethod` TEXT NOT NULL, " +
                        "`bankAppId` TEXT, " +
                        "`description` TEXT NOT NULL, " +
                        "`confidence` REAL NOT NULL, " +
                        "`editedByUser` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`), " +
                        "FOREIGN KEY(`captureId`) REFERENCES `captures`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE NO ACTION )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_captureId` ON `expenses` (`captureId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_occurredAt` ON `expenses` (`occurredAt`)")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `expensesModifiedByUser` INTEGER NOT NULL DEFAULT 0")
            }
        }

    /** Lista ordenada e inmutable de todas las migraciones manuales de [GastosDatabase]. */
    val ALL: List<Migration> = listOf(MIGRATION_1_2, MIGRATION_2_3)
}
