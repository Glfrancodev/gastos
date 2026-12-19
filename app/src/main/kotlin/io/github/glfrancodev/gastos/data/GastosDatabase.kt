package io.github.glfrancodev.gastos.data

import android.content.Context
import androidx.room.Database
import androidx.room.DatabaseConfiguration
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Main Room database for the app.
 *
 * The schema is exported to `app/schemas/` and versioned in git. Starting from `v0.4.0` (plan,
 * section 4), destructive migrations (`fallbackToDestructiveMigration*`) are strictly forbidden:
 * every schema change requires a tested migration (see [GastosMigrations]).
 *
 * In Room 2.8, [RoomDatabase.Builder] defaults to `requireMigration = true` and
 * `allowDestructiveMigrationOnDowngrade = false`, so opening a database whose version lacks a
 * registered migration already throws [IllegalStateException] instead of wiping user tables. In
 * addition, [init] explicitly rejects any [DatabaseConfiguration] that opts into destructive
 * migrations so accidental `fallbackToDestructiveMigration*` calls fail fast when building the
 * database.
 */
@Database(entities = [Capture::class], version = GastosDatabase.VERSION, exportSchema = true)
abstract class GastosDatabase : RoomDatabase() {
    abstract fun captureDao(): CaptureDao

    override fun init(configuration: DatabaseConfiguration) {
        requireNoDestructiveMigration(configuration)
        super.init(configuration)
    }

    companion object {
        const val FILE_NAME = "gastos.db"
        const val FIRST_VERSION = 1
        const val VERSION = 1

        fun create(context: Context): GastosDatabase = builder(context, FILE_NAME).build()

        // RoomDatabase.Builder.addMigrations only exposes a vararg overload and runs once per process.
        @Suppress("SpreadOperator")
        internal fun builder(context: Context, name: String = FILE_NAME): Builder<GastosDatabase> =
            Room.databaseBuilder(context.applicationContext, GastosDatabase::class.java, name)
                .addMigrations(*GastosMigrations.ALL)

        private fun requireNoDestructiveMigration(configuration: DatabaseConfiguration) {
            require(configuration.requireMigration) {
                "Destructive migrations are forbidden in GastosDatabase"
            }
            require(!configuration.allowDestructiveMigrationOnDowngrade) {
                "Destructive downgrade migrations are forbidden in GastosDatabase"
            }
            require(!configuration.allowDestructiveMigrationForAllTables) {
                "Destructive migrations for all tables are forbidden in GastosDatabase"
            }
            for (version in FIRST_VERSION..VERSION) {
                require(configuration.isMigrationRequired(version, version + 1)) {
                    "Destructive migration from version $version is forbidden in GastosDatabase"
                }
            }
        }
    }
}
