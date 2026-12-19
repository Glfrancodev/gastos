package io.github.glfrancodev.gastos.data

import androidx.room.migration.Migration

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
 * - Usá una **`Migration` manual** en [ALL] cuando necesités SQL a medida o sembrar datos (por
 *   ejemplo, sembrar las categorías iniciales en F4 `feat/f4-categorias`, transformar valores
 *   existentes o reconstruir una tabla con claves foráneas complejas).
 *
 * Las migraciones destructivas (`fallbackToDestructiveMigration*`) están terminantemente
 * prohibidas (plan, sección 4) y [GastosDatabase.init] las rechaza al construir la base.
 */
object GastosMigrations {
    /**
     * Lista ordenada e inmutable de todas las migraciones manuales de [GastosDatabase].
     *
     * Por ahora está vacía porque solo existe la versión 1. Cuando toque sumar una migración
     * manual, registrala acá en orden de versión:
     * ```kotlin
     * val ALL: List<Migration> = listOf(
     *     MIGRATION_1_2
     * )
     * ```
     */
    val ALL: List<Migration> = emptyList()
}
