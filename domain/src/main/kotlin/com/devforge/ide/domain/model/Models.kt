package com.devforge.ide.domain.model

import com.devforge.ide.core.security.RelativePath

enum class ThemeMode { DARK, LIGHT, SYSTEM }

sealed interface ProjectLocation {
    /** A directory under the app's private project folder. */
    data class AppStorage(val directoryName: String) : ProjectLocation

    /** A folder the user granted through the Storage Access Framework. */
    data class DeviceFolder(val treeUri: String, val documentId: String) : ProjectLocation
}

data class Project(
    val id: Long,
    val name: String,
    val location: ProjectLocation,
    val createdAt: Long,
    val lastOpenedAt: Long,
)

enum class ProjectTemplate { EMPTY, WEB }

data class FileNode(
    val path: RelativePath,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
) {
    val name: String get() = path.name
}

/** A text file as loaded from disk. [version] identifies the bytes it was read from. */
data class TextDocument(
    val path: RelativePath,
    val text: String,
    val hasBom: Boolean,
    val version: String,
)

/** Unsaved editor content, kept so it survives process death or a failed save. */
data class Draft(
    val path: RelativePath,
    val text: String,
    val hasBom: Boolean,
    val baseVersion: String,
)
