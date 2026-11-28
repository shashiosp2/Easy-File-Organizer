package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "easy_file_organizer_prefs"
)

class FileOrganizerPreferences(private val context: Context) {

    private val customFoldersKey = stringSetPreferencesKey("custom_outbox_folders")

    val customOutboxFolders: Flow<List<String>> = context.dataStore.data.map { prefs ->
        prefs[customFoldersKey].orEmpty().sorted()
    }

    suspend fun addCustomOutboxFolder(folderName: String) {
        val sanitized = folderName.trim()
        if (sanitized.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[customFoldersKey].orEmpty().toMutableSet()
            current.add(sanitized)
            prefs[customFoldersKey] = current
        }
    }

    suspend fun removeCustomOutboxFolder(folderName: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[customFoldersKey].orEmpty().toMutableSet()
            current.remove(folderName)
            prefs[customFoldersKey] = current
        }
    }
}
