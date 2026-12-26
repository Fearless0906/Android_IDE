package com.devforge.ide.core.filesystem

import android.content.Context
import android.net.Uri
import com.devforge.ide.core.security.RelativePath
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProjectStorageFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    /** Parent of every project kept in app-private storage. */
    val appProjectsDir: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun appProjects(): ProjectStorage = LocalProjectStorage(appProjectsDir)

    fun appProject(directoryName: String): ProjectStorage {
        val path = RelativePath.ROOT.child(directoryName)
        return LocalProjectStorage(File(appProjectsDir, path.name))
    }

    fun deviceFolder(treeUri: Uri, documentId: String): ProjectStorage = SafProjectStorage(
        resolver = context.contentResolver,
        treeUri = treeUri,
        rootDocumentId = documentId,
        backupDir = File(context.filesDir, "backups"),
    )
}
