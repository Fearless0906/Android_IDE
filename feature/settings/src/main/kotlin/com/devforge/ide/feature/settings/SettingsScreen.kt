package com.devforge.ide.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.model.MinimapMode
import com.devforge.ide.domain.model.ThemeMode
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    versionName: String,
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val editor by viewModel.editorSettings.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                Column(Modifier.selectableGroup()) {
                    ThemeMode.entries.forEach { mode ->
                        RadioRow(
                            selected = mode == themeMode,
                            label = when (mode) {
                                ThemeMode.DARK -> "Dark"
                                ThemeMode.LIGHT -> "Light"
                                ThemeMode.SYSTEM -> "Follow system"
                            },
                            onClick = { viewModel.setThemeMode(mode) },
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                Text("Editor", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Font size ${editor.fontSize}",
                    modifier = Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Slider(
                    value = editor.fontSize.toFloat(),
                    onValueChange = {
                        viewModel.setEditorSettings(editor.copy(fontSize = it.roundToInt()))
                    },
                    valueRange = EditorSettings.MIN_FONT_SIZE.toFloat()..EditorSettings.MAX_FONT_SIZE.toFloat(),
                    steps = EditorSettings.MAX_FONT_SIZE - EditorSettings.MIN_FONT_SIZE - 1,
                    modifier = Modifier.testTag("fontSize"),
                )
                ToggleRow("Word wrap", editor.wordWrap, "wordWrap") {
                    viewModel.setEditorSettings(editor.copy(wordWrap = it))
                }
                ToggleRow("Line numbers", editor.lineNumbers, "lineNumbers") {
                    viewModel.setEditorSettings(editor.copy(lineNumbers = it))
                }
                ToggleRow("Insert spaces", editor.insertSpaces, "insertSpaces") {
                    viewModel.setEditorSettings(editor.copy(insertSpaces = it))
                }
                ToggleRow("Auto-save", editor.autoSave, "autoSave") {
                    viewModel.setEditorSettings(editor.copy(autoSave = it))
                }
                Text("Tab size", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                Column(Modifier.selectableGroup()) {
                    EditorSettings.TAB_SIZES.forEach { size ->
                        RadioRow(
                            selected = editor.tabSize == size,
                            label = size.toString(),
                            onClick = { viewModel.setEditorSettings(editor.copy(tabSize = size)) },
                        )
                    }
                }
                Text("Minimap", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                Column(Modifier.selectableGroup()) {
                    MinimapMode.entries.forEach { mode ->
                        RadioRow(
                            selected = editor.minimap == mode,
                            label = when (mode) {
                                MinimapMode.AUTO -> "Auto"
                                MinimapMode.ON -> "On"
                                MinimapMode.OFF -> "Off"
                            },
                            onClick = { viewModel.setEditorSettings(editor.copy(minimap = mode)) },
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                Text("About", style = MaterialTheme.typography.titleSmall)
                Text("DevForge IDE $versionName", modifier = Modifier.padding(top = 8.dp))
                Text(
                    "Code editing by Monaco Editor (MIT License, Microsoft Corporation).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RadioRow(selected: Boolean, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, tag: String, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChecked, modifier = Modifier.testTag(tag))
    }
}
