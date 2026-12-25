package com.devforge.ide.navigation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.devforge.ide.BuildConfig
import com.devforge.ide.feature.dashboard.DashboardScreen
import com.devforge.ide.feature.editor.EditorViewModel
import com.devforge.ide.feature.editor.WorkspaceScreen
import com.devforge.ide.feature.explorer.ExplorerEvent
import com.devforge.ide.feature.explorer.ExplorerPanel
import com.devforge.ide.feature.explorer.ExplorerViewModel
import com.devforge.ide.feature.projects.CreateProjectScreen
import com.devforge.ide.feature.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
private object Dashboard

@Serializable
private object CreateProject

/** [projectId] is read by the editor and explorer view models from their SavedStateHandle. */
@Serializable
private data class Workspace(val projectId: Long)

@Serializable
private object Settings

@Composable
fun DevForgeNavHost(darkTheme: Boolean) {
    val nav = rememberNavController()
    Surface(color = MaterialTheme.colorScheme.background) {
        NavHost(nav, startDestination = Dashboard) {
            composable<Dashboard> {
                DashboardScreen(
                    onNewProject = dropUnlessResumed { nav.navigate(CreateProject) },
                    onOpenProject = { nav.openWorkspace(it) },
                    onSettings = dropUnlessResumed { nav.navigate(Settings) },
                )
            }
            composable<CreateProject> {
                CreateProjectScreen(
                    onBack = { nav.popBackStack() },
                    onCreated = { nav.openWorkspace(it) },
                )
            }
            composable<Workspace> {
                WorkspaceRoute(
                    darkTheme = darkTheme,
                    onClose = { nav.popBackStack(Dashboard, inclusive = false) },
                    onSettings = { nav.navigate(Settings) },
                )
            }
            composable<Settings> {
                SettingsScreen(versionName = BuildConfig.VERSION_NAME, onBack = { nav.popBackStack() })
            }
        }
    }
}

private fun NavController.openWorkspace(projectId: Long) = navigate(Workspace(projectId)) {
    popUpTo(Dashboard)
    launchSingleTop = true
}

@Composable
private fun WorkspaceRoute(darkTheme: Boolean, onClose: () -> Unit, onSettings: () -> Unit) {
    val editor: EditorViewModel = hiltViewModel()
    val explorer: ExplorerViewModel = hiltViewModel()
    LaunchedEffect(explorer, editor) {
        explorer.events.collect { event ->
            when (event) {
                is ExplorerEvent.OpenFile -> editor.open(event.path)
                is ExplorerEvent.Moved -> editor.onMoved(event.from, event.to)
                is ExplorerEvent.Deleted -> editor.onDeleted(event.path)
            }
        }
    }
    WorkspaceScreen(
        viewModel = editor,
        darkTheme = darkTheme,
        onClose = onClose,
        onSettings = onSettings,
        onAccessRestored = explorer::refresh,
        explorer = { selected -> ExplorerPanel(selected, viewModel = explorer) },
    )
}
