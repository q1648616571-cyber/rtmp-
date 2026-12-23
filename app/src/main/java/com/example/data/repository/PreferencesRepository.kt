package com.example.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.DefaultPlayerMode
import com.example.data.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "livestream_settings")

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultPlayerMode: DefaultPlayerMode = DefaultPlayerMode.INTERNAL,
    val autoProbeOnAdd: Boolean = true,
    val probeTimeoutSeconds: Int = 6
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_PLAYER_MODE = stringPreferencesKey("default_player_mode")
        val AUTO_PROBE_ON_ADD = booleanPreferencesKey("auto_probe_on_add")
        val PROBE_TIMEOUT_SECONDS = intPreferencesKey("probe_timeout_seconds")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name),
            defaultPlayerMode = DefaultPlayerMode.fromName(
                prefs[Keys.DEFAULT_PLAYER_MODE] ?: DefaultPlayerMode.INTERNAL.name
            ),
            autoProbeOnAdd = prefs[Keys.AUTO_PROBE_ON_ADD] ?: true,
            probeTimeoutSeconds = (prefs[Keys.PROBE_TIMEOUT_SECONDS] ?: 6).coerceIn(2, 20)
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultPlayerMode(mode: DefaultPlayerMode) {
        context.dataStore.edit { it[Keys.DEFAULT_PLAYER_MODE] = mode.name }
    }

    suspend fun setAutoProbeOnAdd(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PROBE_ON_ADD] = enabled }
    }

    suspend fun setProbeTimeoutSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.PROBE_TIMEOUT_SECONDS] = seconds.coerceIn(2, 20) }
    }
}
