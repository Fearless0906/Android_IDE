package com.devforge.ide.core.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.model.MinimapMode
import com.devforge.ide.domain.model.ThemeMode
import com.devforge.ide.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "settings")

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : SettingsRepository {

    override val themeMode: Flow<ThemeMode> = context.settingsStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { preferences ->
            ThemeMode.entries.firstOrNull { it.name == preferences[THEME] } ?: ThemeMode.DARK
        }

    override val editorSettings: Flow<EditorSettings> = context.settingsStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { preferences ->
            EditorSettings(
                fontSize = preferences[FONT_SIZE] ?: 14,
                wordWrap = preferences[WORD_WRAP] ?: true,
                minimap = MinimapMode.entries.firstOrNull { it.name == preferences[MINIMAP] }
                    ?: MinimapMode.AUTO,
                tabSize = preferences[TAB_SIZE] ?: 4,
                insertSpaces = preferences[INSERT_SPACES] ?: true,
                autoSave = preferences[AUTO_SAVE] ?: false,
                lineNumbers = preferences[LINE_NUMBERS] ?: true,
            ).normalized()
        }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsStore.edit { it[THEME] = mode.name }
    }

    override suspend fun setEditorSettings(settings: EditorSettings) {
        val value = settings.normalized()
        context.settingsStore.edit {
            it[FONT_SIZE] = value.fontSize
            it[WORD_WRAP] = value.wordWrap
            it[MINIMAP] = value.minimap.name
            it[TAB_SIZE] = value.tabSize
            it[INSERT_SPACES] = value.insertSpaces
            it[AUTO_SAVE] = value.autoSave
            it[LINE_NUMBERS] = value.lineNumbers
        }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val FONT_SIZE = intPreferencesKey("editor_font_size")
        val WORD_WRAP = booleanPreferencesKey("editor_word_wrap")
        val MINIMAP = stringPreferencesKey("editor_minimap")
        val TAB_SIZE = intPreferencesKey("editor_tab_size")
        val INSERT_SPACES = booleanPreferencesKey("editor_insert_spaces")
        val AUTO_SAVE = booleanPreferencesKey("editor_auto_save")
        val LINE_NUMBERS = booleanPreferencesKey("editor_line_numbers")
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface PreferencesModule {
    @Binds
    fun settingsRepository(impl: DataStoreSettingsRepository): SettingsRepository
}
