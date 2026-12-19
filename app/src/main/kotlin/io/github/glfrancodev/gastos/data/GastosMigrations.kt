package io.github.glfrancodev.gastos.data

import androidx.room.migration.Migration

/**
 * Manual Room migrations for [GastosDatabase], registered in [GastosDatabase.builder] via
 * `addMigrations(*GastosMigrations.ALL)`.
 *
 * ## Steps to change the database schema
 * 1. Bump [GastosDatabase.VERSION] by 1 (used by `@Database(version = GastosDatabase.VERSION)`).
 * 2. Build the project so KSP and the Room Gradle plugin export `<N>.json` into `app/schemas/`,
 *    and commit that new file. **Never edit an already published schema JSON** (e.g. `1.json`):
 *    doing so breaks migration verification against databases already installed on user devices.
 * 3. Implement the migration: either an `@AutoMigration` on [GastosDatabase] or a manual
 *    `Migration(n, n + 1)` here appended to [ALL].
 * 4. Add a targeted test in `GastosDatabaseMigrationTest` covering the new version transition and
 *    verifying that pre-existing data survives intact (`GastosDatabaseAllMigrationsTest` already
 *    walks every version from [GastosDatabase.FIRST_VERSION] to [GastosDatabase.VERSION]).
 *
 * ## Manual `Migration` vs. `@AutoMigration`
 * - Prefer **`@AutoMigration(from = n, to = n + 1)`** (with an `AutoMigrationSpec` when renaming
 *   or deleting tables/columns) for simple, purely structural changes such as adding a nullable
 *   column, a column with a `defaultValue`, or a new empty table. Room generates and checks the
 *   SQL from the exported schemas automatically. If a spec needs `@ProvidedAutoMigrationSpec`,
 *   register it in both [GastosDatabase.builder] and `MigrationTestHelper`.
 * - Use a **manual `Migration(n, n + 1)`** in [ALL] when the upgrade requires custom SQL or data
 *   seeding—for example, seeding default `Category` rows in F4 (`feat/f4-categorias`), migrating
 *   existing values, or rebuilding a table with complex foreign keys.
 *
 * Destructive migrations (`fallbackToDestructiveMigration*`) are strictly forbidden (plan,
 * section 4) and rejected by [GastosDatabase.init].
 */
object GastosMigrations {
    /**
     * Ordered array of all manual migrations applied by [GastosDatabase].
     *
     * Currently empty because only schema version 1 exists. When adding `MIGRATION_1_2`, register
     * it here in version order:
     * ```kotlin
     * val ALL: Array<Migration> = arrayOf(
     *     MIGRATION_1_2
     * )
     * ```
     */
    val ALL: Array<Migration> = emptyArray()
}
