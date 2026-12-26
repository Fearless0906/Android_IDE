package com.devforge.ide.domain.repository

import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.Draft
import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.model.FileNode
import com.devforge.ide.domain.model.Project
import com.devforge.ide.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow

interface ProjectRepository {
    /** Most recently opened first. */
    fun observeProjects(): Flow<List<Project>>

    suspend fun get(id: Long): Project?

    suspend fun createInAppStorage(name: String): Project

    suspend fun createInDeviceFolder(name: String, parentTreeUri: String): Project

    /** Registers an existing folder, or returns the project already pointing at it. */
    suspend fun importDeviceFolder(treeUri: String): Project

    /** False if the user revoked the folder grant. Always true for app storage. */
    suspend fun hasAccess(project: Project): Boolean

    /** Re-grants access after [hasAccess] turned false. [treeUri] must be the same folder. */
    suspend fun restoreAccess(projectId: Long, treeUri: String)

    suspend fun markOpened(id: Long)

    /** Forgets a project. Files are only deleted when [deleteFiles] is true. */
    suspend fun remove(id: Long, deleteFiles: Boolean)
}

/** Real file operations inside one project. */
interface ProjectFilesRepository {
    suspend fun list(projectId: Long, directory: RelativePath): List<FileNode>

    suspend fun stat(projectId: Long, path: RelativePath): FileNode?

    suspend fun read(projectId: Long, path: RelativePath, maxBytes: Long): ByteArray

    suspend fun write(projectId: Long, path: RelativePath, content: ByteArray)

    suspend fun createFile(projectId: Long, path: RelativePath)

    suspend fun createDirectory(projectId: Long, path: RelativePath)

    suspend fun move(projectId: Long, source: RelativePath, destination: RelativePath)

    suspend fun copy(projectId: Long, source: RelativePath, destination: RelativePath)

    suspend fun freeName(projectId: Long, directory: RelativePath, name: String): String

    suspend fun delete(projectId: Long, path: RelativePath)
}

/** Open editor tabs and unsaved changes of each project. */
interface EditorStateRepository {
    /** Open tabs in display order. */
    suspend fun openTabs(projectId: Long): List<RelativePath>

    suspend fun activeFile(projectId: Long): RelativePath?

    /** Replaces the stored tab list. [active] must be in [paths], or null when [paths] is empty. */
    suspend fun setOpenTabs(projectId: Long, paths: List<RelativePath>, active: RelativePath?)

    suspend fun draft(projectId: Long, path: RelativePath): Draft?

    suspend fun saveDraft(projectId: Long, draft: Draft)

    suspend fun clearDraft(projectId: Long, path: RelativePath)

    /** Keeps the open file and drafts attached after [from] was renamed or moved. */
    suspend fun onMoved(projectId: Long, from: RelativePath, to: RelativePath)

    /** Forgets state for [path] and everything inside it after it was deleted. */
    suspend fun onDeleted(projectId: Long, path: RelativePath)

    suspend fun clearProject(projectId: Long)
}

interface SettingsRepository {
    val themeMode: Flow<ThemeMode>

    val editorSettings: Flow<EditorSettings>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setEditorSettings(settings: EditorSettings)
}
