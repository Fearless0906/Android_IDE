package com.devforge.ide.core.filesystem

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException

/**
 * A real DocumentsProvider over a temporary directory, so SAF tests exercise the actual
 * DocumentsContract calls. Document IDs are paths relative to [rootDir].
 */
class TestDocumentsProvider : DocumentsProvider() {

    override fun onCreate(): Boolean = true

    private fun rootDir() = File(context!!.filesDir, "saf-test-root").apply { mkdirs() }

    private fun file(documentId: String): File {
        val file = if (documentId == ROOT_ID) rootDir() else File(rootDir(), documentId.removePrefix("$ROOT_ID/"))
        if (!file.exists()) throw FileNotFoundException(documentId)
        return file
    }

    private fun id(file: File): String =
        if (file == rootDir()) ROOT_ID else "$ROOT_ID/${file.relativeTo(rootDir()).path}"

    private fun MatrixCursor.addFile(file: File) {
        var flags = Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME or
            Document.FLAG_SUPPORTS_MOVE or Document.FLAG_SUPPORTS_WRITE
        if (file.isDirectory) flags = flags or Document.FLAG_DIR_SUPPORTS_CREATE
        newRow()
            .add(Document.COLUMN_DOCUMENT_ID, id(file))
            .add(Document.COLUMN_DISPLAY_NAME, file.name)
            .add(Document.COLUMN_MIME_TYPE, if (file.isDirectory) Document.MIME_TYPE_DIR else "text/plain")
            .add(Document.COLUMN_SIZE, file.length())
            .add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            .add(Document.COLUMN_FLAGS, flags)
    }

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_FLAGS, Root.COLUMN_TITLE))

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        MatrixCursor(COLUMNS).apply { addFile(file(documentId)) }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor = MatrixCursor(COLUMNS).apply { file(parentDocumentId).listFiles()?.forEach { addFile(it) } }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean =
        documentId == parentDocumentId || documentId.startsWith("$parentDocumentId/")

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val target = File(file(parentDocumentId), displayName)
        if (mimeType == Document.MIME_TYPE_DIR) check(target.mkdir()) else check(target.createNewFile())
        return id(target)
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val source = file(documentId)
        val target = File(source.parentFile, displayName)
        check(!target.exists() && source.renameTo(target))
        return id(target)
    }

    override fun moveDocument(
        sourceDocumentId: String,
        sourceParentDocumentId: String,
        targetParentDocumentId: String,
    ): String {
        val source = file(sourceDocumentId)
        val target = File(file(targetParentDocumentId), source.name)
        check(!target.exists() && source.renameTo(target))
        return id(target)
    }

    override fun deleteDocument(documentId: String) {
        check(file(documentId).deleteRecursively())
    }

    companion object {
        const val ROOT_ID = "root"
        private val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )
    }
}
