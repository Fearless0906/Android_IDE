package com.devforge.ide.feature.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devforge.ide.core.common.ApplicationScope
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.Draft
import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.model.ProjectLocation
import com.devforge.ide.domain.repository.EditorStateRepository
import com.devforge.ide.domain.repository.ProjectFilesRepository
import com.devforge.ide.domain.repository.ProjectRepository
import com.devforge.ide.domain.repository.SettingsRepository
import com.devforge.ide.domain.usecase.OpenDocumentUseCase
import com.devforge.ide.domain.usecase.SaveDocumentUseCase
import com.devforge.ide.domain.usecase.SaveResult
import com.devforge.ide.domain.usecase.TextFiles
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class EditorTab(
    val path: RelativePath,
    val dirty: Boolean,
)

data class EditorState(
    val projectName: String = "",
    /** Set when a device folder's permission was revoked; holds the folder to re-grant. */
    val lostFolderUri: String? = null,
    val projectMissing: Boolean = false,
    val tabs: List<EditorTab> = emptyList(),
    val path: RelativePath? = null,
    /** Identifies the active buffer; changes whenever the editor must show another document. */
    val doc: Int = 0,
    val language: String? = null,
    val loading: Boolean = false,
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val conflict: Boolean = false,
    val pendingClose: RelativePath? = null,
    val settings: EditorSettings = EditorSettings(),
    val findMatches: Int = 0,
    val findIndex: Int = -1,
    val findShortcut: Int = 0,
    /** Bumped when the set of open documents or the active document changes. */
    val session: Int = 0,
    val message: String? = null,
)

