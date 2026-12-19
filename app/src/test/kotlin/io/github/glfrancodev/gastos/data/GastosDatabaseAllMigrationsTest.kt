package io.github.glfrancodev.gastos.data

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import assertk.assertThat
import assertk.assertions.containsExactly
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner

/**
 * Parameterized migration test that starts from every published schema version
 * (`1..GastosDatabase.VERSION`) and migrates up to [GastosDatabase.VERSION] using the real
 * migrations registered in [GastosDatabase].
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
    fun migrateFromVersionToCurrentPreservesExistingCaptures() = runBlocking {
        val dbName = "all-migrations-from-v$startVersion.db"

        helper.createDatabase(dbName, startVersion).use { db ->
            seedDatabase(db, startVersion)
        }

        helper.runMigrationsAndValidate(
            dbName,
            GastosDatabase.VERSION,
            true,
            *GastosMigrations.ALL
        ).close()

        val roomDb = GastosDatabase.builder(context, dbName).build()
        helper.closeWhenFinished(roomDb)

        val stored = roomDb.captureDao().observeAll().first()
        assertThat(stored).containsExactly(
            GastosDatabaseMigrationTest.SAMPLE_BANK_CAPTURE,
            GastosDatabaseMigrationTest.SAMPLE_CASH_CAPTURE
        )
    }

    private fun seedDatabase(db: SupportSQLiteDatabase, version: Int) {
        when (version) {
            1 -> GastosDatabaseMigrationTest.insertSampleV1Captures(db)
            else -> error("Add fictitious seed data for schema version $version")
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "fromVersion={0}")
        fun versions(): List<Array<Any>> = (GastosDatabase.FIRST_VERSION..GastosDatabase.VERSION).map { arrayOf(it) }
    }
}
