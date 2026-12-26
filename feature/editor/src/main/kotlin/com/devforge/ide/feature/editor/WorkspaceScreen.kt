package com.devforge.ide.feature.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devforge.ide.core.security.RelativePath
import kotlinx.coroutines.launch

private val TwoPaneMinWidth = 600.dp
private val ExplorerWidth = 280.dp

/**
 * The editor workspace. The file [explorer] is supplied by the caller and shown beside the
 * editor on wide screens, or in a drawer on narrow ones.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    viewModel: EditorViewModel,
    darkTheme: Boolean,
    onClose: () -> Unit,
    onSettings: () -> Unit,
    onAccessRestored: () -> Unit,
    explorer: @Composable (selected: RelativePath?) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pane = rememberEditorPaneState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var wide by remember { mutableStateOf(false) }
    var showExplorer by rememberSaveable { mutableStateOf(true) }
    val drawer = rememberDrawerState(DrawerValue.Closed)

    fun close() {
        scope.launch {
            pane.flush()
            onClose()
        }
    }

    fun toggleExplorer() {
        if (wide) {
            showExplorer = !showExplorer
        } else {
            scope.launch { if (drawer.isOpen) drawer.close() else drawer.open() }
        }
    }

    BackHandler {
        if (!wide && drawer.isOpen) scope.launch { drawer.close() } else close()
    }
    // JavaScript keeps running while stopped, so unsaved edits are drafted before the
    // process can be killed.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { scope.launch { pane.flush() } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.checkExternalChanges() }

    LaunchedEffect(state.doc) {
        if (state.doc != 0) drawer.close()
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.messageShown()
        }
    }
    LaunchedEffect(state.projectMissing) {
        if (state.projectMissing) onClose()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                navigationIcon = {
                    IconButton(onClick = ::toggleExplorer, modifier = Modifier.testTag("toggleExplorer")) {
                        Icon(Icons.AutoMirrored.Filled.MenuOpen, contentDescription = "Explorer")
                    }
                },
                title = { Title(state) },
                actions = {
                    IconButton(
                        onClick = { pane.send(EditorCommand.Undo) },
                        enabled = pane.ready && state.canUndo,
                    ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }
                    IconButton(
                        onClick = { pane.send(EditorCommand.Redo) },
                        enabled = pane.ready && state.canRedo,
                    ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo") }
                    IconButton(
                        onClick = { pane.send(EditorCommand.Save) },
                        enabled = pane.ready && state.dirty && !state.saving,
                        modifier = Modifier.testTag("save"),
                    ) { Icon(Icons.Default.Save, contentDescription = "Save") }
                    OverflowMenu(
                        hasFile = state.path != null,
                        onCloseFile = {
                            scope.launch {
                                pane.flush()
                                viewModel.closeFile()
                            }
                        },
                        onSettings = {
                            scope.launch {
                                pane.flush()
                                onSettings()
                            }
                        },
                        onCloseProject = ::close,
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
        val lostFolder = state.lostFolderUri
        if (lostFolder != null) {
            AccessLost(lostFolder, content) { viewModel.restoreAccess(it, onAccessRestored) }
            return@Scaffold
        }

        val currentState by rememberUpdatedState(state)
        val currentDark by rememberUpdatedState(darkTheme)
        // Moving the editor between layouts must not recreate the WebView.
        val editor = remember {
            movableContentOf<Modifier> { modifier ->
                EditorArea(pane, viewModel, currentState, currentDark, ::toggleExplorer, modifier)
            }
        }

        BoxWithConstraints(content) {
            wide = maxWidth >= TwoPaneMinWidth
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    if (showExplorer) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.width(ExplorerWidth).fillMaxHeight(),
                        ) { explorer(state.path) }
                        VerticalDivider()
                    }
                    editor(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawer,
                    // Swiping would fight horizontal scrolling in the editor.
                    gesturesEnabled = drawer.isOpen,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerState = drawer,
                            drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.width(ExplorerWidth + 24.dp),
                        ) { explorer(state.path) }
                    },
                ) { editor(Modifier.fillMaxSize()) }
            }
        }
    }

    if (state.conflict) {
        ConflictDialog(
            fileName = state.path?.name.orEmpty(),
            onOverwrite = viewModel::overwrite,
            onReload = viewModel::reload,
            onDismiss = viewModel::dismissConflict,
        )
    }
}

@Composable
private fun EditorArea(
    pane: EditorPaneState,
    viewModel: EditorViewModel,
    state: EditorState,
    darkTheme: Boolean,
    onShowExplorer: () -> Unit,
    modifier: Modifier,
) {
    androidx.compose.foundation.layout.Box(modifier) {
        EditorPane(pane, viewModel, state, darkTheme, Modifier.fillMaxSize())
        if (state.path == null && !state.loading) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        "Choose a file in the explorer to start editing.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onShowExplorer) { Text("Show explorer") }
                }
            }
        }
    }
}

@Composable
private fun Title(state: EditorState) {
    Column {
        val path = state.path
        Text(
            if (path == null) state.projectName else path.name + if (state.dirty) " •" else "",
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("title"),
        )
        if (path != null) {
            Text(
                state.projectName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OverflowMenu(
    hasFile: Boolean,
    onCloseFile: () -> Unit,
    onSettings: () -> Unit,
    onCloseProject: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        fun item(action: () -> Unit) = {
            open = false
            action()
        }
        if (hasFile) DropdownMenuItem(text = { Text("Close file") }, onClick = item(onCloseFile))
        DropdownMenuItem(text = { Text("Settings") }, onClick = item(onSettings))
        DropdownMenuItem(text = { Text("Close project") }, onClick = item(onCloseProject))
    }
}

@Composable
private fun AccessLost(treeUri: String, modifier: Modifier, onGranted: (String) -> Unit) {
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { onGranted(it.toString()) }
    }
    Column(
        modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "DevForge no longer has access to this folder. Choose the same folder again to keep working.",
            textAlign = TextAlign.Center,
        )
        Button(onClick = { pickFolder.launch(treeUri.toUri()) }) { Text("Grant access") }
    }
}

@Composable
private fun ConflictDialog(
    fileName: String,
    onOverwrite: () -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("File changed on disk") },
        text = {
            Text(
                "$fileName was changed or deleted outside the editor. Overwrite it with your " +
                    "version, or reload and discard your changes?",
            )
        },
        confirmButton = { TextButton(onClick = onOverwrite) { Text("Overwrite") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = onReload) { Text("Reload") }
            }
        },
    )
}
