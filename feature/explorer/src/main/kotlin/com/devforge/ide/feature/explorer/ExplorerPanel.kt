package com.devforge.ide.feature.explorer

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Html
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.devforge.ide.core.designsystem.ConfirmDialog
import com.devforge.ide.core.designsystem.NameDialog
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.FileNode

private sealed interface Dialog {
    data class NewFile(val directory: RelativePath) : Dialog

    data class NewFolder(val directory: RelativePath) : Dialog

    data class Rename(val node: FileNode) : Dialog

    data class Delete(val node: FileNode) : Dialog
}

/** The project file tree with its file operations. */
@Composable
fun ExplorerPanel(
    selected: RelativePath?,
    modifier: Modifier = Modifier,
    viewModel: ExplorerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<Dialog?>(null) }

    Column(modifier.fillMaxSize().testTag("explorer")) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Explorer", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            HeaderButton(Icons.AutoMirrored.Filled.NoteAdd, "New file") {
                dialog = Dialog.NewFile(RelativePath.ROOT)
            }
            HeaderButton(Icons.Default.CreateNewFolder, "New folder") {
                dialog = Dialog.NewFolder(RelativePath.ROOT)
            }
            if (state.clipboard != null) {
                HeaderButton(Icons.Default.ContentPaste, "Paste into project root") {
                    viewModel.paste(RelativePath.ROOT)
                }
            }
            HeaderButton(Icons.Default.Refresh, "Refresh", viewModel::refresh)
            HeaderButton(Icons.Default.UnfoldLess, "Collapse all", viewModel::collapseAll)
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { error ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f).testTag("explorerError"),
                )
                androidx.compose.material3.TextButton(onClick = viewModel::errorShown) { Text("Dismiss") }
            }
        }
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.rows.isEmpty() -> Text(
                "This project has no files yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(state.rows, key = { it.node.path.toString() }) { row ->
                    EntryRow(
                        row = row,
                        selected = row.node.path == selected,
                        dimmed = state.clipboard?.let { it.cut && it.node.path == row.node.path } == true,
                        canPaste = state.clipboard != null,
                        onOpen = { viewModel.open(row.node) },
                        onAction = { action ->
                            val node = row.node
                            val folder = if (node.isDirectory) node.path else node.path.parent
                            when (action) {
                                EntryAction.NEW_FILE -> dialog = Dialog.NewFile(folder)
                                EntryAction.NEW_FOLDER -> dialog = Dialog.NewFolder(folder)
                                EntryAction.RENAME -> dialog = Dialog.Rename(node)
                                EntryAction.COPY -> viewModel.copy(node)
                                EntryAction.CUT -> viewModel.cut(node)
                                EntryAction.PASTE -> viewModel.paste(folder)
                                EntryAction.DELETE -> dialog = Dialog.Delete(node)
                            }
                        },
                    )
                }
            }
        }
    }

    val dismiss = { dialog = null }
    when (val current = dialog) {
        is Dialog.NewFile -> NameDialog(
            title = "New file",
            confirmLabel = "Create",
            onConfirm = {
                viewModel.createFile(current.directory, it)
                dismiss()
            },
            onDismiss = dismiss,
        )
        is Dialog.NewFolder -> NameDialog(
            title = "New folder",
            confirmLabel = "Create",
            onConfirm = {
                viewModel.createFolder(current.directory, it)
                dismiss()
            },
            onDismiss = dismiss,
        )
        is Dialog.Rename -> NameDialog(
            title = "Rename",
            confirmLabel = "Rename",
            initialName = current.node.name,
            onConfirm = {
                viewModel.rename(current.node, it)
                dismiss()
            },
            onDismiss = dismiss,
        )
        is Dialog.Delete -> ConfirmDialog(
            title = if (current.node.isDirectory) "Delete folder?" else "Delete file?",
            message = if (current.node.isDirectory) {
                "\"${current.node.name}\" and everything in it will be permanently deleted, " +
                    "including unsaved changes."
            } else {
                "\"${current.node.name}\" will be permanently deleted, including unsaved changes."
            },
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                viewModel.delete(current.node)
                dismiss()
            },
            onDismiss = dismiss,
        )
        null -> Unit
    }
}

@Composable
private fun HeaderButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
    }
}

private enum class EntryAction(val label: String) {
    NEW_FILE("New file"),
    NEW_FOLDER("New folder"),
    RENAME("Rename"),
    COPY("Copy"),
    CUT("Cut"),
    PASTE("Paste"),
    DELETE("Delete"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    row: ExplorerRow,
    selected: Boolean,
    dimmed: Boolean,
    canPaste: Boolean,
    onOpen: () -> Unit,
    onAction: (EntryAction) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val node = row.node
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) colors.secondaryContainer else colors.surfaceContainerLow)
            .combinedClickable(onClick = onOpen, onLongClick = { menuOpen = true })
            .heightIn(min = 44.dp)
            .padding(start = 4.dp + 14.dp * row.depth)
            .testTag("entry:${node.path}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (node.isDirectory) {
            Icon(
                if (row.expanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                contentDescription = if (row.expanded) "Expanded" else "Collapsed",
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant,
            )
        } else {
            Spacer(Modifier.width(20.dp))
        }
        Icon(
            fileIcon(node, row.expanded),
            contentDescription = null,
            modifier = Modifier.padding(horizontal = 6.dp).size(18.dp),
            tint = if (node.isDirectory) colors.primary else colors.onSurfaceVariant,
        )
        Text(
            node.name,
            style = MaterialTheme.typography.bodyMedium,
            color = if (dimmed) colors.onSurfaceVariant else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "Options for ${node.name}",
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                EntryAction.entries
                    .filter { it != EntryAction.PASTE || (canPaste && node.isDirectory) }
                    .filter { node.isDirectory || (it != EntryAction.NEW_FILE && it != EntryAction.NEW_FOLDER) }
                    .forEach { action ->
                        DropdownMenuItem(
                            text = { Text(action.label) },
                            onClick = {
                                menuOpen = false
                                onAction(action)
                            },
                        )
                    }
            }
        }
    }
}

private fun fileIcon(node: FileNode, expanded: Boolean): ImageVector {
    if (node.isDirectory) return if (expanded) Icons.Default.FolderOpen else Icons.Default.Folder
    return when (node.name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> Icons.Default.Html
        "css", "scss", "less" -> Icons.Default.Style
        "json", "yaml", "yml", "toml", "xml" -> Icons.Default.DataObject
        "md", "txt" -> Icons.Default.Description
        "png", "jpg", "jpeg", "gif", "webp", "svg" -> Icons.Default.Image
        "js", "mjs", "ts", "jsx", "tsx", "py", "kt", "java", "c", "h", "cpp", "php", "sh", "rb", "go",
        "rs", "gradle", "kts",
        -> Icons.Default.Code
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
}
