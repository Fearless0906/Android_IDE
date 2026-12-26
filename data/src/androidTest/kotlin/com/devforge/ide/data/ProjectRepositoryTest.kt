package com.devforge.ide.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.database.DevForgeDatabase
import com.devforge.ide.core.filesystem.FolderAccess
import com.devforge.ide.core.filesystem.ProjectStorageFactory
import com.devforge.ide.core.filesystem.TestDocumentsProvider
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.data.repository.DefaultEditorStateRepository
import com.devforge.ide.data.repository.DefaultProjectFilesRepository
import com.devforge.ide.data.repository.DefaultProjectRepository
import com.devforge.ide.domain.model.Draft
import com.devforge.ide.domain.model.ProjectLocation
import com.devforge.ide.domain.model.ProjectTemplate
import com.devforge.ide.domain.usecase.CreateProjectUseCase
import com.devforge.ide.domain.usecase.DeleteEntryUseCase
import com.devforge.ide.domain.usecase.MoveEntryUseCase
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Repositories against a real on-disk Room database, app storage and a DocumentsProvider.
 * Only the persisted-grant calls are faked: Android issues those through the system picker.
 */
@RunWith(AndroidJUnit4::class)
class ProjectRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val safRoot = File(context.filesDir, "saf-test-root")
    private val projectsDir = File(context.filesDir, "projects")

    private val access = object : FolderAccess {
        val granted = mutableSetOf<Uri>()

        override fun persist(treeUri: Uri) {
            granted += treeUri
        }

        override fun release(treeUri: Uri) {
            granted -= treeUri
        }

        override fun hasAccess(treeUri: Uri) = treeUri in granted

        override fun treeDocumentId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

        override fun displayName(treeUri: Uri, documentId: String): String = safRoot.name
    }

    private val treeUri = DocumentsContract.buildTreeDocumentUri(
        "${context.packageName}.documents",
        TestDocumentsProvider.ROOT_ID,
    ).toString()

    private lateinit var database: DevForgeDatabase
    private lateinit var projects: DefaultProjectRepository
    private lateinit var files: DefaultProjectFilesRepository
    private lateinit var editorState: DefaultEditorStateRepository

    @Before
    fun setUp() {
        clean()
        safRoot.mkdirs()
        start()
    }

    @After
    fun tearDown() {
        database.close()
        clean()
    }

    private fun clean() {
        context.deleteDatabase(DB)
        safRoot.deleteRecursively()
        projectsDir.deleteRecursively()
        File(context.filesDir, "drafts").deleteRecursively()
    }

    /** Builds the object graph the way a fresh process would. */
    private fun start() {
        database = Room.databaseBuilder(context, DevForgeDatabase::class.java, DB).build()
        val factory = ProjectStorageFactory(context)
        editorState = DefaultEditorStateRepository(context, database.editorTabs(), Dispatchers.IO)
        projects = DefaultProjectRepository(database.projects(), factory, access, editorState, Dispatchers.IO)
        files = DefaultProjectFilesRepository(database.projects(), factory, access, Dispatchers.IO)
    }

    private fun path(value: String) = RelativePath.parse(value)

    private suspend fun text(projectId: Long, file: String) =
        files.read(projectId, path(file), 10_000).decodeToString()

    @Test
    fun createsAWebProjectOnDisk() = runBlocking {
        val project = CreateProjectUseCase(projects, files)("site", ProjectTemplate.WEB)

        assertEquals(ProjectLocation.AppStorage("site"), project.location)
        assertTrue(File(projectsDir, "site/index.html").readText().contains("<title>site</title>"))
        assertEquals(
            listOf("index.html", "script.js", "styles.css"),
            files.list(project.id, RelativePath.ROOT).map { it.name },
        )
        assertThrows(FileOperationException.AlreadyExists::class.java) {
            runBlocking { projects.createInAppStorage("site") }
        }
        assertEquals(listOf("site"), projects.observeProjects().first().map { it.name })
    }

    @Test
    fun importsAFolderInPlaceAndKeepsItsFilesOnRemoval() = runBlocking {
        File(safRoot, "src").mkdirs()
        File(safRoot, "src/app.py").writeText("print('imported')")

        val project = projects.importDeviceFolder(treeUri)

        assertEquals("saf-test-root", project.name)
        assertEquals(listOf("src"), files.list(project.id, RelativePath.ROOT).map { it.name })
        assertEquals("print('imported')", text(project.id, "src/app.py"))
        files.write(project.id, path("src/app.py"), "print('edited')".toByteArray())
        assertEquals("print('edited')", File(safRoot, "src/app.py").readText())
        assertEquals(project.id, projects.importDeviceFolder(treeUri).id)

        assertThrows(FileOperationException.NotAllowed::class.java) {
            runBlocking { projects.remove(project.id, deleteFiles = true) }
        }
        projects.remove(project.id, deleteFiles = false)

        assertTrue(File(safRoot, "src/app.py").exists())
        assertTrue(access.granted.isEmpty())
        assertNull(projects.get(project.id))
    }

    @Test
    fun createsAProjectInsideADeviceFolder() = runBlocking {
        val project = CreateProjectUseCase(projects, files)("app", ProjectTemplate.WEB, treeUri)

        assertTrue(File(safRoot, "app/index.html").exists())
        assertEquals("app", project.name)
        assertTrue(projects.hasAccess(project))
    }

    @Test
    fun revokedFolderAccessIsReported() = runBlocking {
        val project = projects.importDeviceFolder(treeUri)
        access.granted.clear()

        assertFalse(projects.hasAccess(project))
        assertThrows(FileOperationException.AccessLost::class.java) {
            runBlocking { files.list(project.id, RelativePath.ROOT) }
        }
        projects.restoreAccess(project.id, treeUri)
        assertTrue(projects.hasAccess(project))
    }

    @Test
    fun deletingAnAppStorageProjectRemovesItsFiles() = runBlocking {
        val project = CreateProjectUseCase(projects, files)("gone", ProjectTemplate.WEB)

        projects.remove(project.id, deleteFiles = true)

        assertFalse(File(projectsDir, "gone").exists())
        assertTrue(projects.observeProjects().first().isEmpty())
    }

    @Test
    fun projectsOpenFileAndDraftsSurviveARestart() = runBlocking {
        val project = CreateProjectUseCase(projects, files)("keep", ProjectTemplate.WEB)
        editorState.setOpenTabs(project.id, listOf(path("index.html"), path("script.js")), path("script.js"))
        editorState.saveDraft(project.id, Draft(path("script.js"), "unsaved", false, "v1"))
        database.close()

        start()

        assertEquals(listOf("keep"), projects.observeProjects().first().map { it.name })
        assertEquals(listOf(path("index.html"), path("script.js")), editorState.openTabs(project.id))
        assertEquals(path("script.js"), editorState.activeFile(project.id))
        assertEquals("unsaved", editorState.draft(project.id, path("script.js"))?.text)
    }

    @Test
    fun editorStateFollowsRenamesAndDeletes() = runBlocking {
        val project = CreateProjectUseCase(projects, files)("moves", ProjectTemplate.EMPTY)
        files.createDirectory(project.id, path("a"))
        files.createFile(project.id, path("a/x.txt"))
        editorState.setOpenTabs(project.id, listOf(path("a/x.txt")), path("a/x.txt"))
        editorState.saveDraft(project.id, Draft(path("a/x.txt"), "draft", false, "v1"))

        MoveEntryUseCase(files, editorState)(project.id, path("a"), path("b"))

        assertEquals(path("b/x.txt"), editorState.activeFile(project.id))
        assertEquals(listOf(path("b/x.txt")), editorState.openTabs(project.id))
        assertEquals("draft", editorState.draft(project.id, path("b/x.txt"))?.text)
        assertNull(editorState.draft(project.id, path("a/x.txt")))

        DeleteEntryUseCase(files, editorState)(project.id, path("b"))

        assertNull(editorState.activeFile(project.id))
        assertTrue(editorState.openTabs(project.id).isEmpty())
        assertNull(editorState.draft(project.id, path("b/x.txt")))
    }

    private companion object {
        const val DB = "repository-test.db"
    }
}
