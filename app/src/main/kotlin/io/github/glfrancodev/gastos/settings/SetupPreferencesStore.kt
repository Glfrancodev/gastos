package io.github.glfrancodev.gastos.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * Persiste banderas livianas de configuración en el DataStore compartido de ajustes.
 *
 * - `microphoneDenied`: registra si un pedido de `RECORD_AUDIO` fue rechazado (y vuelve a `false`
 *   al concederlo) para distinguir "nunca se pidió" de la denegación permanente.
 * - `accessibilityWasEverEnabled`: marca si el servicio de accesibilidad estuvo activo alguna vez
 *   para que Inicio distinga "todavía no se configuró" de "estaba activo y el sistema lo apagó"
 *   (por ejemplo, en Tecno/HiOS). Al borrar los datos o reinstalar la app vuelve a `false`.
 * - `categoriesOnboardingCompleted`: marca si la usuaria ya confirmó su elección inicial de
 *   categorías (D6 y D12). Es un indicador propio porque al actualizar desde `v0.4.0` con
 *   capturas guardadas la app ya estaba instalada, pero igual debe pedirle elegir categorías la
 *   primera vez que abre `v0.5.0`.
 */
class SetupPreferencesStore(private val dataStore: DataStore<Preferences>) {
    private val safePreferences: Flow<Preferences> =
        dataStore.data.catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }

    /** Si el permiso de micrófono fue rechazado antes y todavía no se concedió. */
    val microphoneDenied: Flow<Boolean> =
        safePreferences.map { prefs -> prefs[KEY_MICROPHONE_DENIED] == true }

    /** Si el servicio de accesibilidad estuvo activo alguna vez en esta instalación. */
    val accessibilityWasEverEnabled: Flow<Boolean> =
        safePreferences.map { prefs -> prefs[KEY_ACCESSIBILITY_WAS_EVER_ENABLED] == true }

    /** Si la usuaria ya completó la elección inicial de categorías. */
    val categoriesOnboardingCompleted: Flow<Boolean> =
        safePreferences.map { prefs -> prefs[KEY_CATEGORIES_ONBOARDING_COMPLETED] == true }

    /** Actualiza si el permiso de micrófono figura como rechazado anteriormente. */
    suspend fun setMicrophoneDenied(denied: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_MICROPHONE_DENIED] = denied
        }
    }

    /** Marca que el servicio de accesibilidad estuvo activo al menos una vez. */
    suspend fun markAccessibilityEnabled() {
        dataStore.edit { prefs ->
            if (prefs[KEY_ACCESSIBILITY_WAS_EVER_ENABLED] != true) {
                prefs[KEY_ACCESSIBILITY_WAS_EVER_ENABLED] = true
            }
        }
    }

    /** Marca que la usuaria ya confirmó su elección inicial de categorías. */
    suspend fun markCategoriesOnboardingCompleted() {
        dataStore.edit { prefs ->
            if (prefs[KEY_CATEGORIES_ONBOARDING_COMPLETED] != true) {
                prefs[KEY_CATEGORIES_ONBOARDING_COMPLETED] = true
            }
        }
    }

    /** Permite a los tests restablecer la marca en el DataStore único del proceso. */
    internal suspend fun setCategoriesOnboardingCompleted(completed: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CATEGORIES_ONBOARDING_COMPLETED] = completed
        }
    }

    companion object {
        internal val KEY_MICROPHONE_DENIED = booleanPreferencesKey("setup_microphone_denied")
        internal val KEY_ACCESSIBILITY_WAS_EVER_ENABLED = booleanPreferencesKey("accessibility_was_ever_enabled")
        internal val KEY_CATEGORIES_ONBOARDING_COMPLETED =
            booleanPreferencesKey("categories_onboarding_completed")

        /** Crea el store respaldado por el DataStore de ajustes del proceso. */
        fun from(context: Context): SetupPreferencesStore =
            SetupPreferencesStore(context.applicationContext.settingsDataStore)
    }
}
