package com.devforge.ide.data.repository

import androidx.core.net.toUri
import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.common.IoDispatcher
import com.devforge.ide.core.database.ProjectDao
import com.devforge.ide.core.filesystem.ProjectStorage
import com.devforge.ide.core.filesystem.ProjectStorageFactory
import com.devforge.ide.core.filesystem.FolderAccess
import com.devforge.ide.core.filesystem.StorageEntry
import com.devforge.ide.core.filesystem.copy
import com.devforge.ide.core.filesystem.freeName
import com.devforge.ide.core.filesystem.read
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.FileNode
import com.devforge.ide.domain.repository.ProjectFilesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Singleton
class DefaultProjectFilesRepository @Inject constructor(
    private val dao: ProjectDao,
    private val storageFactory: ProjectStorageFactory,
    private val folderAccess: FolderAccess,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : ProjectFilesRepository {

    override suspend fun list(projectId: Long, directory: RelativePath): List<FileNode> =
        withStorage(projectId) { storage ->
            storage.list(directory)
                .map { it.toNode() }
                .sortedWith(compareByDescending<FileNode> { it.isDirectory }.thenBy { it.name.lowercase() })
        }

    override suspend fun stat(projectId: Long, path: RelativePath): FileNode? =
        withStorage(projectId) { it.stat(path)?.toNode() }

    override suspend fun read(projectId: Long, path: RelativePath, maxBytes: Long): ByteArray =
        withStorage(projectId) { it.read(path, maxBytes) }

    override suspend fun write(projectId: Long, path: RelativePath, content: ByteArray) =
        withStorage(projectId) { it.write(path, content) }

    override suspend fun createFile(projectId: Long, path: RelativePath): Unit =
        withStorage(projectId) { it.createFile(path) }

    override suspend fun createDirectory(projectId: Long, path: RelativePath): Unit =
        withStorage(projectId) { it.createDirectory(path) }

    override suspend fun move(projectId: Long, source: RelativePath, destination: RelativePath) =
        withStorage(projectId) { it.move(source, destination) }

    override suspend fun copy(projectId: Long, source: RelativePath, destination: RelativePath) =
        withStorage(projectId) { it.copy(source, destination) }

    override suspend fun freeName(projectId: Long, directory: RelativePath, name: String): String =
        withStorage(projectId) { it.freeName(directory, name) }

    override suspend fun delete(projectId: Long, path: RelativePath) =
        withStorage(projectId) { it.delete(path) }

    private suspend fun <T> withStorage(projectId: Long, block: (ProjectStorage) -> T): T =
        withContext(io) {
            val project = dao.get(projectId) ?: throw FileOperationException.NotFound("Project")
            val directoryName = project.directoryName
            val storage = if (directoryName != null) {
                storageFactory.appProject(directoryName)
            } else {
                val tree = project.treeUri!!.toUri()
                if (!folderAccess.hasAccess(tree)) throw FileOperationException.AccessLost()
                storageFactory.deviceFolder(tree, checkNotNull(project.documentId))
            }
            block(storage)
        }

    private fun StorageEntry.toNode() = FileNode(path, isDirectory, size, lastModified)
}
