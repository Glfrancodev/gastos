package io.github.glfrancodev.gastos.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Base de datos de la app. El esquema se exporta a `app/schemas/` y se versiona; desde `v0.4.0` está
 * prohibido `fallbackToDestructiveMigration`: cada cambio lleva su migración y un test (plan, sección 4).
 */
@Database(entities = [Capture::class], version = 1, exportSchema = true)
abstract class GastosDatabase : RoomDatabase() {
    abstract fun captureDao(): CaptureDao

    companion object {
        const val FILE_NAME = "gastos.db"

        fun create(context: Context): GastosDatabase =
            Room.databaseBuilder(context.applicationContext, GastosDatabase::class.java, FILE_NAME).build()
    }
}
