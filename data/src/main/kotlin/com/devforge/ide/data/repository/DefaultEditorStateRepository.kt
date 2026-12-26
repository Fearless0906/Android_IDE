package com.devforge.ide.data.repository

import android.content.Context
import com.devforge.ide.core.common.IoDispatcher
import com.devforge.ide.core.database.EditorTabDao
import com.devforge.ide.core.database.EditorTabEntity
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.Draft
import com.devforge.ide.domain.repository.EditorStateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Open tabs live in the database; drafts are files under filesDir/drafts so large
 * buffers stay out of SQLite.
 */
@Singleton
class DefaultEditorStateRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val tabs: EditorTabDao,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : EditorStateRepository {

    @Serializable
    private data class StoredDraft(
        val path: String,
        val text: String,
        val hasBom: Boolean,
        val baseVersion: String,
    )

    private val draftsDir = File(context.filesDir, "drafts")

    // Draft writes come from debounced editor events that can overlap.
    private val lock = Mutex()

    override suspend fun openTabs(projectId: Long): List<RelativePath> =
        tabs.tabs(projectId).map { RelativePath.parse(it.path) }

    override suspend fun activeFile(projectId: Long): RelativePath? =
        tabs.activePath(projectId)?.let(RelativePath::parse)

    override suspend fun setOpenTabs(projectId: Long, paths: List<RelativePath>, active: RelativePath?) {
        val unique = paths.distinct()
        val current = active?.takeIf { it in unique } ?: unique.firstOrNull()
        tabs.replace(
            projectId,
            unique.mapIndexed { index, path ->
                EditorTabEntity(projectId, path.toString(), position = index, isActive = path == current)
            },
        )
    }

    override suspend fun draft(projectId: Long, path: RelativePath): Draft? = locked {
        read(draftFile(projectId, path))?.let {
            Draft(path, it.text, it.hasBom, it.baseVersion)
        }
    }

    override suspend fun saveDraft(projectId: Long, draft: Draft) = locked {
        write(
            projectId,
            StoredDraft(draft.path.toString(), draft.text, draft.hasBom, draft.baseVersion),
        )
    }

    override suspend fun clearDraft(projectId: Long, path: RelativePath): Unit = locked {
        draftFile(projectId, path).delete()
    }

    override suspend fun onMoved(projectId: Long, from: RelativePath, to: RelativePath) {
        val stored = tabs.tabs(projectId)
        if (stored.any { RelativePath.parse(it.path).isSameOrInside(from) }) {
            val rewritten = stored.map { tab ->
                val path = RelativePath.parse(tab.path)
                val next = if (path.isSameOrInside(from)) path.rebase(from, to) else path
                tab.copy(path = next.toString())
            }
            // Two tabs cannot share a path; keep the first occurrence after the rewrite.
            val unique = rewritten.distinctBy { it.path }.mapIndexed { index, tab -> tab.copy(position = index) }
            val active = unique.firstOrNull { it.isActive }?.path ?: unique.firstOrNull()?.path
            tabs.replace(
                projectId,
                unique.map { it.copy(isActive = it.path == active) },
            )
        }
        locked {
            draftsInside(projectId, from).forEach { (file, storedDraft) ->
                val moved = RelativePath.parse(storedDraft.path).rebase(from, to)
                write(projectId, storedDraft.copy(path = moved.toString()))
                file.delete()
            }
        }
    }

    override suspend fun onDeleted(projectId: Long, path: RelativePath) {
        val remaining = tabs.tabs(projectId).filterNot { RelativePath.parse(it.path).isSameOrInside(path) }
        if (remaining.size != tabs.tabs(projectId).size) {
            val active = remaining.firstOrNull { it.isActive }?.path ?: remaining.firstOrNull()?.path
            tabs.replace(
                projectId,
                remaining.mapIndexed { index, tab ->
                    tab.copy(position = index, isActive = tab.path == active)
                },
            )
        }
        locked { draftsInside(projectId, path).forEach { (file, _) -> file.delete() } }
    }

    override suspend fun clearProject(projectId: Long) {
        tabs.clear(projectId)
        locked { projectDir(projectId).deleteRecursively() }
    }

    private suspend fun <T> locked(block: () -> T): T =
        withContext(io) { lock.withLock { block() } }

    private fun projectDir(projectId: Long) = File(draftsDir, projectId.toString())

    private fun draftFile(projectId: Long, path: RelativePath): File {
        val key = MessageDigest.getInstance("SHA-256")
            .digest(path.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(projectDir(projectId), "$key.json")
    }

    private fun draftsInside(projectId: Long, path: RelativePath): List<Pair<File, StoredDraft>> =
        projectDir(projectId).listFiles().orEmpty().mapNotNull { file ->
            val stored = read(file) ?: return@mapNotNull null
            (file to stored).takeIf { RelativePath.parse(stored.path).isSameOrInside(path) }
        }

    private fun read(file: File): StoredDraft? = if (file.isFile) {
        runCatching { Json.decodeFromString<StoredDraft>(file.readText()) }.getOrNull()
    } else {
        null
    }

    private fun write(projectId: Long, draft: StoredDraft) {
        val target = draftFile(projectId, RelativePath.parse(draft.path))
        target.parentFile!!.mkdirs()
        val temp = File(target.path + ".tmp")
        FileOutputStream(temp).use {
            it.write(Json.encodeToString(draft).toByteArray())
            it.fd.sync()
        }
        check(temp.renameTo(target)) { "Couldn't store the draft" }
    }
}
