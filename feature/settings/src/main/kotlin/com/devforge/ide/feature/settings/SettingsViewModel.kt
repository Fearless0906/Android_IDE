package com.devforge.ide.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.model.ThemeMode
import com.devforge.ide.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
) : ViewModel() {

    val themeMode = settings.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.DARK)

    val editorSettings = settings.editorSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorSettings())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun setEditorSettings(value: EditorSettings) {
        viewModelScope.launch { settings.setEditorSettings(value) }
    }
}
