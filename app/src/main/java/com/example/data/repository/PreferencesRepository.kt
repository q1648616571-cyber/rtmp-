package com.example.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.DefaultPlayerMode
import com.example.data.GridLayoutMode
import com.example.data.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "livestream_settings")

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultPlayerMode: DefaultPlayerMode = DefaultPlayerMode.INTERNAL,
    val gridLayoutMode: GridLayoutMode = GridLayoutMode.GRID_2,
    val autoProbeOnAdd: Boolean = true,
    val probeTimeoutSeconds: Int = 6,
    val autoEnterPip: Boolean = true,
    val defaultPlaybackSpeed: Float = 1.0f,
    val preferredRtmpFormat: String = "flv"
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_PLAYER_MODE = stringPreferencesKey("default_player_mode")
        val GRID_LAYOUT_MODE = stringPreferencesKey("grid_layout_mode")
        val AUTO_PROBE_ON_ADD = booleanPreferencesKey("auto_probe_on_add")
        val PROBE_TIMEOUT_SECONDS = intPreferencesKey("probe_timeout_seconds")
        val AUTO_ENTER_PIP = booleanPreferencesKey("auto_enter_pip")
        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val PREFERRED_RTMP_FORMAT = stringPreferencesKey("preferred_rtmp_format")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name),
            defaultPlayerMode = DefaultPlayerMode.fromName(
                prefs[Keys.DEFAULT_PLAYER_MODE] ?: DefaultPlayerMode.INTERNAL.name
            ),
            gridLayoutMode = GridLayoutMode.fromName(
                prefs[Keys.GRID_LAYOUT_MODE] ?: GridLayoutMode.GRID_2.name
            ),
            autoProbeOnAdd = prefs[Keys.AUTO_PROBE_ON_ADD] ?: true,
            probeTimeoutSeconds = (prefs[Keys.PROBE_TIMEOUT_SECONDS] ?: 6).coerceIn(2, 20),
            autoEnterPip = prefs[Keys.AUTO_ENTER_PIP] ?: true,
            defaultPlaybackSpeed = (prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
            preferredRtmpFormat = (prefs[Keys.PREFERRED_RTMP_FORMAT] ?: "flv")
                .lowercase()
                .takeIf { it == "ts" || it == "flv" } ?: "flv"
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultPlayerMode(mode: DefaultPlayerMode) {
        context.dataStore.edit { it[Keys.DEFAULT_PLAYER_MODE] = mode.name }
    }

    suspend fun setGridLayoutMode(mode: GridLayoutMode) {
        context.dataStore.edit { it[Keys.GRID_LAYOUT_MODE] = mode.name }
    }

    suspend fun setAutoProbeOnAdd(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PROBE_ON_ADD] = enabled }
    }

    suspend fun setProbeTimeoutSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.PROBE_TIMEOUT_SECONDS] = seconds.coerceIn(2, 20) }
    }

    suspend fun setAutoEnterPip(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ENTER_PIP] = enabled }
    }

    suspend fun setDefaultPlaybackSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setPreferredRtmpFormat(format: String) {
        val safe = if (format.equals("ts", ignoreCase = true)) "ts" else "flv"
        context.dataStore.edit { it[Keys.PREFERRED_RTMP_FORMAT] = safe }
    }
}
