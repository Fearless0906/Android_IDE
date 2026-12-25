package com.devforge.ide.feature.explorer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.FileNode
import com.devforge.ide.domain.repository.ProjectFilesRepository
import com.devforge.ide.domain.usecase.CopyEntryUseCase
import com.devforge.ide.domain.usecase.DeleteEntryUseCase
import com.devforge.ide.domain.usecase.MoveEntryUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Clipboard(val node: FileNode, val cut: Boolean)

data class ExplorerRow(val node: FileNode, val depth: Int, val expanded: Boolean)

data class ExplorerState(
    val children: Map<RelativePath, List<FileNode>> = emptyMap(),
    val expanded: Set<RelativePath> = emptySet(),
    val clipboard: Clipboard? = null,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
) {
    val rows: List<ExplorerRow> by lazy {
        buildList {
            fun visit(directory: RelativePath, depth: Int) {
                children[directory]?.forEach { node ->
                    val open = node.isDirectory && node.path in expanded
                    add(ExplorerRow(node, depth, open))
                    if (open) visit(node.path, depth + 1)
                }
            }
            visit(RelativePath.ROOT, 0)
        }
    }
}

/** Changes the editor needs to follow. */
sealed interface ExplorerEvent {
    data class OpenFile(val path: RelativePath) : ExplorerEvent

    data class Moved(val from: RelativePath, val to: RelativePath) : ExplorerEvent

    data class Deleted(val path: RelativePath) : ExplorerEvent
}

@HiltViewModel
class ExplorerViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val files: ProjectFilesRepository,
    private val moveEntry: MoveEntryUseCase,
    private val copyEntry: CopyEntryUseCase,
    private val deleteEntry: DeleteEntryUseCase,
) : ViewModel() {

    private val projectId: Long = checkNotNull(savedState["projectId"])

    private val mutableState = MutableStateFlow(ExplorerState())
    val state = mutableState.asStateFlow()

    private val eventChannel = Channel<ExplorerEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    // Serialises mutations so a refresh never observes half of one.
    private val lock = Mutex()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { lock.withLock { reload() } }
    }

    fun toggle(directory: RelativePath) {
        if (directory in state.value.expanded) {
            mutableState.update { it.copy(expanded = it.expanded - directory) }
        } else {
            expand(directory)
        }
    }

    fun collapseAll() = mutableState.update { it.copy(expanded = emptySet()) }

    fun open(node: FileNode) {
        if (node.isDirectory) {
            toggle(node.path)
        } else {
            viewModelScope.launch { eventChannel.send(ExplorerEvent.OpenFile(node.path)) }
        }
    }

    fun createFile(directory: RelativePath, name: String) = mutate {
        val path = directory.child(name)
        files.createFile(projectId, path)
        expand(directory)
        eventChannel.send(ExplorerEvent.OpenFile(path))
    }

    fun createFolder(directory: RelativePath, name: String) = mutate {
        files.createDirectory(projectId, directory.child(name))
        expand(directory)
    }

    fun rename(node: FileNode, newName: String) = mutate {
        move(node.path, node.path.parent.child(newName))
    }

    fun delete(node: FileNode) = mutate {
        deleteEntry(projectId, node.path)
        mutableState.update { state ->
            state.copy(
                expanded = state.expanded.filterNot { it.isSameOrInside(node.path) }.toSet(),
                clipboard = state.clipboard?.takeUnless { it.node.path.isSameOrInside(node.path) },
            )
        }
        eventChannel.send(ExplorerEvent.Deleted(node.path))
    }

    fun copy(node: FileNode) = mutableState.update { it.copy(clipboard = Clipboard(node, cut = false)) }

    fun cut(node: FileNode) = mutableState.update { it.copy(clipboard = Clipboard(node, cut = true)) }

    fun paste(directory: RelativePath) {
        val clipboard = state.value.clipboard ?: return
        mutate {
            val source = clipboard.node.path
            if (clipboard.cut) {
                // A move never renames to dodge a conflict; the user can rename first.
                move(source, directory.child(clipboard.node.name))
                mutableState.update { it.copy(clipboard = null) }
            } else {
                copyEntry(projectId, source, directory)
            }
            expand(directory)
        }
    }

    fun errorShown() = mutableState.update { it.copy(error = null) }

    private suspend fun move(from: RelativePath, to: RelativePath) {
        if (from == to) return
        moveEntry(projectId, from, to)
        mutableState.update { state ->
            state.copy(
                expanded = state.expanded
                    .map { if (it.isSameOrInside(from)) it.rebase(from, to) else it }
                    .toSet(),
                clipboard = state.clipboard?.takeUnless { it.node.path.isSameOrInside(from) },
            )
        }
        eventChannel.send(ExplorerEvent.Moved(from, to))
    }

    private fun expand(directory: RelativePath) {
        if (directory.isRoot) return
        mutableState.update { it.copy(expanded = it.expanded + directory) }
        viewModelScope.launch {
            try {
                val listed = files.list(projectId, directory)
                mutableState.update { it.copy(children = it.children + (directory to listed)) }
            } catch (e: Exception) {
                mutableState.update { it.copy(expanded = it.expanded - directory, error = e.message) }
            }
        }
    }

    private fun mutate(block: suspend () -> Unit) {
        viewModelScope.launch {
            lock.withLock {
                mutableState.update { it.copy(busy = true) }
                try {
                    block()
                } catch (e: Exception) {
                    mutableState.update { it.copy(error = e.message ?: "That didn't work.") }
                }
                reload()
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun reload() {
        try {
            val listed = mutableMapOf(RelativePath.ROOT to files.list(projectId, RelativePath.ROOT))
            val stillExpanded = mutableSetOf<RelativePath>()
            // Shallowest first, so a folder is only listed if its parent still shows it.
            state.value.expanded.sortedBy { it.segments.size }.forEach { directory ->
                val visible = listed[directory.parent]?.any { it.path == directory && it.isDirectory }
                if (visible == true) {
                    listed[directory] = files.list(projectId, directory)
                    stillExpanded += directory
                }
            }
            mutableState.update { it.copy(children = listed, expanded = stillExpanded, loading = false) }
        } catch (e: Exception) {
            mutableState.update { it.copy(children = emptyMap(), loading = false, error = e.message) }
        }
    }
}
