package com.devforge.ide.core.filesystem

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.core.security.RelativePath.Companion.existingChild
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SyncFailedException
import java.security.MessageDigest

/**
 * Project files inside a Storage Access Framework tree the user picked. The project root
 * is [rootDocumentId], which is the tree itself or a folder within it.
 *
 * Documents can't be renamed over each other atomically, so [write] keeps a copy of the
 * previous content in [backupDir] and restores it if writing fails.
 */
class SafProjectStorage(
    private val resolver: ContentResolver,
    private val treeUri: Uri,
    private val rootDocumentId: String,
    private val backupDir: File,
) : ProjectStorage {

    private data class Doc(
        val id: String,
        val name: String,
        val isDirectory: Boolean,
        val size: Long,
        val lastModified: Long,
        val flags: Int,
    )

    override fun stat(path: RelativePath): StorageEntry? = find(path)?.let { entry(path, it) }

    fun documentId(path: RelativePath): String? = find(path)?.id

    /** Deletes the project folder itself, which [delete] refuses to do. */
    fun deleteRootDocument() {
        if (query(rootDocumentId) == null) return
        val root = RelativePath.ROOT
        val deleted = provider(root) { DocumentsContract.deleteDocument(resolver, uri(rootDocumentId)) }
        if (!deleted) throw FileOperationException.Failed("Couldn't delete the project folder.")
    }

    override fun list(directory: RelativePath): List<StorageEntry> {
        val doc = require(directory)
        return children(doc.id).mapNotNull { child ->
            // Skip names that can't be addressed safely (for example containing "/").
            val path = runCatching { directory.existingChild(child.name) }.getOrNull()
            path?.let { entry(it, child) }
        }
    }

    override fun openInput(path: RelativePath): InputStream {
        val doc = require(path)
        return provider(path) { resolver.openInputStream(uri(doc.id)) }
            ?: throw FileOperationException.Failed("Couldn't open \"${path.name}\".")
    }

    override fun openOutput(path: RelativePath): OutputStream {
        val doc = require(path)
        return provider(path) { resolver.openOutputStream(uri(doc.id), "wt") }
            ?: throw FileOperationException.Failed("Couldn't write \"${path.name}\".")
    }

    override fun write(path: RelativePath, content: ByteArray) {
        val doc = require(path)
        if (doc.isDirectory) throw FileOperationException.NotAllowed("\"${path.name}\" is a folder.")
        val original = openInput(path).use { it.readBytes() }
        backup(path, original)
        try {
            overwrite(doc.id, path, content)
        } catch (e: Exception) {
            runCatching { overwrite(doc.id, path, original) }
            throw e
        }
    }

    override fun createFile(path: RelativePath): StorageEntry =
        // A generic MIME type stops providers from appending an extension to the name.
        create(path, "application/octet-stream")

    override fun createDirectory(path: RelativePath): StorageEntry =
        create(path, Document.MIME_TYPE_DIR)

    override fun delete(path: RelativePath) {
        if (path.isRoot) throw FileOperationException.NotAllowed("The project root can't be deleted here.")
        val doc = require(path)
        val deleted = provider(path) { DocumentsContract.deleteDocument(resolver, uri(doc.id)) }
        if (!deleted) throw FileOperationException.Failed("Couldn't delete \"${path.name}\".")
    }

    override fun move(source: RelativePath, destination: RelativePath) {
        requireTransferable(source, destination)
        val doc = require(source)
        when {
            source.parent == destination.parent -> rename(source, doc, destination.name)
            source.name == destination.name && doc.flags and Document.FLAG_SUPPORTS_MOVE != 0 -> {
                val from = require(source.parent)
                val to = require(destination.parent)
                provider(source) {
                    DocumentsContract.moveDocument(resolver, uri(doc.id), uri(from.id), uri(to.id))
                } ?: throw FileOperationException.Failed("Couldn't move \"${source.name}\".")
            }
            else -> {
                copy(source, destination)
                delete(source)
            }
        }
    }

    private fun rename(path: RelativePath, doc: Doc, newName: String) {
        if (doc.flags and Document.FLAG_SUPPORTS_RENAME == 0) {
            throw FileOperationException.NotAllowed("This storage doesn't support renaming.")
        }
        provider(path) { DocumentsContract.renameDocument(resolver, uri(doc.id), newName) }
    }

    private fun create(path: RelativePath, mimeType: String): StorageEntry {
        if (path.isRoot || find(path) != null) throw FileOperationException.AlreadyExists(path.name)
        val parent = require(path.parent)
        val created = provider(path) {
            DocumentsContract.createDocument(resolver, uri(parent.id), mimeType, path.name)
        } ?: throw FileOperationException.Failed("Couldn't create \"${path.name}\".")
        val doc = query(DocumentsContract.getDocumentId(created))
            ?: throw FileOperationException.Failed("Couldn't create \"${path.name}\".")
        if (doc.name != path.name) {
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            throw FileOperationException.Failed(
                "This storage renamed \"${path.name}\" to \"${doc.name}\", so it wasn't created.",
            )
        }
        return entry(path, doc)
    }

    private fun overwrite(documentId: String, path: RelativePath, content: ByteArray) {
        val descriptor: ParcelFileDescriptor = provider(path) {
            resolver.openFileDescriptor(uri(documentId), "wt")
        } ?: throw FileOperationException.Failed("Couldn't write \"${path.name}\".")
        provider(path) {
            descriptor.use {
                FileOutputStream(it.fileDescriptor).use { stream ->
                    stream.write(content)
                    try {
                        stream.fd.sync()
                    } catch (_: SyncFailedException) {
                        // Pipe-backed providers can't sync.
                    }
                }
            }
        }
    }

    private fun backup(path: RelativePath, content: ByteArray) {
        val key = MessageDigest.getInstance("SHA-256")
            .digest("$treeUri|$rootDocumentId|$path".toByteArray())
            .joinToString("") { "%02x".format(it) }
        try {
            backupDir.mkdirs()
            File(backupDir, key).writeBytes(content)
        } catch (e: IOException) {
            throw FileOperationException.Failed("Couldn't back up \"${path.name}\", so it wasn't saved.", e)
        }
    }

    private fun require(path: RelativePath): Doc =
        find(path) ?: throw FileOperationException.NotFound(path.name.ifEmpty { "Project folder" })

    private fun find(path: RelativePath): Doc? {
        var doc = query(rootDocumentId) ?: return null
        for (segment in path.segments) {
            if (!doc.isDirectory) return null
            doc = children(doc.id).firstOrNull { it.name == segment } ?: return null
        }
        return doc
    }

    private fun query(documentId: String): Doc? =
        queryDocs(uri(documentId)).firstOrNull()

    private fun children(documentId: String): List<Doc> =
        queryDocs(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId))

    private fun queryDocs(uri: Uri): List<Doc> = try {
        resolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        Doc(
                            id = cursor.getString(0),
                            name = cursor.getString(1),
                            isDirectory = cursor.getString(2) == Document.MIME_TYPE_DIR,
                            size = if (cursor.isNull(3)) 0 else cursor.getLong(3),
                            lastModified = if (cursor.isNull(4)) 0 else cursor.getLong(4),
                            flags = cursor.getInt(5),
                        ),
                    )
                }
            }
        }.orEmpty()
    } catch (_: SecurityException) {
        throw FileOperationException.AccessLost()
    } catch (_: IllegalArgumentException) {
        // Providers signal a missing document this way.
        emptyList()
    }

    private fun uri(documentId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)

    private fun entry(path: RelativePath, doc: Doc) =
        StorageEntry(path, doc.isDirectory, doc.size, doc.lastModified)

    private inline fun <T> provider(path: RelativePath, block: () -> T): T = try {
        block()
    } catch (e: FileOperationException) {
        throw e
    } catch (_: SecurityException) {
        throw FileOperationException.AccessLost()
    } catch (_: FileNotFoundException) {
        throw FileOperationException.NotFound(path.name)
    } catch (e: Exception) {
        // Providers are third-party code and may throw anything.
        throw FileOperationException.Failed("Storage error on \"${path.name}\": ${e.message}", e)
    }

    private companion object {
        val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )
    }
}
