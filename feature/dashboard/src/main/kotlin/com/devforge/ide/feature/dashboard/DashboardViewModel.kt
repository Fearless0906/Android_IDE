package com.devforge.ide.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devforge.ide.domain.model.Project
import com.devforge.ide.domain.model.ProjectLocation
import com.devforge.ide.domain.repository.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardState(
    /** Null while the database is loading. */
    val projects: List<Project>? = null,
    val importing: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repository: ProjectRepository,
) : ViewModel() {

    private val importing = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    val state = combine(repository.observeProjects(), importing, message) { projects, busy, text ->
        DashboardState(projects, busy, text)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    private val opened = Channel<Long>(Channel.BUFFERED)

    /** Emits the id of a project the user just imported. */
    val openProject = opened.receiveAsFlow()

    fun importFolder(treeUri: String) {
        if (importing.value) return
        importing.value = true
        viewModelScope.launch {
            try {
                opened.send(repository.importDeviceFolder(treeUri).id)
            } catch (e: Exception) {
                message.value = e.message ?: "Couldn't import that folder."
            } finally {
                importing.value = false
            }
        }
    }

    /** Deletes app-storage projects with their files; device folders are only forgotten. */
    fun remove(project: Project) {
        viewModelScope.launch {
            try {
                repository.remove(project.id, deleteFiles = project.location is ProjectLocation.AppStorage)
            } catch (e: Exception) {
                message.value = e.message ?: "Couldn't remove the project."
            }
        }
    }

    fun messageShown() = message.update { null }
}
