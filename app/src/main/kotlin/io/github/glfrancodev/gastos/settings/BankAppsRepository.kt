package io.github.glfrancodev.gastos.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val SETTINGS_DATASTORE_NAME = "gastos_settings"

private fun settingsCorruptionHandler(): ReplaceFileCorruptionHandler<Preferences> =
    ReplaceFileCorruptionHandler { emptyPreferences() }

internal val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = SETTINGS_DATASTORE_NAME,
    corruptionHandler = settingsCorruptionHandler()
)

/** Fábrica interna compartida por tests para ejercer el mismo [ReplaceFileCorruptionHandler]. */
internal fun createSettingsDataStore(scope: CoroutineScope, produceFile: () -> File): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler = settingsCorruptionHandler(),
        scope = scope,
        produceFile = produceFile
    )

/**
 * Persistencia de las bancas configuradas en DataStore Preferences (plan, sección 3, D15).
 *
 * Guarda solo las diferencias respecto a [knownPackages] (`added` y `removed`):
 * - Las bancas bolivianas conocidas arrancan marcadas sin sembrar datos al iniciar.
 * - Si el usuario desmarca una banca conocida, queda en `removed` y no vuelve a marcarse sola.
 * - Si una versión futura corrige o agrega una banca conocida, los celulares existentes la reciben
 *   salvo que el usuario la haya desmarcado.
 * - Si el archivo de DataStore se corrompe, el `ReplaceFileCorruptionHandler` lo reemplaza por
 *   preferencias vacías y vuelven a quedar marcadas las bancas conocidas por defecto.
 */
class BankAppsRepository(
    private val dataStore: DataStore<Preferences>,
    private val knownPackages: Set<String> = KnownBankApps.packages
) {
    /** Paquetes actualmente marcados como banca. */
    val enabledPackages: Flow<Set<String>> =
        dataStore.data
            .catch { error ->
                if (error is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw error
                }
            }
            .map(::resolveEnabledPackages)

    /**
     * Lee el conjunto actual de paquetes marcados como banca. Pensado para el servicio de
     * accesibilidad (F2 tarea 4): debe llamarse desde una corrutina y nunca con `runBlocking` en
     * el hilo principal.
     */
    suspend fun currentEnabledPackages(): Set<String> = enabledPackages.first()

    /** Marca o desmarca [packageName] como banca. */
    suspend fun setEnabled(packageName: String, enabled: Boolean) {
        val normalized = packageName.trim()
        require(normalized.isNotEmpty()) { "Package name is blank" }
        dataStore.edit { prefs ->
            val added = prefs[KEY_ADDED_PACKAGES].orEmpty().toMutableSet()
            val removed = prefs[KEY_REMOVED_PACKAGES].orEmpty().toMutableSet()
            if (enabled) {
                removed.remove(normalized)
                if (normalized !in knownPackages) {
                    added.add(normalized)
                }
            } else {
                added.remove(normalized)
                if (normalized in knownPackages) {
                    removed.add(normalized)
                }
            }
            prefs[KEY_ADDED_PACKAGES] = added
            prefs[KEY_REMOVED_PACKAGES] = removed
        }
    }

    /** Vuelve a la configuración por defecto (solo las bancas conocidas pre-marcadas). */
    suspend fun resetToDefaults() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ADDED_PACKAGES)
            prefs.remove(KEY_REMOVED_PACKAGES)
        }
    }

    private fun resolveEnabledPackages(preferences: Preferences): Set<String> {
        val added = preferences[KEY_ADDED_PACKAGES].orEmpty()
        val removed = preferences[KEY_REMOVED_PACKAGES].orEmpty()
        return (knownPackages + added) - removed
    }

    companion object {
        internal val KEY_ADDED_PACKAGES = stringSetPreferencesKey("bank_apps_added")
        internal val KEY_REMOVED_PACKAGES = stringSetPreferencesKey("bank_apps_removed")

        /** Crea el repositorio conectado al DataStore único del proceso. */
        fun from(context: Context): BankAppsRepository =
            BankAppsRepository(context.applicationContext.settingsDataStore)
    }
}
