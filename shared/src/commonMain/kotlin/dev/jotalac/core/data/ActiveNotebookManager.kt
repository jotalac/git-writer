package dev.jotalac.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// tells which notebook is opened - active note and tabs are in the database
class ActiveNotebookManager(
    private val dataStore: DataStore<Preferences>
) {
    companion object {
        private val ACTIVE_NOTEBOOK_ID_KEY = longPreferencesKey("active_notebook_id")
    }

    val activeNotebookIdFlow: Flow<Long?> = dataStore.data
        .map { preferences -> preferences[ACTIVE_NOTEBOOK_ID_KEY] }

    suspend fun setActiveNotebook(id: Long) {
        dataStore.edit { preferences ->
            preferences[ACTIVE_NOTEBOOK_ID_KEY] = id
        }
    }

    suspend fun clearActiveNotebook() {
        dataStore.edit { preferences ->
            preferences.remove(ACTIVE_NOTEBOOK_ID_KEY)
        }
    }
}