@HiltViewModel
class EditorViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val projects: ProjectRepository,
    private val files: ProjectFilesRepository,
    private val editorState: EditorStateRepository,
    private val settingsRepository: SettingsRepository,
    private val openDocument: OpenDocumentUseCase,
    private val saveDocument: SaveDocumentUseCase,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private class Buffer(
        val doc: Int,
        var path: RelativePath,
        var text: String,
        /** What's on disk; null once the file was deleted outside the app. */
        var savedText: String?,
        var baseVersion: String,
        var hasBom: Boolean,
        /** True while [text] is a recovered draft that differs from the file. */
        var restored: Boolean,
        var discarded: Boolean = false,
        var canUndo: Boolean = false,
        var canRedo: Boolean = false,
    ) {
        val dirty: Boolean get() = text != savedText
    }

    private val projectId: Long = checkNotNull(savedState["projectId"])

    private val mutableState = MutableStateFlow(EditorState())
    val state = mutableState.asStateFlow()

    private val buffers = linkedMapOf<RelativePath, Buffer>()
    private var current: Buffer? = null
    private val discardedDocs = mutableSetOf<Int>()
    private var generation = 0
    private var session = 0
    private var openJob: Job? = null
    private var autoSaveJob: Job? = null
    private val saveLock = Mutex()

    // Keeps draft and save operations in the order they were requested.
    private val persistLock = Mutex()

    init {
        viewModelScope.launch {
            settingsRepository.editorSettings.collect { settings ->
                mutableState.update { it.copy(settings = settings) }
                if (settings.autoSave) scheduleAutoSave() else autoSaveJob?.cancel()
            }
        }
        openJob = viewModelScope.launch { load() }
    }

    /** Snapshot the editor page needs after it starts or restarts. */
    fun syncCommand(): EditorCommand.Sync = EditorCommand.Sync(
        documents = buffers.values.filterNot { it.discarded }.map {
            EditorCommand.Sync.Document(it.doc, it.path.name, it.text)
        },
        activeDoc = current?.doc ?: 0,
    )

    /** The command that loads the current buffer, for tests that inspect the active document. */
    fun openCommand(): EditorCommand = current?.let {
        EditorCommand.Sync(
            documents = listOf(EditorCommand.Sync.Document(it.doc, it.path.name, it.text)),
            activeDoc = it.doc,
        )
    } ?: EditorCommand.Sync(emptyList(), 0)

    fun open(path: RelativePath) {
        buffers[path]?.let {
            activate(it)
            return
        }
        openJob?.cancel()
        openJob = viewModelScope.launch { openNow(path) }
    }

    fun activate(path: RelativePath) {
        buffers[path]?.let(::activate)
    }

    fun closeFile() {
        current?.path?.let(::requestClose)
    }

    fun requestClose(path: RelativePath) {
        val buffer = buffers[path] ?: return
        if (buffer.dirty) {
            mutableState.update { it.copy(pendingClose = path) }
        } else {
            closeNow(path, discardDraft = true)
        }
    }

    fun dismissClose() = mutableState.update { it.copy(pendingClose = null) }

    fun confirmClose(save: Boolean) {
        val path = state.value.pendingClose ?: return
        mutableState.update { it.copy(pendingClose = null) }
        val buffer = buffers[path] ?: return
        if (save) {
            save(buffer, expectedVersion = buffer.baseVersion) {
                if (!buffer.dirty) closeNow(path, discardDraft = true)
            }
        } else {
            closeNow(path, discardDraft = true)
        }
    }

    fun saveAll() {
        buffers.values.filter { it.dirty && !it.discarded }.forEach { buffer ->
            save(buffer, expectedVersion = buffer.baseVersion)
        }
    }

    fun onMessage(message: EditorMessage) {
        when (message) {
            is EditorMessage.Opened -> onOpened(message)
            is EditorMessage.Changed -> onChanged(message)
            is EditorMessage.Save -> onSave(message)
            is EditorMessage.FindResult -> mutableState.update {
                it.copy(findMatches = message.matches, findIndex = message.index)
            }
            EditorMessage.FindShortcut -> mutableState.update { it.copy(findShortcut = it.findShortcut + 1) }
            is EditorMessage.Error -> mutableState.update { it.copy(message = "Editor error: ${message.message}") }
            EditorMessage.Ready, is EditorMessage.Flushed -> Unit
        }
    }

    fun overwrite() {
        mutableState.update { it.copy(conflict = false) }
        current?.let { save(it, expectedVersion = null) }
    }

    fun reload() {
        val buffer = current ?: return
        mutableState.update { it.copy(conflict = false) }
        buffer.discarded = true
        discardedDocs += buffer.doc
        openJob?.cancel()
        openJob = viewModelScope.launch {
            persist { editorState.clearDraft(projectId, buffer.path) }
            val path = buffer.path
            buffers.remove(path)
            openNow(path, ignoreDraft = true)
        }
    }

    fun dismissConflict() = mutableState.update { it.copy(conflict = false) }

    fun messageShown() = mutableState.update { it.copy(message = null) }

    /** Picks up edits made by other apps while DevForge was in the background. */
    fun checkExternalChanges() {
        val snapshot = buffers.values.toList()
        viewModelScope.launch {
            snapshot.forEach { buffer ->
                if (buffer.discarded || buffer !in buffers.values) return@forEach
                try {
                    if (files.stat(projectId, buffer.path) == null) {
                        if (buffer.savedText == null) return@forEach
                        buffer.savedText = null
                        publish(buffer)
                        persistDraft(buffer)
                        showMessage("${buffer.path.name} was deleted outside DevForge. Save to recreate it.")
                        return@forEach
                    }
                    val bytes = files.read(projectId, buffer.path, TextFiles.MAX_EDITABLE_BYTES)
                    if (TextFiles.version(bytes) == buffer.baseVersion) return@forEach
                    if (buffer.dirty) {
                        showMessage("${buffer.path.name} changed outside DevForge. Saving will ask before overwriting.")
                    } else if (buffer === current) {
                        val path = buffer.path
                        buffer.discarded = true
                        discardedDocs += buffer.doc
                        buffers.remove(path)
                        openNow(path, ignoreDraft = true)
                        showMessage("Reloaded changes made outside DevForge.")
                    } else {
                        val path = buffer.path
                        buffer.discarded = true
                        discardedDocs += buffer.doc
                        buffers.remove(path)
                        openNow(path, ignoreDraft = true, activate = false)
                    }
                } catch (e: Exception) {
                    showMessage(e.message)
                }
            }
        }
    }

    fun onMoved(from: RelativePath, to: RelativePath) {
        val moving = buffers.values.filter { it.path.isSameOrInside(from) }
        moving.forEach { buffer ->
            val oldPath = buffer.path
            buffers.remove(oldPath)
            buffer.path = oldPath.rebase(from, to)
            buffers[buffer.path] = buffer
            appScope.launch { persist { editorState.clearDraft(projectId, oldPath) } }
            persistDraft(buffer)
        }
        persistTabs()
        publishAll()
    }

    fun onDeleted(path: RelativePath) {
        buffers.values.filter { it.path.isSameOrInside(path) }.toList().forEach { buffer ->
            buffer.discarded = true
            discardedDocs += buffer.doc
            buffers.remove(buffer.path)
            appScope.launch { persist { editorState.clearDraft(projectId, buffer.path) } }
        }
        if (current?.discarded == true || current?.path?.isSameOrInside(path) == true) {
            current = buffers.values.lastOrNull()
        }
        persistTabs()
        publishAll()
    }

    fun restoreAccess(treeUri: String, onRestored: () -> Unit) {
        viewModelScope.launch {
            try {
                projects.restoreAccess(projectId, treeUri)
                mutableState.update { it.copy(lostFolderUri = null) }
                load()
                onRestored()
            } catch (e: Exception) {
                showMessage(e.message)
            }
        }
    }

    private suspend fun load() {
        try {
            val project = projects.get(projectId)
            if (project == null) {
                mutableState.update { it.copy(projectMissing = true) }
                return
            }
            mutableState.update { it.copy(projectName = project.name) }
            if (!projects.hasAccess(project)) {
                val folder = (project.location as ProjectLocation.DeviceFolder).treeUri
                mutableState.update { it.copy(lostFolderUri = folder) }
                return
            }
            projects.markOpened(projectId)
            val stored = editorState.openTabs(projectId)
            val active = editorState.activeFile(projectId)
            stored.forEach { path ->
                if (files.stat(projectId, path) != null) {
                    openNow(path, activate = path == active || (active == null && path == stored.last()))
                }
            }
            persistTabs()
            if (current == null) buffers.values.lastOrNull()?.let(::activate)
        } catch (e: Exception) {
            showMessage(e.message)
        }
    }

    private suspend fun openNow(path: RelativePath, ignoreDraft: Boolean = false, activate: Boolean = true) {
        mutableState.update { it.copy(loading = true) }
        try {
            persist {}
            val document = openDocument(projectId, path)
            val draft = editorState.draft(projectId, path)
            val restore = !ignoreDraft && draft != null && draft.text != document.text
            if (draft != null && !restore) persist { editorState.clearDraft(projectId, path) }
            val buffer = Buffer(
                doc = ++generation,
                path = path,
                text = if (restore) draft!!.text else document.text,
                savedText = document.text,
                baseVersion = if (restore) draft!!.baseVersion else document.version,
                hasBom = if (restore) draft!!.hasBom else document.hasBom,
                restored = restore,
            )
            buffers[path] = buffer
            persistTabs()
            if (activate) activate(buffer) else publishAll()
            if (restore) showMessage("Restored unsaved changes to ${path.name}.")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            mutableState.update { it.copy(loading = false, message = e.message) }
        }
    }

    private fun activate(buffer: Buffer) {
        current = buffer
        persistTabs()
        publishAll()
    }

    private fun closeNow(path: RelativePath, discardDraft: Boolean) {
        val buffer = buffers.remove(path) ?: return
        buffer.discarded = true
        discardedDocs += buffer.doc
        if (discardDraft) {
            appScope.launch { persist { editorState.clearDraft(projectId, path) } }
        }
        if (current === buffer) current = buffers.values.lastOrNull()
        persistTabs()
        publishAll()
    }

    private fun bufferFor(doc: Int): Buffer? =
        buffers.values.firstOrNull { it.doc == doc && !it.discarded }

    private fun onOpened(message: EditorMessage.Opened) {
        val buffer = bufferFor(message.doc) ?: return
        if (!buffer.restored && buffer.savedText == buffer.text) buffer.savedText = message.text
        buffer.text = message.text
        buffer.canUndo = message.canUndo
        buffer.canRedo = message.canRedo
        if (buffer === current) {
            mutableState.update {
                it.copy(
                    language = message.language,
                    dirty = buffer.dirty,
                    canUndo = buffer.canUndo,
                    canRedo = buffer.canRedo,
                )
            }
        }
        publishTabs()
    }

    private fun onChanged(message: EditorMessage.Changed) {
        val buffer = bufferFor(message.doc) ?: return
        buffer.text = message.text
        buffer.canUndo = message.canUndo
        buffer.canRedo = message.canRedo
        persistDraft(buffer)
        if (buffer === current) {
            mutableState.update {
                it.copy(dirty = buffer.dirty, canUndo = message.canUndo, canRedo = message.canRedo)
            }
        }
        publishTabs()
        if (state.value.settings.autoSave && buffer.dirty) scheduleAutoSave()
    }

    private fun onSave(message: EditorMessage.Save) {
        val buffer = current?.takeIf { it.doc == message.doc } ?: return
        buffer.text = message.text
        publish(buffer)
        save(buffer, expectedVersion = buffer.baseVersion)
    }

    private fun save(buffer: Buffer, expectedVersion: String?, after: (() -> Unit)? = null) {
        mutableState.update { it.copy(saving = true) }
        val text = buffer.text
        appScope.launch {
            saveLock.withLock {
                try {
                    persist { editorState.saveDraft(projectId, buffer.draft()) }
                    val result = persistLock.withLock {
                        saveDocument(projectId, buffer.path, text, buffer.hasBom, expectedVersion)
                    }
                    when (result) {
                        is SaveResult.Saved -> {
                            buffer.savedText = text
                            buffer.baseVersion = result.version
                            buffer.restored = false
                            persistDraft(buffer)
                            showMessage("Saved ${buffer.path.name}")
                            after?.invoke()
                        }
                        SaveResult.ChangedOnDisk -> {
                            if (buffer !== current) activate(buffer)
                            mutableState.update { it.copy(conflict = true) }
                        }
                    }
                } catch (e: Exception) {
                    showMessage("Couldn't save: ${e.message}")
                } finally {
                    publishAll()
                }
            }
            mutableState.update { it.copy(saving = saveLock.isLocked) }
        }
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DELAY_MS)
            buffers.values.filter { it.dirty && !it.discarded }.forEach { buffer ->
                save(buffer, expectedVersion = buffer.baseVersion)
            }
        }
    }

    private fun persistDraft(buffer: Buffer) {
        val path = buffer.path
        val draft = if (buffer.dirty) buffer.draft() else null
        appScope.launch {
            try {
                persist {
                    if (buffer.discarded) return@persist
                    if (draft != null) {
                        editorState.saveDraft(projectId, draft)
                    } else {
                        editorState.clearDraft(projectId, path)
                    }
                }
            } catch (e: Exception) {
                showMessage("Couldn't back up unsaved changes: ${e.message}")
            }
        }
    }

    private fun persistTabs() {
        val paths = buffers.keys.toList()
        val active = current?.path
        appScope.launch {
            persist { editorState.setOpenTabs(projectId, paths, active) }
        }
    }

    private suspend fun persist(block: suspend () -> Unit) = persistLock.withLock { block() }

    private fun Buffer.draft() = Draft(path, text, hasBom, baseVersion)

    private fun publish(buffer: Buffer) {
        if (buffer === current) mutableState.update { it.copy(dirty = buffer.dirty) }
        publishTabs()
    }

    private fun publishTabs() {
        mutableState.update {
            it.copy(tabs = buffers.values.map { buffer -> EditorTab(buffer.path, buffer.dirty) })
        }
    }

    private fun publishAll() {
        val buffer = current
        session += 1
        mutableState.update {
            it.copy(
                tabs = buffers.values.map { open -> EditorTab(open.path, open.dirty) },
                path = buffer?.path,
                doc = buffer?.doc ?: 0,
                session = session,
                language = if (buffer == null) null else it.language,
                loading = false,
                dirty = buffer?.dirty == true,
                canUndo = buffer?.canUndo == true,
                canRedo = buffer?.canRedo == true,
                conflict = it.conflict && buffer != null,
            )
        }
    }

    private fun showMessage(message: String?) =
        mutableState.update { it.copy(message = message ?: "Something went wrong.") }

    private companion object {
        const val AUTO_SAVE_DELAY_MS = 1_000L
    }
}
