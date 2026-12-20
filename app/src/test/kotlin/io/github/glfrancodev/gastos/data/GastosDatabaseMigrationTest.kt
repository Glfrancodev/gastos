package io.github.glfrancodev.gastos.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isGreaterThan
import assertk.assertions.isGreaterThanOrEqualTo
import assertk.assertions.isLessThan
import assertk.assertions.isLessThanOrEqualTo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GastosDatabaseMigrationTest {
    @get:Rule
    val helper: MigrationTestHelper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            GastosDatabase::class.java
        )

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun version1SchemaMatchesCurrentEntitiesAndPreservesData() = runBlocking {
        val dbName = "migration-v1-test.db"

        helper.createDatabase(dbName, 1).use { db ->
            insertSampleV1Captures(db)
        }

        helper.runMigrationsAndValidate(
            dbName,
            GastosDatabase.VERSION,
            true,
            *GastosMigrations.ALL.toTypedArray()
        ).close()

        val roomDb = GastosDatabase.builder(context, dbName).build()
        helper.closeWhenFinished(roomDb)

        val stored = roomDb.captureDao().observeAll().first()
        assertThat(stored).containsExactly(SAMPLE_BANK_CAPTURE, SAMPLE_CASH_CAPTURE)
        assertThat(roomDb.captureDao().get(SAMPLE_BANK_CAPTURE.id)).isEqualTo(SAMPLE_BANK_CAPTURE)
        assertThat(roomDb.captureDao().get(SAMPLE_CASH_CAPTURE.id)).isEqualTo(SAMPLE_CASH_CAPTURE)
        assertThat(roomDb.categoryDao().getAll()).isEqualTo(DefaultCategories.ALL)
    }

    @Test
    fun migrate1To2PreservesCapturesAndSeedsDefaultCategories() = runBlocking {
        val dbName = "migration-1-to-2-test.db"

        helper.createDatabase(dbName, 1).use { db ->
            insertSampleV1Captures(db)
        }

        helper.runMigrationsAndValidate(
            dbName,
            2,
            true,
            GastosMigrations.MIGRATION_1_2
        ).use { migratedDb ->
            // Verificar que volver a correr la siembra es idempotente y no duplica filas.
            DefaultCategories.seedInto(migratedDb)
        }

        val roomDb = GastosDatabase.builder(context, dbName).build()
        helper.closeWhenFinished(roomDb)

        val storedCaptures = roomDb.captureDao().observeAll().first()
        assertThat(storedCaptures).containsExactly(SAMPLE_BANK_CAPTURE, SAMPLE_CASH_CAPTURE)

        val storedCategories = roomDb.categoryDao().getAll()
        assertThat(storedCategories).isEqualTo(DefaultCategories.ALL)
    }

    @Test
    fun freshInstallSeedsDefaultCategoriesWithoutDuplicatesAndPreservesEditsOnReopen() = runBlocking {
        val dbName = "fresh-install-categories.db"

        val firstOpen = GastosDatabase.builder(context, dbName).build()
        try {
            assertThat(firstOpen.categoryDao().getAll()).isEqualTo(DefaultCategories.ALL)
            firstOpen.categoryDao().updateEnabled("ropa", false)
        } finally {
            firstOpen.close()
        }

        // Reabrir la misma base no debe volver a sembrar ni sobrescribir los cambios.
        val secondOpen = GastosDatabase.builder(context, dbName).build()
        helper.closeWhenFinished(secondOpen)

        val categories = secondOpen.categoryDao().getAll()
        assertThat(categories.size).isEqualTo(DefaultCategories.ALL.size)
        assertThat(secondOpen.categoryDao().get("ropa")?.enabled).isEqualTo(false)
        assertThat(secondOpen.categoryDao().get(Category.OTHER_ID)?.enabled).isEqualTo(true)
        assertThat(categories.map { it.id }.distinct().size).isEqualTo(categories.size)
        assertThat(categories.any { it.id == "ropa" && it.enabled }).isFalse()
    }

    /**
     * Verifica que un downgrade sin migración falla con [IllegalStateException] y deja intactas
     * las filas existentes. Los upgrades sin migración quedan cubiertos por
     * [registeredMigrationsFormCompleteChainWithoutGapsOrDuplicates] y por
     * [GastosDatabaseAllMigrationsTest].
     */
    @Test
    fun missingMigrationOnDowngradeFailsWithIllegalStateExceptionWithoutWipingData() {
        val dbName = GastosDatabase.FILE_NAME

        helper.createDatabase(dbName, 1).use { db ->
            insertSampleV1Captures(db)
            db.execSQL("PRAGMA user_version = ${GastosDatabase.VERSION + 1}")
        }

        val roomDb = GastosDatabase.create(context)
        try {
            assertThrows(IllegalStateException::class.java) {
                runBlocking { roomDb.captureDao().get(SAMPLE_BANK_CAPTURE.id) }
            }
        } finally {
            roomDb.close()
        }

        val rawDb = SQLiteDatabase.openDatabase(
            context.getDatabasePath(dbName).path,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        rawDb.use { db ->
            assertThat(db.version).isEqualTo(GastosDatabase.VERSION + 1)
            db.rawQuery("SELECT id FROM captures ORDER BY createdAt DESC", null).use { cursor ->
                val ids = mutableListOf<String>()
                while (cursor.moveToNext()) {
                    ids += cursor.getString(0)
                }
                assertThat(ids).containsExactly(SAMPLE_BANK_CAPTURE.id, SAMPLE_CASH_CAPTURE.id)
            }
        }
    }

    @Test
    fun registeredMigrationsFormCompleteChainWithoutGapsOrDuplicates() {
        val roomDb = GastosDatabase.builder(context, "migration-chain-test.db").build()
        helper.closeWhenFinished(roomDb)

        val allMigrations = GastosMigrations.ALL + roomDb.createAutoMigrations(emptyMap())
        val transitions = allMigrations.map { it.startVersion to it.endVersion }

        // Sin duplicados (ni repetidos en ALL ni solapados entre ALL y @AutoMigration).
        assertThat(transitions.size).isEqualTo(transitions.toSet().size)

        if (GastosDatabase.VERSION == GastosDatabase.FIRST_VERSION) {
            assertThat(allMigrations).isEmpty()
            return
        }

        transitions.forEach { (from, to) ->
            assertThat(from).isGreaterThanOrEqualTo(GastosDatabase.FIRST_VERSION)
            assertThat(from).isLessThan(GastosDatabase.VERSION)
            assertThat(to).isGreaterThan(from)
            assertThat(to).isLessThanOrEqualTo(GastosDatabase.VERSION)
        }

        val expectedSteps = (GastosDatabase.FIRST_VERSION until GastosDatabase.VERSION).map { it to (it + 1) }
        expectedSteps.forEach { step ->
            assertThat(transitions).contains(step)
        }
    }

    @Test
    fun initRejectsAllDestructiveMigrationConfigurations() {
        val destructiveBuilders = listOf(
            { GastosDatabase.builder(context, "destructive-all-true.db").fallbackToDestructiveMigration(true) },
            { GastosDatabase.builder(context, "destructive-all-false.db").fallbackToDestructiveMigration(false) },
            {
                GastosDatabase.builder(context, "destructive-downgrade-true.db")
                    .fallbackToDestructiveMigrationOnDowngrade(true)
            },
            {
                GastosDatabase.builder(context, "destructive-downgrade-false.db")
                    .fallbackToDestructiveMigrationOnDowngrade(false)
            },
            {
                GastosDatabase.builder(context, "destructive-from-true.db")
                    .fallbackToDestructiveMigrationFrom(true, GastosDatabase.FIRST_VERSION)
            },
            {
                GastosDatabase.builder(context, "destructive-from-false.db")
                    .fallbackToDestructiveMigrationFrom(false, GastosDatabase.FIRST_VERSION)
            }
        )

        destructiveBuilders.forEach { makeBuilder ->
            assertThrows(IllegalArgumentException::class.java) {
                makeBuilder().build()
            }
        }
    }

    @Test
    fun createBuildsDatabaseWithoutDestructiveMigrations(): Unit = runBlocking {
        val db = GastosDatabase.create(context)
        helper.closeWhenFinished(db)

        db.captureDao().insert(SAMPLE_CASH_CAPTURE)
        assertThat(db.captureDao().get(SAMPLE_CASH_CAPTURE.id)).isEqualTo(SAMPLE_CASH_CAPTURE)
    }

    companion object {
        private val SAMPLE_BANK_CAPTURE = Capture(
            id = "capture-bank-1",
            createdAt = 1_700_000_002_000L,
            sourcePackage = "com.example.bank",
            bankAppId = "com.example.bank",
            screenshotFile = "capture-bank-1.png",
            screenText = "Sample receipt text",
            audioFile = "capture-bank-1.m4a",
            audioDurationMs = 4_500L,
            ocrText = "Sample OCR text",
            transcriptText = "Sample audio transcript",
            status = CaptureStatus.PROCESSING,
            attempts = 2,
            lastError = "TIMEOUT",
            processingStartedAt = 1_700_000_003_000L
        )

        private val SAMPLE_CASH_CAPTURE = Capture(
            id = "capture-cash-1",
            createdAt = 1_700_000_001_000L,
            sourcePackage = null,
            bankAppId = null,
            screenshotFile = null,
            screenText = null,
            audioFile = "capture-cash-1.m4a",
            audioDurationMs = 1_200L,
            ocrText = null,
            transcriptText = null,
            status = CaptureStatus.PENDING,
            attempts = 0,
            lastError = null,
            processingStartedAt = null
        )

        private fun insertSampleV1Captures(db: SupportSQLiteDatabase) {
            listOf(SAMPLE_BANK_CAPTURE, SAMPLE_CASH_CAPTURE).forEach { capture ->
                val values = ContentValues().apply {
                    put("id", capture.id)
                    put("createdAt", capture.createdAt)
                    put("sourcePackage", capture.sourcePackage)
                    put("bankAppId", capture.bankAppId)
                    put("screenshotFile", capture.screenshotFile)
                    put("screenText", capture.screenText)
                    put("audioFile", capture.audioFile)
                    put("audioDurationMs", capture.audioDurationMs)
                    put("ocrText", capture.ocrText)
                    put("transcriptText", capture.transcriptText)
                    put("status", capture.status.name)
                    put("attempts", capture.attempts)
                    put("lastError", capture.lastError)
                    put("processingStartedAt", capture.processingStartedAt)
                }
                db.insert("captures", SQLiteDatabase.CONFLICT_ABORT, values)
            }
        }
    }
}
