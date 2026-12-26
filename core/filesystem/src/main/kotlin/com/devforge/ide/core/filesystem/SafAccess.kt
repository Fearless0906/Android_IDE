package com.devforge.ide.core.filesystem

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.devforge.ide.core.common.FileOperationException
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/** Persisted Storage Access Framework grants for folders the user picked. */
interface FolderAccess {
    fun persist(treeUri: Uri)

    fun release(treeUri: Uri)

    fun hasAccess(treeUri: Uri): Boolean

    fun treeDocumentId(treeUri: Uri): String

    fun displayName(treeUri: Uri, documentId: String): String?
}

@Singleton
class SafAccess @Inject constructor(@param:ApplicationContext private val context: Context) : FolderAccess {

    private val resolver get() = context.contentResolver

    override fun persist(treeUri: Uri) {
        try {
            resolver.takePersistableUriPermission(treeUri, FLAGS)
        } catch (e: SecurityException) {
            throw FileOperationException.Failed("Android didn't grant lasting access to that folder.", e)
        }
    }

    override fun release(treeUri: Uri) {
        runCatching { resolver.releasePersistableUriPermission(treeUri, FLAGS) }
    }

    override fun hasAccess(treeUri: Uri): Boolean = resolver.persistedUriPermissions.any {
        it.uri == treeUri && it.isReadPermission && it.isWritePermission
    }

    override fun treeDocumentId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

    override fun displayName(treeUri: Uri, documentId: String): String? = runCatching {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    private companion object {
        const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface FolderAccessModule {
    @Binds
    fun folderAccess(impl: SafAccess): FolderAccess
}
