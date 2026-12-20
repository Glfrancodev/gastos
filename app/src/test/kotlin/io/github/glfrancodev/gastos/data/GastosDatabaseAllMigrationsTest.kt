package io.github.glfrancodev.gastos.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner

/**
 * Plantilla parametrizada de migraciones: recorre todas las versiones publicadas
 * (`1..GastosDatabase.VERSION`) y migra cada una hasta [GastosDatabase.VERSION] usando las
 * migraciones reales registradas en [GastosDatabase].
 *
 * Con `VERSION == 1` ejecuta un único caso base para dejar lista la infraestructura. Cuando se
 * agreguen nuevas versiones, cada versión siembra sus datos ficticios con el esquema de esa
 * versión y verifica sus propias expectativas en [assertMigratedData], sin acoplarse a constantes
 * compartidas de entidades que puedan cambiar más adelante.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class GastosDatabaseAllMigrationsTest(private val startVersion: Int) {
    @get:Rule
    val helper: MigrationTestHelper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            GastosDatabase::class.java
        )

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun migrateFromVersionToCurrentPreservesSeededData(): Unit = runBlocking {
        val dbName = "all-migrations-from-v$startVersion.db"

        helper.createDatabase(dbName, startVersion).use { db ->
            seedDatabase(db, startVersion)
        }

        helper.runMigrationsAndValidate(
            dbName,
            GastosDatabase.VERSION,
            true,
            *GastosMigrations.ALL.toTypedArray()
        ).close()

        val roomDb = GastosDatabase.builder(context, dbName).build()
        helper.closeWhenFinished(roomDb)

        assertMigratedData(roomDb, startVersion)
    }

    private fun seedDatabase(db: SupportSQLiteDatabase, version: Int) {
        when (version) {
            1 -> seedV1(db)
            2 -> seedV2(db)
            else -> error("Agregá datos ficticios de siembra para la versión $version")
        }
    }

    private suspend fun assertMigratedData(db: GastosDatabase, fromVersion: Int) {
        when (fromVersion) {
            1 -> assertV1DataSurvived(db)
            2 -> assertV2DataSurvived(db)
            else -> error("Agregá las expectativas de migración para la versión $fromVersion")
        }
    }

    private fun seedV1(db: SupportSQLiteDatabase) {
        val values = ContentValues().apply {
            put("id", V1_CAPTURE_ID)
            put("createdAt", V1_CREATED_AT)
            put("sourcePackage", "com.example.bank")
            put("bankAppId", "com.example.bank")
            put("screenshotFile", "$V1_CAPTURE_ID.png")
            put("screenText", "Sample v1 text")
            put("audioFile", "$V1_CAPTURE_ID.m4a")
            put("audioDurationMs", 2_500L)
            put("status", "PENDING")
            put("attempts", 0)
        }
        db.insert("captures", SQLiteDatabase.CONFLICT_ABORT, values)
    }

    private fun seedV2(db: SupportSQLiteDatabase) {
        val captureValues = ContentValues().apply {
            put("id", V2_CAPTURE_ID)
            put("createdAt", V2_CREATED_AT)
            put("audioFile", "$V2_CAPTURE_ID.m4a")
            put("audioDurationMs", 1_800L)
            put("status", "DONE")
            put("attempts", 1)
        }
        db.insert("captures", SQLiteDatabase.CONFLICT_ABORT, captureValues)

        EXPECTED_D12_CATEGORIES.forEach { category ->
            val values = ContentValues().apply {
                put("id", category.id)
                put("name", category.name)
                put("enabled", if (category.id == "ropa") 0 else 1)
                put("sortOrder", category.sortOrder)
            }
            db.insert("categories", SQLiteDatabase.CONFLICT_ABORT, values)
        }
    }

    private suspend fun assertV1DataSurvived(db: GastosDatabase) {
        val capture = db.captureDao().get(V1_CAPTURE_ID)
        assertThat(capture).isNotNull()
        assertThat(capture?.createdAt).isEqualTo(V1_CREATED_AT)
        assertThat(capture?.bankAppId).isEqualTo("com.example.bank")
        assertThat(capture?.audioFile).isEqualTo("$V1_CAPTURE_ID.m4a")
        assertThat(capture?.status).isEqualTo(CaptureStatus.PENDING)
        assertThat(db.categoryDao().observeAll().first()).isEqualTo(EXPECTED_D12_CATEGORIES)
    }

    private suspend fun assertV2DataSurvived(db: GastosDatabase) {
        val capture = db.captureDao().get(V2_CAPTURE_ID)
        assertThat(capture).isNotNull()
        assertThat(capture?.createdAt).isEqualTo(V2_CREATED_AT)
        assertThat(capture?.status).isEqualTo(CaptureStatus.DONE)

        val categories = db.categoryDao().observeAll().first()
        assertThat(categories.size).isEqualTo(EXPECTED_D12_CATEGORIES.size)
        assertThat(categories.first { it.id == "ropa" }.enabled).isEqualTo(false)
        assertThat(categories.first { it.id == Category.OTHER_ID }.enabled).isEqualTo(true)
    }

    companion object {
        private const val V1_CAPTURE_ID = "v1-seed-capture"
        private const val V1_CREATED_AT = 1_700_000_010_000L
        private const val V2_CAPTURE_ID = "v2-seed-capture"
        private const val V2_CREATED_AT = 1_700_000_020_000L

        private val EXPECTED_D12_CATEGORIES =
            listOf(
                Category(id = "mercado_comida", name = "Mercado/comida", enabled = true, sortOrder = 0),
                Category(id = "casa", name = "Casa", enabled = true, sortOrder = 1),
                Category(id = "transporte", name = "Transporte", enabled = true, sortOrder = 2),
                Category(id = "salud", name = "Salud", enabled = true, sortOrder = 3),
                Category(id = "servicios", name = "Servicios (luz, agua, internet)", enabled = true, sortOrder = 4),
                Category(id = "ropa", name = "Ropa", enabled = true, sortOrder = 5),
                Category(id = "otros", name = "Otros", enabled = true, sortOrder = 6)
            )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "fromVersion={0}")
        fun versions(): List<Array<Any>> = (GastosDatabase.FIRST_VERSION..GastosDatabase.VERSION).map { arrayOf(it) }
    }
}
