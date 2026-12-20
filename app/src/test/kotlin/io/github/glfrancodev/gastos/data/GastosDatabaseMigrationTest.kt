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
import assertk.assertions.isNull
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
    fun version1SchemaMatchesCurrentEntitiesAndPreservesData(): Unit = runBlocking {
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
        assertThat(roomDb.categoryDao().observeAll().first()).isEqualTo(EXPECTED_D12_CATEGORIES)
    }

    @Test
    fun migrate1To2PreservesCapturesAndSeedsLiteralD12Categories(): Unit = runBlocking {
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

        val storedCategories = roomDb.categoryDao().observeAll().first()
        assertThat(storedCategories).isEqualTo(EXPECTED_D12_CATEGORIES)
    }

    @Test
    fun migrate2To3KeepsCapturesAndCategoriesAndCreatesWorkingExpensesTable(): Unit = runBlocking {
        val dbName = "migration-2-to-3-test.db"

        helper.createDatabase(dbName, 2).use { db ->
            insertSampleV1Captures(db)
            EXPECTED_D12_CATEGORIES.forEach { category ->
                val values = ContentValues().apply {
                    put("id", category.id)
                    put("name", category.name)
                    put("enabled", if (category.enabled) 1 else 0)
                    put("sortOrder", category.sortOrder)
                }
                db.insert("categories", SQLiteDatabase.CONFLICT_ABORT, values)
            }
        }

        helper.runMigrationsAndValidate(dbName, 3, true, GastosMigrations.MIGRATION_2_3).close()

        val roomDb = GastosDatabase.builder(context, dbName).build()
        helper.closeWhenFinished(roomDb)

        assertThat(roomDb.captureDao().observeAll().first()).containsExactly(SAMPLE_BANK_CAPTURE, SAMPLE_CASH_CAPTURE)
        assertThat(roomDb.categoryDao().observeAll().first()).isEqualTo(EXPECTED_D12_CATEGORIES)
        assertThat(roomDb.expenseDao().observeAll().first()).isEmpty()

        val expense = Expense(
            id = "expense-1",
            captureId = SAMPLE_BANK_CAPTURE.id,
            amountCents = 125_050L,
            occurredAt = SAMPLE_BANK_CAPTURE.createdAt,
            payee = "Tienda",
            categoryId = "casa",
            paymentMethod = PaymentMethod.QR,
            bankAppId = SAMPLE_BANK_CAPTURE.bankAppId,
            description = "Compra",
            confidence = 0.8
        )
        roomDb.expenseDao().insertAll(listOf(expense))
        assertThat(roomDb.expenseDao().get(expense.id)).isEqualTo(expense)

        // La FK de la tabla migrada está activa: cascada al borrar la captura.
        roomDb.captureDao().delete(SAMPLE_BANK_CAPTURE.id)
        assertThat(roomDb.expenseDao().get(expense.id)).isNull()
    }

    @Test
    fun freshInstallSeedsLiteralD12CategoriesWithoutDuplicatesAndPreservesEditsOnReopen(): Unit = runBlocking {
        val dbName = "fresh-install-categories.db"

        val firstOpen = GastosDatabase.builder(context, dbName).build()
        try {
            assertThat(firstOpen.categoryDao().observeAll().first()).isEqualTo(EXPECTED_D12_CATEGORIES)
            firstOpen.categoryDao().updateEnabled("ropa", false)
        } finally {
            firstOpen.close()
        }

        // Reabrir la misma base no debe volver a sembrar ni sobrescribir los cambios.
        val secondOpen = GastosDatabase.builder(context, dbName).build()
        helper.closeWhenFinished(secondOpen)

        val categories = secondOpen.categoryDao().observeAll().first()
        assertThat(categories.size).isEqualTo(EXPECTED_D12_CATEGORIES.size)
        assertThat(categories.first { it.id == "ropa" }.enabled).isFalse()
        assertThat(categories.first { it.id == Category.OTHER_ID }.enabled).isEqualTo(true)
        assertThat(categories.map { it.id }.distinct().size).isEqualTo(categories.size)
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
        /**
         * Expectativa literal (no circular con [DefaultCategories.ALL]) de los 7 registros D12 que
         * deben producir tanto [GastosMigrations.MIGRATION_1_2] como el `onCreate` de instalaciones
         * nuevas.
         */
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
