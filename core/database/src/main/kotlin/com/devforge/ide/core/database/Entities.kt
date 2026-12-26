package com.devforge.ide.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A known project. Exactly one of [directoryName] (app storage) or [treeUri] with
 * [documentId] (user-picked folder) is set. Recent projects are ordered by [lastOpenedAt].
 */
@Entity(
    tableName = "projects",
    indices = [
        Index(value = ["directoryName"], unique = true),
        Index(value = ["treeUri", "documentId"], unique = true),
    ],
)
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val directoryName: String?,
    val treeUri: String?,
    val documentId: String?,
    val createdAt: Long,
    val lastOpenedAt: Long,
)

/** Open editor files per project, in tab order. Exactly one tab is active. */
@Entity(
    tableName = "editor_tabs",
    primaryKeys = ["projectId", "path"],
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class EditorTabEntity(
    val projectId: Long,
    val path: String,
    val position: Int,
    val isActive: Boolean,
)
