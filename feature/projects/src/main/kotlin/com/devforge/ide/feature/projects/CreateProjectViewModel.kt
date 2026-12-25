package com.devforge.ide.feature.projects

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devforge.ide.core.security.FileNames
import com.devforge.ide.domain.model.ProjectTemplate
import com.devforge.ide.domain.usecase.CreateProjectUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateProjectState(
    val name: String = "",
    val template: ProjectTemplate = ProjectTemplate.WEB,
    val useDeviceFolder: Boolean = false,
    val parentTreeUri: String? = null,
    val creating: Boolean = false,
    val error: String? = null,
) {
    val nameProblem: String? get() = if (name.isEmpty()) null else FileNames.problem(name.trim())

    val canCreate: Boolean
        get() = !creating && FileNames.problem(name.trim()) == null &&
            (!useDeviceFolder || parentTreeUri != null)
}

@HiltViewModel
class CreateProjectViewModel @Inject constructor(
    private val createProject: CreateProjectUseCase,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val mutableState = MutableStateFlow(
        CreateProjectState(
            name = savedState["name"] ?: "",
            template = savedState.get<String>("template")?.let(ProjectTemplate::valueOf) ?: ProjectTemplate.WEB,
            useDeviceFolder = savedState["useDeviceFolder"] ?: false,
            parentTreeUri = savedState["parentTreeUri"],
        ),
    )
    val state = mutableState.asStateFlow()

    private val created = Channel<Long>(Channel.BUFFERED)
    val createdProject = created.receiveAsFlow()

    fun setName(name: String) {
        if (name != state.value.name) edit { copy(name = name, error = null) }
    }

    fun setTemplate(template: ProjectTemplate) = edit { copy(template = template) }

    fun setUseDeviceFolder(use: Boolean) = edit { copy(useDeviceFolder = use, error = null) }

    fun setParentFolder(treeUri: String) = edit { copy(parentTreeUri = treeUri, error = null) }

    fun create() {
        val current = state.value
        if (!current.canCreate) return
        mutableState.update { it.copy(creating = true, error = null) }
        viewModelScope.launch {
            try {
                val parent = current.parentTreeUri.takeIf { current.useDeviceFolder }
                created.send(createProject(current.name, current.template, parent).id)
            } catch (e: Exception) {
                mutableState.update { it.copy(creating = false, error = e.message ?: "Couldn't create the project.") }
            }
        }
    }

    private fun edit(change: CreateProjectState.() -> CreateProjectState) {
        mutableState.update(change)
        val value = state.value
        savedState["name"] = value.name
        savedState["template"] = value.template.name
        savedState["useDeviceFolder"] = value.useDeviceFolder
        savedState["parentTreeUri"] = value.parentTreeUri
    }
}
