package com.devforge.ide.domain.testing

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.Draft
import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.model.FileNode
import com.devforge.ide.domain.model.Project
import com.devforge.ide.domain.model.ProjectLocation
import com.devforge.ide.domain.model.ThemeMode
import com.devforge.ide.domain.repository.EditorStateRepository
import com.devforge.ide.domain.repository.ProjectFilesRepository
import com.devforge.ide.domain.repository.ProjectRepository
import com.devforge.ide.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory files; a null value marks a directory. */
class FakeProjectFiles : ProjectFilesRepository {
    val entries = linkedMapOf<RelativePath, ByteArray?>()
    var failWrites = false

    fun put(path: String, content: String) {
        entries[RelativePath.parse(path)] = content.toByteArray()
    }

    fun text(path: String): String? = entries[RelativePath.parse(path)]?.decodeToString()

    override suspend fun list(projectId: Long, directory: RelativePath): List<FileNode> =
        entries.keys.filter { !it.isRoot && it.parent == directory }.map { node(it) }

    override suspend fun stat(projectId: Long, path: RelativePath): FileNode? =
        if (path in entries) node(path) else null

    override suspend fun read(projectId: Long, path: RelativePath, maxBytes: Long): ByteArray {
        val content = entries[path] ?: throw FileOperationException.NotFound(path.name)
        if (content.size > maxBytes) throw FileOperationException.TooLarge(path.name, maxBytes)
        return content
    }

    override suspend fun write(projectId: Long, path: RelativePath, content: ByteArray) {
        if (failWrites) throw FileOperationException.Failed("Disk full")
        if (path !in entries) throw FileOperationException.NotFound(path.name)
        entries[path] = content
    }

    override suspend fun createFile(projectId: Long, path: RelativePath) {
        if (path in entries) throw FileOperationException.AlreadyExists(path.name)
        entries[path] = ByteArray(0)
    }

    override suspend fun createDirectory(projectId: Long, path: RelativePath) {
        if (path in entries) throw FileOperationException.AlreadyExists(path.name)
        entries[path] = null
    }

    override suspend fun move(projectId: Long, source: RelativePath, destination: RelativePath) {
        entries.keys.filter { it.isSameOrInside(source) }.forEach {
            entries[it.rebase(source, destination)] = entries.remove(it)
        }
    }

    override suspend fun copy(projectId: Long, source: RelativePath, destination: RelativePath) {
        entries.keys.filter { it.isSameOrInside(source) }.forEach {
            entries[it.rebase(source, destination)] = entries[it]
        }
    }

    override suspend fun freeName(projectId: Long, directory: RelativePath, name: String) = name

    override suspend fun delete(projectId: Long, path: RelativePath) {
        entries.keys.removeAll { it.isSameOrInside(path) }
    }

    private fun node(path: RelativePath) =
        FileNode(path, entries[path] == null, entries[path]?.size?.toLong() ?: 0, 0)
}

class FakeEditorState : EditorStateRepository {
    val drafts = mutableMapOf<RelativePath, Draft>()
    val tabs = mutableListOf<RelativePath>()
    var active: RelativePath? = null

    override suspend fun openTabs(projectId: Long) = tabs.toList()

    override suspend fun activeFile(projectId: Long) = active

    override suspend fun setOpenTabs(projectId: Long, paths: List<RelativePath>, active: RelativePath?) {
        tabs.clear()
        tabs += paths.distinct()
        this.active = active?.takeIf { it in tabs } ?: tabs.firstOrNull()
    }

    override suspend fun draft(projectId: Long, path: RelativePath) = drafts[path]

    override suspend fun saveDraft(projectId: Long, draft: Draft) {
        drafts[draft.path] = draft
    }

    override suspend fun clearDraft(projectId: Long, path: RelativePath) {
        drafts.remove(path)
    }

    override suspend fun onMoved(projectId: Long, from: RelativePath, to: RelativePath) {
        val rewritten = tabs.map { if (it.isSameOrInside(from)) it.rebase(from, to) else it }.distinct()
        tabs.clear()
        tabs += rewritten
        active = active?.let { if (it.isSameOrInside(from)) it.rebase(from, to) else it }
            ?.takeIf { it in tabs } ?: tabs.firstOrNull()
        drafts.keys.filter { it.isSameOrInside(from) }.forEach {
            val moved = it.rebase(from, to)
            drafts[moved] = drafts.remove(it)!!.copy(path = moved)
        }
    }

    override suspend fun onDeleted(projectId: Long, path: RelativePath) {
        tabs.removeAll { it.isSameOrInside(path) }
        if (active?.isSameOrInside(path) == true) active = tabs.firstOrNull()
        drafts.keys.removeAll { it.isSameOrInside(path) }
    }

    override suspend fun clearProject(projectId: Long) {
        active = null
        tabs.clear()
        drafts.clear()
    }
}

class FakeSettings : SettingsRepository {
    private val theme = MutableStateFlow(ThemeMode.DARK)
    private val editor = MutableStateFlow(EditorSettings())

    override val themeMode: Flow<ThemeMode> = theme
    override val editorSettings: Flow<EditorSettings> = editor

    override suspend fun setThemeMode(mode: ThemeMode) {
        theme.value = mode
    }

    override suspend fun setEditorSettings(settings: EditorSettings) {
        editor.value = settings.normalized()
    }
}

class FakeProjects : ProjectRepository {
    private val projects = MutableStateFlow(listOf<Project>())
    val removed = mutableListOf<Pair<Long, Boolean>>()
    var accessGranted = true

    fun add(name: String): Project {
        val project = Project(projects.value.size + 1L, name, ProjectLocation.AppStorage(name), 0, 0)
        projects.value += project
        return project
    }

    fun addFolder(treeUri: String): Project {
        val location = ProjectLocation.DeviceFolder(treeUri, "docs")
        val project = Project(projects.value.size + 1L, "docs", location, 0, 0)
        projects.value += project
        return project
    }

    override fun observeProjects(): Flow<List<Project>> = projects

    override suspend fun get(id: Long) = projects.value.firstOrNull { it.id == id }

    override suspend fun createInAppStorage(name: String) = add(name)

    override suspend fun createInDeviceFolder(name: String, parentTreeUri: String) = add(name)

    override suspend fun importDeviceFolder(treeUri: String) = add("imported")

    override suspend fun hasAccess(project: Project) = accessGranted

    override suspend fun restoreAccess(projectId: Long, treeUri: String) {
        accessGranted = true
    }

    override suspend fun markOpened(id: Long) = Unit

    override suspend fun remove(id: Long, deleteFiles: Boolean) {
        removed += id to deleteFiles
        projects.value = projects.value.filterNot { it.id == id }
    }
}
