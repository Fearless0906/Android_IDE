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
import androidx.compose.material.icons.filled.Search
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

private class FindParams {
    var query: String = ""
    var replacement: String = ""
    var matchCase: Boolean = false
    var wholeWord: Boolean = false
    var regex: Boolean = false

    fun find(backwards: Boolean, advance: Boolean) = EditorCommand.Find(
        query = query,
        matchCase = matchCase,
        wholeWord = wholeWord,
        regex = regex,
        backwards = backwards,
        advance = advance,
    )

    fun replace(all: Boolean) = EditorCommand.Replace(
        query = query,
        replacement = replacement,
        matchCase = matchCase,
        wholeWord = wholeWord,
        regex = regex,
        all = all,
    )
}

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
    var findOpen by rememberSaveable { mutableStateOf(false) }
    var replaceMode by rememberSaveable { mutableStateOf(false) }
    var findQuery by rememberSaveable { mutableStateOf("") }
    var replaceQuery by rememberSaveable { mutableStateOf("") }
    var matchCase by rememberSaveable { mutableStateOf(false) }
    var wholeWord by rememberSaveable { mutableStateOf(false) }
    var regex by rememberSaveable { mutableStateOf(false) }
    val findParams = remember { FindParams() }
    findParams.query = findQuery
    findParams.replacement = replaceQuery
    findParams.matchCase = matchCase
    findParams.wholeWord = wholeWord
    findParams.regex = regex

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

    fun runFind(backwards: Boolean = false, advance: Boolean = false) {
        pane.send(findParams.find(backwards, advance))
    }

    fun runReplace(all: Boolean) {
        pane.send(findParams.replace(all))
    }

    BackHandler {
        when {
            findOpen -> findOpen = false
            !wide && drawer.isOpen -> scope.launch { drawer.close() }
            else -> close()
        }
    }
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
    LaunchedEffect(state.findShortcut) {
        if (state.findShortcut > 0) findOpen = true
    }
    LaunchedEffect(findOpen, findQuery, matchCase, wholeWord, regex, pane.ready, state.doc) {
        if (findOpen && pane.ready) runFind()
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
                        onClick = {
                            findOpen = true
                            replaceMode = false
                        },
                        enabled = pane.ready && state.path != null,
                        modifier = Modifier.testTag("find"),
                    ) { Icon(Icons.Default.Search, contentDescription = "Find") }
                    IconButton(
                        onClick = { pane.send(EditorCommand.Save) },
                        enabled = pane.ready && state.dirty && !state.saving,
                        modifier = Modifier.testTag("save"),
                    ) { Icon(Icons.Default.Save, contentDescription = "Save") }
                    OverflowMenu(
                        hasFile = state.path != null,
                        canSaveAll = state.tabs.any { it.dirty } && !state.saving,
                        onFindReplace = {
                            findOpen = true
                            replaceMode = true
                        },
                        onSaveAll = {
                            scope.launch {
                                pane.flush()
                                viewModel.saveAll()
                            }
                        },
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
        val currentFindOpen by rememberUpdatedState(findOpen)
        val currentFindQuery by rememberUpdatedState(findQuery)
        val currentReplaceQuery by rememberUpdatedState(replaceQuery)
        val currentReplaceMode by rememberUpdatedState(replaceMode)
        val currentMatchCase by rememberUpdatedState(matchCase)
        val currentWholeWord by rememberUpdatedState(wholeWord)
        val currentRegex by rememberUpdatedState(regex)
        val editor = remember {
            movableContentOf<Modifier> { modifier ->
                EditorArea(
                    pane = pane,
                    viewModel = viewModel,
                    state = currentState,
                    darkTheme = currentDark,
                    findOpen = currentFindOpen,
                    findBar = {
                        FindReplaceBar(
                            query = currentFindQuery,
                            replacement = currentReplaceQuery,
                            replaceMode = currentReplaceMode,
                            matchCase = currentMatchCase,
                            wholeWord = currentWholeWord,
                            regex = currentRegex,
                            matches = currentState.findMatches,
                            index = currentState.findIndex,
                            onQuery = { findQuery = it },
                            onReplacement = { replaceQuery = it },
                            onMatchCase = { matchCase = !matchCase },
                            onWholeWord = { wholeWord = !wholeWord },
                            onRegex = { regex = !regex },
                            onNext = { runFind(advance = true) },
                            onPrevious = { runFind(backwards = true) },
                            onReplace = { runReplace(all = false) },
                            onReplaceAll = { runReplace(all = true) },
                            onToggleReplace = { replaceMode = !replaceMode },
                            onClose = { findOpen = false },
                        )
                    },
                    onShowExplorer = ::toggleExplorer,
                    onActivate = { path ->
                        scope.launch {
                            pane.flush()
                            viewModel.activate(path)
                        }
                    },
                    onCloseTab = { path ->
                        scope.launch {
                            pane.flush()
                            viewModel.requestClose(path)
                        }
                    },
                    modifier = modifier,
                )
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
    state.pendingClose?.let { path ->
        AlertDialog(
            onDismissRequest = viewModel::dismissClose,
            title = { Text("Save changes?") },
            text = { Text("${path.name} has unsaved changes.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            pane.flush()
                            viewModel.confirmClose(save = true)
                        }
                    },
                    modifier = Modifier.testTag("saveAndClose"),
                ) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = viewModel::dismissClose) { Text("Cancel") }
                    TextButton(
                        onClick = { viewModel.confirmClose(save = false) },
                        modifier = Modifier.testTag("discardAndClose"),
                    ) { Text("Discard") }
                }
            },
        )
    }
}

@Composable
private fun EditorArea(
    pane: EditorPaneState,
    viewModel: EditorViewModel,
    state: EditorState,
    darkTheme: Boolean,
    findOpen: Boolean,
    findBar: @Composable () -> Unit,
    onShowExplorer: () -> Unit,
    onActivate: (RelativePath) -> Unit,
    onCloseTab: (RelativePath) -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        EditorTabBar(state.tabs, state.path, onActivate, onCloseTab)
        if (findOpen && state.path != null) findBar()
        androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxSize()) {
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
        if (state.path != null) {
            Text(
                listOfNotNull(
                    state.language,
                    if (state.settings.wordWrap) "wrap" else null,
                    "tab ${state.settings.tabSize}",
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("editorStatus"),
            )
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
    canSaveAll: Boolean,
    onFindReplace: () -> Unit,
    onSaveAll: () -> Unit,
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
        if (hasFile) {
            DropdownMenuItem(text = { Text("Find and replace") }, onClick = item(onFindReplace))
            DropdownMenuItem(text = { Text("Close tab") }, onClick = item(onCloseFile))
        }
        if (canSaveAll) DropdownMenuItem(text = { Text("Save all") }, onClick = item(onSaveAll))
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
