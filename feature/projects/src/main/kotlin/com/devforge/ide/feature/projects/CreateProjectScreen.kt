package com.devforge.ide.feature.projects

import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devforge.ide.domain.model.ProjectTemplate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateProjectScreen(
    onBack: () -> Unit,
    onCreated: (Long) -> Unit,
    viewModel: CreateProjectViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { viewModel.setParentFolder(it.toString()) }
    }
    LaunchedEffect(viewModel) { viewModel.createdProject.collect(onCreated) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("New project") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // The field owns its text: echoing it through a StateFlow drops fast input.
                val name = rememberTextFieldState(state.name)
                LaunchedEffect(name) {
                    snapshotFlow { name.text.toString() }.collect(viewModel::setName)
                }
                OutlinedTextField(
                    state = name,
                    label = { Text("Project name") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    isError = state.nameProblem != null,
                    supportingText = state.nameProblem?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    onKeyboardAction = {
                        viewModel.setName(name.text.toString())
                        viewModel.create()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("projectName"),
                )

                SectionTitle("Template")
                Column(Modifier.selectableGroup()) {
                    Choice(
                        title = "Static web page",
                        detail = "index.html, styles.css and script.js",
                        selected = state.template == ProjectTemplate.WEB,
                        onSelect = { viewModel.setTemplate(ProjectTemplate.WEB) },
                    )
                    Choice(
                        title = "Empty",
                        detail = "A folder with no files",
                        selected = state.template == ProjectTemplate.EMPTY,
                        onSelect = { viewModel.setTemplate(ProjectTemplate.EMPTY) },
                    )
                }

                SectionTitle("Location")
                Column(Modifier.selectableGroup()) {
                    Choice(
                        title = "App storage",
                        detail = "Private to DevForge. Deleted if you uninstall the app.",
                        selected = !state.useDeviceFolder,
                        onSelect = { viewModel.setUseDeviceFolder(false) },
                    )
                    Choice(
                        title = "Device folder",
                        detail = "A new folder inside one you choose. Visible to other apps.",
                        selected = state.useDeviceFolder,
                        onSelect = { viewModel.setUseDeviceFolder(true) },
                    )
                }
                if (state.useDeviceFolder) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { pickFolder.launch(null) }) { Text("Choose folder") }
                        state.parentTreeUri?.let {
                            Text(
                                folderLabel(it),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }

                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                Button(
                    onClick = viewModel::create,
                    enabled = state.canCreate,
                    modifier = Modifier.fillMaxWidth().testTag("createProject"),
                ) {
                    if (state.creating) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Create project")
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Choice(title: String, detail: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun folderLabel(treeUri: String): String =
    DocumentsContract.getTreeDocumentId(treeUri.toUri()).substringAfter(':').ifEmpty { "Storage root" }
