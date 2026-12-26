package com.devforge.ide.domain.usecase

import com.devforge.ide.core.security.FileNames
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.Project
import com.devforge.ide.domain.model.ProjectTemplate
import com.devforge.ide.domain.repository.ProjectFilesRepository
import com.devforge.ide.domain.repository.ProjectRepository
import javax.inject.Inject

class CreateProjectUseCase @Inject constructor(
    private val projects: ProjectRepository,
    private val files: ProjectFilesRepository,
) {
    /** Creates in app storage, or in a new folder inside [parentTreeUri] when given. */
    suspend operator fun invoke(
        name: String,
        template: ProjectTemplate,
        parentTreeUri: String? = null,
    ): Project {
        val trimmed = FileNames.requireValid(name.trim())
        val project = if (parentTreeUri == null) {
            projects.createInAppStorage(trimmed)
        } else {
            projects.createInDeviceFolder(trimmed, parentTreeUri)
        }
        try {
            ProjectTemplates.files(template, trimmed).forEach { (path, content) ->
                val file = RelativePath.parse(path)
                files.createFile(project.id, file)
                files.write(project.id, file, content.toByteArray())
            }
        } catch (e: Exception) {
            // The folder was just created by us, so removing it can't touch user files.
            runCatching { projects.remove(project.id, deleteFiles = true) }
            throw e
        }
        return project
    }
}
