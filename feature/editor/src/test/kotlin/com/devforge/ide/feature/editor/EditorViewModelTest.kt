package com.devforge.ide.feature.editor

import androidx.lifecycle.SavedStateHandle
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.testing.FakeEditorState
import com.devforge.ide.domain.testing.FakeProjectFiles
import com.devforge.ide.domain.testing.FakeProjects
import com.devforge.ide.domain.usecase.OpenDocumentUseCase
import com.devforge.ide.domain.usecase.SaveDocumentUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val files = FakeProjectFiles()
    private val editorState = FakeEditorState()
    private val projects = FakeProjects().apply { add("demo") }
    private val main = RelativePath.parse("main.py")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        files.put("main.py", "print(1)\n")
        files.put("other.py", "other")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(projectId: Long = 1) = EditorViewModel(
        SavedStateHandle(mapOf("projectId" to projectId)),
        projects,
        files,
        editorState,
        OpenDocumentUseCase(files),
        SaveDocumentUseCase(files),
        CoroutineScope(dispatcher),
    )

    /** Opens [path] and reports back the way the editor page does. */
    private fun EditorViewModel.openInEditor(path: RelativePath): Int {
        open(path)
        val command = openCommand() as EditorCommand.Open
        onMessage(EditorMessage.Opened(command.doc, command.text, "python"))
        return command.doc
    }

    private fun EditorViewModel.type(doc: Int, text: String) =
        onMessage(EditorMessage.Changed(doc, text, canUndo = true, canRedo = false))

    @Test
    fun `editing marks the file unsaved and keeps a draft`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        assertFalse(viewModel.state.value.dirty)

        viewModel.type(doc, "print(2)\n")

        assertTrue(viewModel.state.value.dirty)
        assertTrue(viewModel.state.value.canUndo)
        assertEquals("print(2)\n", editorState.drafts[main]!!.text)
        assertEquals("print(1)\n", files.text("main.py"))
    }

    @Test
    fun `saving writes the file and clears the draft`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.type(doc, "print(2)\n")

        viewModel.onMessage(EditorMessage.Save(doc, "print(2)\n"))

        assertEquals("print(2)\n", files.text("main.py"))
        assertFalse(viewModel.state.value.dirty)
        assertNull(editorState.drafts[main])
        assertEquals("Saved main.py", viewModel.state.value.message)
    }

    @Test
    fun `a failed save keeps the draft`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        files.failWrites = true

        viewModel.onMessage(EditorMessage.Save(doc, "lost?"))

        assertTrue(viewModel.state.value.dirty)
        assertEquals("lost?", editorState.drafts[main]!!.text)
    }

    @Test
    fun `saving over an outside change asks first`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        files.put("main.py", "from another app")

        viewModel.onMessage(EditorMessage.Save(doc, "mine"))

        assertTrue(viewModel.state.value.conflict)
        assertEquals("from another app", files.text("main.py"))
        viewModel.overwrite()
        assertEquals("mine", files.text("main.py"))
        assertFalse(viewModel.state.value.dirty)
    }

    @Test
    fun `reloading discards the draft, including a late change`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.type(doc, "mine")
        files.put("main.py", "theirs")

        viewModel.reload()
        viewModel.type(doc, "mine, still in the debounce window")

        assertEquals("theirs", (viewModel.openCommand() as EditorCommand.Open).text)
        assertNull(editorState.drafts[main])
    }

    @Test
    fun `unsaved changes come back after the process dies`() {
        viewModel().run { type(openInEditor(main), "unsaved work") }

        val restarted = viewModel()

        val command = restarted.openCommand() as EditorCommand.Open
        assertEquals("unsaved work", command.text)
        restarted.onMessage(EditorMessage.Opened(command.doc, command.text, "python"))
        assertTrue(restarted.state.value.dirty)
        assertEquals("print(1)\n", files.text("main.py"))
    }

    @Test
    fun `normalised line endings are not unsaved changes`() {
        files.put("main.py", "a\r\nb\n")
        val viewModel = viewModel()
        viewModel.open(main)
        val doc = (viewModel.openCommand() as EditorCommand.Open).doc

        viewModel.onMessage(EditorMessage.Opened(doc, "a\r\nb\r\n", "python"))

        assertFalse(viewModel.state.value.dirty)
        assertNull(editorState.drafts[main])
    }

    @Test
    fun `a change arriving after switching files is kept for the old file`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.openInEditor(RelativePath.parse("other.py"))

        viewModel.type(doc, "typed just before switching")

        assertEquals("typed just before switching", editorState.drafts[main]!!.text)
        assertFalse(viewModel.state.value.dirty)
    }

    @Test
    fun `deleting the open file closes it without leaving a draft`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.type(doc, "edit")

        viewModel.onDeleted(main)
        viewModel.type(doc, "late edit")

        assertNull(viewModel.state.value.path)
        assertNull(editorState.drafts[main])
        assertEquals(EditorCommand.Close, viewModel.openCommand())
    }

    @Test
    fun `renaming the open file moves its draft`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.type(doc, "edit")
        val renamed = RelativePath.parse("app.py")

        viewModel.onMoved(main, renamed)

        assertEquals(renamed, viewModel.state.value.path)
        assertEquals("edit", editorState.drafts[renamed]!!.text)
        assertNull(editorState.drafts[main])
    }

    @Test
    fun `a binary file doesn't replace the open one`() {
        files.entries[RelativePath.parse("logo.png")] = byteArrayOf(0, 1, 2)
        val viewModel = viewModel()
        viewModel.openInEditor(main)

        viewModel.open(RelativePath.parse("logo.png"))

        assertEquals(main, viewModel.state.value.path)
        assertTrue(viewModel.state.value.message!!.contains("not a UTF-8 text file"))
    }

    @Test
    fun `revoked folder access is surfaced until it is restored`() {
        projects.addFolder("content://tree/docs")
        projects.accessGranted = false
        val viewModel = viewModel(projectId = 2)

        assertEquals("content://tree/docs", viewModel.state.value.lostFolderUri)
        viewModel.restoreAccess("content://tree/docs") {}
        assertNull(viewModel.state.value.lostFolderUri)
    }
}
