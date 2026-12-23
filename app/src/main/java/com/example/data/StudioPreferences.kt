package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.WorkspaceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "kroma_studio_prefs")

data class StudioSettings(
    val darkTheme: Boolean = true,
    val defaultWorkspaceMode: WorkspaceMode = WorkspaceMode.PRO,
    val autosaveEnabled: Boolean = true,
    val showCompositionGrid: Boolean = false,
    val showLiveHistogram: Boolean = true,
    val hapticsEnabled: Boolean = true
)

class StudioPreferences(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val DEFAULT_MODE = stringPreferencesKey("default_mode")
        val AUTOSAVE = booleanPreferencesKey("autosave_enabled")
        val SHOW_GRID = booleanPreferencesKey("show_composition_grid")
        val SHOW_HISTOGRAM = booleanPreferencesKey("show_live_histogram")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
    }

    val settings: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        StudioSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            defaultWorkspaceMode = if (prefs[Keys.DEFAULT_MODE] == "QUICK") WorkspaceMode.QUICK else WorkspaceMode.PRO,
            autosaveEnabled = prefs[Keys.AUTOSAVE] ?: true,
            showCompositionGrid = prefs[Keys.SHOW_GRID] ?: false,
            showLiveHistogram = prefs[Keys.SHOW_HISTOGRAM] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setDefaultMode(mode: WorkspaceMode) {
        context.studioDataStore.edit { it[Keys.DEFAULT_MODE] = mode.name }
    }

    suspend fun setAutosave(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.AUTOSAVE] = enabled }
    }

    suspend fun setShowGrid(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.SHOW_GRID] = enabled }
    }

    suspend fun setShowHistogram(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.SHOW_HISTOGRAM] = enabled }
    }

    suspend fun setHaptics(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.HAPTICS] = enabled }
    }
}
