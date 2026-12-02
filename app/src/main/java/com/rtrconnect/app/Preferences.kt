package com.rtrconnect.app

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException

private val Context.dataStore by preferencesDataStore("rtr_preferences")

internal object Options {
    val preferred = stringPreferencesKey("preferred_motorcycle")
    val reconnect = booleanPreferencesKey("reconnect")
    val autoConnect = booleanPreferencesKey("auto_connect")
    val autoRide = booleanPreferencesKey("auto_ride")
    val logging = booleanPreferencesKey("diagnostic_logging")
    val theme = stringPreferencesKey("theme")
    val imperial = booleanPreferencesKey("imperial")
    val imperialDistance = booleanPreferencesKey("imperial_distance")
    val demo = booleanPreferencesKey("demo")
    val onboarded = booleanPreferencesKey("onboarded")
}

internal data class Settings(
    val preferred: String? = null,
    val reconnect: Boolean = true,
    val autoConnect: Boolean = false,
    val autoRide: Boolean = false,
    val logging: Boolean = true,
    val theme: String = "System",
    val imperial: Boolean = false,
    val imperialDistance: Boolean = false,
    val demo: Boolean = false,
    val onboarded: Boolean = false,
    val loaded: Boolean = false
)

internal class PreferencesStore(context: Context) {
    private val store = context.dataStore
    val settings = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map {
        Settings(
            preferred = it[Options.preferred],
            reconnect = it[Options.reconnect] ?: true,
            autoConnect = it[Options.autoConnect] ?: false,
            autoRide = it[Options.autoRide] ?: false,
            logging = it[Options.logging] ?: true,
            theme = it[Options.theme] ?: "System",
            imperial = it[Options.imperial] ?: false,
            imperialDistance = it[Options.imperialDistance] ?: (it[Options.imperial] ?: false),
            demo = it[Options.demo] ?: false,
            onboarded = it[Options.onboarded] ?: false,
            loaded = true
        )
    }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) { store.edit { it[key] = value } }
    suspend fun setSpeedUnits(imperial: Boolean) {
        store.edit { preferences ->
            if (preferences[Options.imperialDistance] == null) {
                preferences[Options.imperialDistance] = preferences[Options.imperial] ?: false
            }
            preferences[Options.imperial] = imperial
        }
    }

    suspend fun forget() { store.edit { it.remove(Options.preferred) } }
    suspend fun clear() { store.edit { it.clear() } }
}
