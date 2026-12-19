package io.github.glfrancodev.gastos.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

/** Posición del botón flotante (borde superior izquierdo, en píxeles de pantalla). */
data class ButtonPosition(val x: Int, val y: Int)

/**
 * Recuerda dónde dejó la usuaria el botón flotante (plan, sección 3), en el DataStore de ajustes.
 * Al volver a mostrarlo, el botón la ajusta al área visible (por ejemplo, si giró la pantalla).
 */
class ButtonPositionStore(private val dataStore: DataStore<Preferences>) {
    /** La última posición guardada, o `null` si nunca se movió (o no se pudo leer). */
    suspend fun load(): ButtonPosition? {
        val prefs =
            dataStore.data
                .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
                .first()
        val x = prefs[KEY_X]
        val y = prefs[KEY_Y]
        return if (x != null && y != null) ButtonPosition(x, y) else null
    }

    suspend fun save(position: ButtonPosition) {
        dataStore.edit { prefs ->
            prefs[KEY_X] = position.x
            prefs[KEY_Y] = position.y
        }
    }

    companion object {
        internal val KEY_X = intPreferencesKey("floating_button_x")
        internal val KEY_Y = intPreferencesKey("floating_button_y")

        /** Conectado al DataStore único del proceso. */
        fun from(context: Context): ButtonPositionStore =
            ButtonPositionStore(context.applicationContext.settingsDataStore)
    }
}
