package com.devforge.ide.feature.editor

import androidx.lifecycle.SavedStateHandle
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.testing.FakeEditorState
import com.devforge.ide.domain.testing.FakeProjectFiles
import com.devforge.ide.domain.testing.FakeProjects
import com.devforge.ide.domain.testing.FakeSettings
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
    private val settings = FakeSettings()
    private val projects = FakeProjects().apply { add("demo") }
    private val main = RelativePath.parse("main.py")
    private val other = RelativePath.parse("other.py")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        files.put("main.py", "print(1)\n")
        files.put("other.py", "other")
        files.put("index.html", "<h1>Hi</h1>")
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(projectId: Long = 1) = EditorViewModel(
        SavedStateHandle(mapOf("projectId" to projectId)),
        projects,
        files,
        editorState,
        settings,
        OpenDocumentUseCase(files),
        SaveDocumentUseCase(files),
        CoroutineScope(dispatcher),
    )

    private fun EditorViewModel.activeDoc(): EditorCommand.Sync.Document {
        val sync = openCommand() as EditorCommand.Sync
        return sync.documents.single()
    }

    /** Opens [path] and reports back the way the editor page does. */
    private fun EditorViewModel.openInEditor(path: RelativePath): Int {
        open(path)
        val document = activeDoc()
        onMessage(EditorMessage.Opened(document.doc, document.text, languageOf(path.name)))
        return document.doc
    }

    private fun languageOf(name: String) = when {
        name.endsWith(".py") -> "python"
        name.endsWith(".html") -> "html"
        else -> "plaintext"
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

        assertEquals("theirs", viewModel.activeDoc().text)
        assertNull(editorState.drafts[main])
    }

    @Test
    fun `unsaved changes come back after the process dies`() {
        viewModel().run { type(openInEditor(main), "unsaved work") }

        val restarted = viewModel()

        val document = restarted.activeDoc()
        assertEquals("unsaved work", document.text)
        restarted.onMessage(EditorMessage.Opened(document.doc, document.text, "python"))
        assertTrue(restarted.state.value.dirty)
        assertEquals("print(1)\n", files.text("main.py"))
    }

    @Test
    fun `normalised line endings are not unsaved changes`() {
        files.put("main.py", "a\r\nb\n")
        val viewModel = viewModel()
        viewModel.open(main)
        val doc = viewModel.activeDoc().doc

        viewModel.onMessage(EditorMessage.Opened(doc, "a\r\nb\r\n", "python"))

        assertFalse(viewModel.state.value.dirty)
        assertNull(editorState.drafts[main])
    }

    @Test
    fun `opening a second file keeps the first tab and its draft`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.type(doc, "typed just before switching")
        viewModel.openInEditor(other)

        assertEquals(listOf(main, other), viewModel.state.value.tabs.map { it.path })
        assertEquals(other, viewModel.state.value.path)
        assertEquals("typed just before switching", editorState.drafts[main]!!.text)
        assertFalse(viewModel.state.value.dirty)
        assertEquals(listOf(main, other), editorState.tabs)
    }

    @Test
    fun `switching back to an open tab restores that buffer`() {
        val viewModel = viewModel()
        val first = viewModel.openInEditor(main)
        viewModel.type(first, "print(2)\n")
        viewModel.openInEditor(other)

        viewModel.activate(main)

        assertEquals(main, viewModel.state.value.path)
        assertEquals("print(2)\n", viewModel.activeDoc().text)
        assertTrue(viewModel.state.value.dirty)
        assertEquals(2, viewModel.syncCommand().documents.size)
    }

    @Test
    fun `closing a clean tab leaves the other file open`() {
        val viewModel = viewModel()
        viewModel.openInEditor(main)
        viewModel.openInEditor(other)

        viewModel.requestClose(other)

        assertEquals(listOf(main), viewModel.state.value.tabs.map { it.path })
        assertEquals(main, viewModel.state.value.path)
        assertNull(viewModel.state.value.pendingClose)
    }

    @Test
    fun `closing a dirty tab asks first and can discard`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.type(doc, "edit")

        viewModel.requestClose(main)
        assertEquals(main, viewModel.state.value.pendingClose)

        viewModel.confirmClose(save = false)

        assertTrue(viewModel.state.value.tabs.isEmpty())
        assertNull(viewModel.state.value.path)
        assertNull(editorState.drafts[main])
        assertEquals("print(1)\n", files.text("main.py"))
    }

    @Test
    fun `save all writes every dirty tab`() {
        val viewModel = viewModel()
        val first = viewModel.openInEditor(main)
        viewModel.type(first, "print(9)\n")
        val second = viewModel.openInEditor(other)
        viewModel.type(second, "changed")

        viewModel.saveAll()

        assertEquals("print(9)\n", files.text("main.py"))
        assertEquals("changed", files.text("other.py"))
        assertFalse(viewModel.state.value.tabs.any { it.dirty })
    }

    @Test
    fun `open tabs come back after the process dies`() {
        viewModel().run {
            openInEditor(main)
            openInEditor(other)
        }

        val restarted = viewModel()

        assertEquals(listOf(main, other), restarted.state.value.tabs.map { it.path })
        assertEquals(other, restarted.state.value.path)
        assertEquals(2, restarted.syncCommand().documents.size)
    }

    @Test
    fun `a change arriving after switching files is kept for the old file`() {
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.openInEditor(other)

        viewModel.type(doc, "typed just before switching")

        assertEquals("typed just before switching", editorState.drafts[main]!!.text)
        assertFalse(viewModel.state.value.dirty)
        assertTrue(viewModel.state.value.tabs.first { it.path == main }.dirty)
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
        assertTrue(viewModel.syncCommand().documents.isEmpty())
    }

    @Test
    fun `deleting one open file leaves the other tab`() {
        val viewModel = viewModel()
        viewModel.openInEditor(main)
        viewModel.openInEditor(other)

        viewModel.onDeleted(other)

        assertEquals(listOf(main), viewModel.state.value.tabs.map { it.path })
        assertEquals(main, viewModel.state.value.path)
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
        assertEquals(listOf(renamed), viewModel.state.value.tabs.map { it.path })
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
    fun `auto-save writes after edits when the setting is on`() {
        settings.let {
            kotlinx.coroutines.runBlocking { it.setEditorSettings(EditorSettings(autoSave = true)) }
        }
        val viewModel = viewModel()
        val doc = viewModel.openInEditor(main)
        viewModel.type(doc, "print(3)\n")
        dispatcher.scheduler.advanceTimeBy(1_000)
        dispatcher.scheduler.runCurrent()

        assertEquals("print(3)\n", files.text("main.py"))
        assertFalse(viewModel.state.value.dirty)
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
