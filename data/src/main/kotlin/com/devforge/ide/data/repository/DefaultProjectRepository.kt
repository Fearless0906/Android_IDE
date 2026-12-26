package com.devforge.ide.data.repository

import androidx.core.net.toUri
import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.common.IoDispatcher
import com.devforge.ide.core.database.ProjectDao
import com.devforge.ide.core.database.ProjectEntity
import com.devforge.ide.core.filesystem.ProjectStorageFactory
import com.devforge.ide.core.filesystem.FolderAccess
import com.devforge.ide.core.filesystem.SafProjectStorage
import com.devforge.ide.core.filesystem.exists
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.Project
import com.devforge.ide.domain.model.ProjectLocation
import com.devforge.ide.domain.repository.EditorStateRepository
import com.devforge.ide.domain.repository.ProjectRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class DefaultProjectRepository @Inject constructor(
    private val dao: ProjectDao,
    private val storageFactory: ProjectStorageFactory,
    private val folderAccess: FolderAccess,
    private val editorState: EditorStateRepository,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ProjectRepository {

    override fun observeProjects(): Flow<List<Project>> =
        dao.observeAll().map { projects -> projects.map { it.toModel() } }

    override suspend fun get(id: Long): Project? = dao.get(id)?.toModel()

    override suspend fun createInAppStorage(name: String): Project = withContext(io) {
        val storage = storageFactory.appProjects()
        val path = RelativePath.ROOT.child(name)
        if (storage.exists(path)) throw FileOperationException.AlreadyExists(name)
        storage.createDirectory(path)
        try {
            insert(name, directoryName = name)
        } catch (e: Exception) {
            runCatching { storage.delete(path) }
            throw e
        }
    }

    override suspend fun createInDeviceFolder(name: String, parentTreeUri: String): Project =
        withContext(io) {
            val tree = parentTreeUri.toUri()
            folderAccess.persist(tree)
            try {
                val parent = storageFactory.deviceFolder(tree, folderAccess.treeDocumentId(tree))
                        as SafProjectStorage
                val path = RelativePath.ROOT.child(name)
                if (parent.exists(path)) throw FileOperationException.AlreadyExists(name)
                parent.createDirectory(path)
                val documentId = parent.documentId(path)
                    ?: throw FileOperationException.Failed("Couldn't create \"$name\".")
                insert(name, treeUri = parentTreeUri, documentId = documentId)
            } catch (e: Exception) {
                releaseIfUnused(parentTreeUri)
                throw e
            }
        }

    override suspend fun importDeviceFolder(treeUri: String): Project = withContext(io) {
        val tree = treeUri.toUri()
        folderAccess.persist(tree)
        val documentId = folderAccess.treeDocumentId(tree)
        dao.findByFolder(treeUri, documentId)?.let { existing ->
            markOpened(existing.id)
            return@withContext existing.toModel()
        }
        try {
            val root = storageFactory.deviceFolder(tree, documentId).stat(RelativePath.ROOT)
            if (root?.isDirectory != true) throw FileOperationException.NotFound("Selected folder")
            val name = folderAccess.displayName(tree, documentId)
                ?: documentId.substringAfterLast('/').substringAfterLast(':').ifEmpty { "Imported project" }
            insert(name, treeUri = treeUri, documentId = documentId)
        } catch (e: Exception) {
            releaseIfUnused(treeUri)
            throw e
        }
    }

    override suspend fun hasAccess(project: Project): Boolean = withContext(io) {
        when (val location = project.location) {
            is ProjectLocation.AppStorage -> true
            is ProjectLocation.DeviceFolder -> folderAccess.hasAccess(location.treeUri.toUri())
        }
    }

    override suspend fun restoreAccess(projectId: Long, treeUri: String): Unit = withContext(io) {
        val project = dao.get(projectId) ?: throw FileOperationException.NotFound("Project")
        if (project.treeUri != treeUri) {
            throw FileOperationException.NotAllowed("Choose the same folder to restore access.")
        }
        folderAccess.persist(treeUri.toUri())
    }

    override suspend fun markOpened(id: Long) = dao.setLastOpened(id, System.currentTimeMillis())

    override suspend fun remove(id: Long, deleteFiles: Boolean): Unit = withContext(io) {
        val project = dao.get(id) ?: return@withContext
        if (deleteFiles) deleteFiles(project)
        dao.delete(id)
        editorState.clearProject(id)
        project.treeUri?.let { releaseIfUnused(it) }
    }

    private fun deleteFiles(project: ProjectEntity) {
        val directoryName = project.directoryName
        if (directoryName != null) {
            val storage = storageFactory.appProjects()
            val path = RelativePath.ROOT.child(directoryName)
            if (storage.exists(path)) storage.delete(path)
            return
        }
        val tree = project.treeUri!!.toUri()
        val documentId = checkNotNull(project.documentId)
        // An imported folder is the grant itself; only folders DevForge created inside a
        // grant may ever be deleted.
        if (documentId == folderAccess.treeDocumentId(tree)) {
            throw FileOperationException.NotAllowed("DevForge doesn't delete imported folders.")
        }
        (storageFactory.deviceFolder(tree, documentId) as SafProjectStorage).deleteRootDocument()
    }

    private suspend fun insert(
        name: String,
        directoryName: String? = null,
        treeUri: String? = null,
        documentId: String? = null,
    ): Project {
        val now = System.currentTimeMillis()
        val entity = ProjectEntity(
            name = name,
            directoryName = directoryName,
            treeUri = treeUri,
            documentId = documentId,
            createdAt = now,
            lastOpenedAt = now,
        )
        return entity.copy(id = dao.insert(entity)).toModel()
    }

    private suspend fun releaseIfUnused(treeUri: String) {
        if (dao.countUsingTree(treeUri) == 0) folderAccess.release(treeUri.toUri())
    }

    private fun ProjectEntity.toModel() = Project(
        id = id,
        name = name,
        location = if (directoryName != null) {
            ProjectLocation.AppStorage(directoryName!!)
        } else {
            ProjectLocation.DeviceFolder(checkNotNull(treeUri), checkNotNull(documentId))
        },
        createdAt = createdAt,
        lastOpenedAt = lastOpenedAt,
    )
}
