package io.github.glfrancodev.gastos.data

import android.content.Context
import androidx.room.Database
import androidx.room.DatabaseConfiguration
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Base de datos principal de la app.
 *
 * El esquema se exporta a `app/schemas/` y se versiona en git. Desde `v0.4.0` (plan, sección 4)
 * están prohibidas las migraciones destructivas (`fallbackToDestructiveMigration*`): cada cambio
 * de esquema lleva su migración probada (ver [GastosMigrations]).
 *
 * En Room 2.8, [RoomDatabase.Builder] arranca por defecto con `requireMigration = true` y
 * `allowDestructiveMigrationOnDowngrade = false`, así que abrir una base cuya versión no tenga
 * migración registrada ya lanza [IllegalStateException] en lugar de borrar las tablas. Además,
 * [init] rechaza explícitamente cualquier [DatabaseConfiguration] que habilite migraciones
 * destructivas para que un `fallbackToDestructiveMigration*` accidental falle al instante al
 * construir la base.
 */
@Database(
    entities = [Capture::class, Category::class, Expense::class],
    version = GastosDatabase.VERSION,
    exportSchema = true
)
abstract class GastosDatabase : RoomDatabase() {
    abstract fun captureDao(): CaptureDao

    abstract fun categoryDao(): CategoryDao

    abstract fun expenseDao(): ExpenseDao

    override fun init(configuration: DatabaseConfiguration) {
        requireNoDestructiveMigration(configuration)
        super.init(configuration)
    }

    companion object {
        const val FILE_NAME = "gastos.db"
        const val FIRST_VERSION = 1
        const val VERSION = 3

        /** Siembra las categorías iniciales de D12 en instalaciones nuevas (`onCreate`). */
        internal val seedCategoriesCallback: Callback =
            object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    DefaultCategories.seedInto(db)
                }
            }

        fun create(context: Context): GastosDatabase = builder(context, FILE_NAME).build()

        internal fun builder(context: Context, name: String = FILE_NAME): Builder<GastosDatabase> =
            Room.databaseBuilder(context.applicationContext, GastosDatabase::class.java, name).apply {
                GastosMigrations.ALL.forEach { addMigrations(it) }
                addCallback(seedCategoriesCallback)
            }

        internal fun inMemoryBuilder(context: Context): Builder<GastosDatabase> =
            Room.inMemoryDatabaseBuilder(context.applicationContext, GastosDatabase::class.java)
                .addCallback(seedCategoriesCallback)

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
