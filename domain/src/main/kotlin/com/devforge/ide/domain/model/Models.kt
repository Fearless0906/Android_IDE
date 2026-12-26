package com.devforge.ide.domain.model

import com.devforge.ide.core.security.RelativePath

enum class ThemeMode { DARK, LIGHT, SYSTEM }

enum class MinimapMode { AUTO, ON, OFF }

/** Editor appearance and behaviour. Values are clamped by [normalized]. */
data class EditorSettings(
    val fontSize: Int = 14,
    val wordWrap: Boolean = true,
    val minimap: MinimapMode = MinimapMode.AUTO,
    val tabSize: Int = 4,
    val insertSpaces: Boolean = true,
    val autoSave: Boolean = false,
    val lineNumbers: Boolean = true,
) {
    fun normalized() = copy(
        fontSize = fontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
        tabSize = if (tabSize in TAB_SIZES) tabSize else 4,
    )

    companion object {
        const val MIN_FONT_SIZE = 10
        const val MAX_FONT_SIZE = 28
        val TAB_SIZES = listOf(2, 4, 8)
    }
}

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
