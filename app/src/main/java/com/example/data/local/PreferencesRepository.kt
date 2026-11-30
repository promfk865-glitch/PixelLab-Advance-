package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.EditorMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "pixelcraft_prefs")

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val EDITOR_MODE = stringPreferencesKey("editor_mode")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val SHOW_GRID = booleanPreferencesKey("show_grid")
        val SNAP_CENTER = booleanPreferencesKey("snap_center")
    }

    val editorMode: Flow<EditorMode> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.EDITOR_MODE]) {
            EditorMode.ADVANCED.name -> EditorMode.ADVANCED
            else -> EditorMode.BEGINNER
        }
    }

    val darkTheme: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.DARK_THEME] ?: true
    }

    val showGrid: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SHOW_GRID] ?: false
    }

    val snapCenter: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.SNAP_CENTER] ?: true
    }

    suspend fun setEditorMode(mode: EditorMode) {
        context.dataStore.edit { it[Keys.EDITOR_MODE] = mode.name }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setShowGrid(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_GRID] = enabled }
    }

    suspend fun setSnapCenter(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SNAP_CENTER] = enabled }
    }
}
