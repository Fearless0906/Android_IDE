package com.devforge.ide.domain.usecase

import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.repository.EditorStateRepository
import com.devforge.ide.domain.repository.ProjectFilesRepository
import javax.inject.Inject

/** Renames or moves an entry and keeps editor state pointing at it. */
class MoveEntryUseCase @Inject constructor(
    private val files: ProjectFilesRepository,
    private val editorState: EditorStateRepository,
) {
    suspend operator fun invoke(projectId: Long, source: RelativePath, destination: RelativePath) {
        if (source == destination) return
        files.move(projectId, source, destination)
        editorState.onMoved(projectId, source, destination)
    }
}

class CopyEntryUseCase @Inject constructor(private val files: ProjectFilesRepository) {
    /** Copies into [directory], picking a "name copy" variant rather than overwriting. */
    suspend operator fun invoke(projectId: Long, source: RelativePath, directory: RelativePath): RelativePath {
        val destination = directory.child(files.freeName(projectId, directory, source.name))
        files.copy(projectId, source, destination)
        return destination
    }
}

class DeleteEntryUseCase @Inject constructor(
    private val files: ProjectFilesRepository,
    private val editorState: EditorStateRepository,
) {
    suspend operator fun invoke(projectId: Long, path: RelativePath) {
        files.delete(projectId, path)
        editorState.onDeleted(projectId, path)
    }
}
