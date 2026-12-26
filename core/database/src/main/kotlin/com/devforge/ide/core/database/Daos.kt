package com.devforge.ide.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY lastOpenedAt DESC, id DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: Long): ProjectEntity?

    @Query("SELECT * FROM projects WHERE treeUri = :treeUri AND documentId = :documentId")
    suspend fun findByFolder(treeUri: String, documentId: String): ProjectEntity?

    @Query("SELECT COUNT(*) FROM projects WHERE treeUri = :treeUri")
    suspend fun countUsingTree(treeUri: String): Int

    @Insert
    suspend fun insert(project: ProjectEntity): Long

    @Query("UPDATE projects SET lastOpenedAt = :time WHERE id = :id")
    suspend fun setLastOpened(id: Long, time: Long)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface EditorTabDao {
    @Query("SELECT * FROM editor_tabs WHERE projectId = :projectId ORDER BY position")
    suspend fun tabs(projectId: Long): List<EditorTabEntity>

    @Query("SELECT path FROM editor_tabs WHERE projectId = :projectId AND isActive = 1 LIMIT 1")
    suspend fun activePath(projectId: Long): String?

    @Query("DELETE FROM editor_tabs WHERE projectId = :projectId")
    suspend fun clear(projectId: Long)

    @Insert
    suspend fun insert(tab: EditorTabEntity)

    @Transaction
    suspend fun replace(projectId: Long, tabs: List<EditorTabEntity>) {
        clear(projectId)
        tabs.forEach { insert(it) }
    }
}
