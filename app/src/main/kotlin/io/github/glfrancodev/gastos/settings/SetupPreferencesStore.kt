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
 * Persists lightweight setup-wizard flags in the shared settings DataStore.
 *
 * Currently tracks whether runtime microphone permission has already been requested so the wizard
 * can distinguish "never asked yet" (`shouldShowRequestPermissionRationale == false`) from
 * "permanently denied" (`shouldShowRequestPermissionRationale == false` after a denial).
 */
class SetupPreferencesStore(private val dataStore: DataStore<Preferences>) {
    /** Whether the microphone runtime permission has been requested and denied before. */
    val microphonePermissionRequested: Flow<Boolean> =
        dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .map { prefs -> prefs[KEY_MICROPHONE_PERMISSION_REQUESTED] == true }

    /** Updates the persisted flag recording whether microphone permission was requested before. */
    suspend fun setMicrophonePermissionRequested(requested: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_MICROPHONE_PERMISSION_REQUESTED] = requested
        }
    }

    companion object {
        internal val KEY_MICROPHONE_PERMISSION_REQUESTED =
            booleanPreferencesKey("setup_microphone_permission_requested")

        /** Creates a store backed by the process-wide settings DataStore. */
        fun from(context: Context): SetupPreferencesStore =
            SetupPreferencesStore(context.applicationContext.settingsDataStore)
    }
}
