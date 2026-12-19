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
 * Tracks whether a runtime `RECORD_AUDIO` request was previously denied (and resets to `false`
 * once granted). This lets the wizard distinguish "never asked yet" (`microphoneDenied == false`,
 * `shouldShowRequestPermissionRationale == false`) from "permanently denied"
 * (`microphoneDenied == true`, `shouldShowRequestPermissionRationale == false`), while returning
 * to a normal runtime prompt if the user grants the permission and later revokes it.
 */
class SetupPreferencesStore(private val dataStore: DataStore<Preferences>) {
    /** Whether a runtime microphone permission request was previously denied and not yet granted. */
    val microphoneDenied: Flow<Boolean> =
        dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .map { prefs -> prefs[KEY_MICROPHONE_DENIED] == true }

    /** Updates whether the microphone permission is currently recorded as previously denied. */
    suspend fun setMicrophoneDenied(denied: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_MICROPHONE_DENIED] = denied
        }
    }

    companion object {
        internal val KEY_MICROPHONE_DENIED = booleanPreferencesKey("setup_microphone_denied")

        /** Creates a store backed by the process-wide settings DataStore. */
        fun from(context: Context): SetupPreferencesStore =
            SetupPreferencesStore(context.applicationContext.settingsDataStore)
    }
}
