package com.devforge.ide.domain.usecase

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.Draft
import com.devforge.ide.domain.model.ProjectTemplate
import com.devforge.ide.domain.testing.FakeEditorState
import com.devforge.ide.domain.testing.FakeProjectFiles
import com.devforge.ide.domain.testing.FakeProjects
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UseCaseTest {
    private val files = FakeProjectFiles()
    private val projects = FakeProjects()
    private val editorState = FakeEditorState()
    private val open = OpenDocumentUseCase(files)
    private val save = SaveDocumentUseCase(files)
    private val file = RelativePath.parse("a.txt")

    private fun version(text: String) = TextFiles.version(text.toByteArray())

    @Test
    fun `opening strips the BOM and saving restores it`() = runTest {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "héllo".toByteArray()
        files.entries[file] = bytes

        val document = open(1, file)

        assertEquals("héllo", document.text)
        assertTrue(document.hasBom)
        save(1, file, document.text, document.hasBom, document.version)
        assertArrayEquals(bytes, files.entries[file])
    }

    @Test
    fun `binary and non UTF-8 files are refused`() {
        files.entries[file] = byteArrayOf(1, 0, 2)
        assertThrows(FileOperationException.NotText::class.java) { runBlocking { open(1, file) } }
        files.entries[file] = byteArrayOf(0x63, 0x61, 0xE9.toByte())
        assertThrows(FileOperationException.NotText::class.java) { runBlocking { open(1, file) } }
    }

    @Test
    fun `oversized files are refused`() {
        files.entries[file] = ByteArray(TextFiles.MAX_EDITABLE_BYTES.toInt() + 1) { 'a'.code.toByte() }
        assertThrows(FileOperationException.TooLarge::class.java) { runBlocking { open(1, file) } }
    }

    @Test
    fun `save writes only when the file is unchanged`() = runTest {
        files.put("a.txt", "one")

        assertEquals(SaveResult.Saved(version("two")), save(1, file, "two", false, version("one")))
        files.put("a.txt", "changed elsewhere")
        assertEquals(SaveResult.ChangedOnDisk, save(1, file, "three", false, version("two")))
        assertEquals("changed elsewhere", files.text("a.txt"))

        save(1, file, "three", false, expectedVersion = null)
        assertEquals("three", files.text("a.txt"))
    }

    @Test
    fun `saving a deleted file asks first, then recreates it`() = runTest {
        assertEquals(SaveResult.ChangedOnDisk, save(1, file, "x", false, version("x")))
        assertNull(files.text("a.txt"))

        save(1, file, "x", false, expectedVersion = null)
        assertEquals("x", files.text("a.txt"))
    }

    @Test
    fun `web template creates its files`() = runTest {
        CreateProjectUseCase(projects, files)("  Tom & Co  ", ProjectTemplate.WEB)

        assertEquals(setOf("index.html", "styles.css", "script.js"), files.entries.keys.map { it.toString() }.toSet())
        assertTrue(files.text("index.html")!!.contains("<h1>Tom &amp; Co</h1>"))
    }

    @Test
    fun `an invalid name creates nothing`() {
        assertThrows(FileOperationException.InvalidName::class.java) {
            runBlocking { CreateProjectUseCase(projects, files)("../escape", ProjectTemplate.WEB) }
        }
        assertTrue(files.entries.isEmpty())
    }

    @Test
    fun `a failed template removes the half-made project`() {
        files.failWrites = true

        assertThrows(FileOperationException.Failed::class.java) {
            runBlocking { CreateProjectUseCase(projects, files)("p", ProjectTemplate.WEB) }
        }

        assertEquals(listOf(1L to true), projects.removed)
    }

    @Test
    fun `moving carries the open file and draft along`() = runTest {
        files.createDirectory(1, RelativePath.parse("a"))
        files.put("a/x.txt", "x")
        editorState.active = RelativePath.parse("a/x.txt")
        editorState.tabs += editorState.active!!
        editorState.drafts[editorState.active!!] = Draft(editorState.active!!, "d", false, "v")

        MoveEntryUseCase(files, editorState)(1, RelativePath.parse("a"), RelativePath.parse("b"))

        assertEquals("x", files.text("b/x.txt"))
        assertEquals("b/x.txt", editorState.active.toString())
        assertEquals(listOf("b/x.txt"), editorState.tabs.map { it.toString() })
        assertEquals("d", editorState.drafts[RelativePath.parse("b/x.txt")]!!.text)
    }
}
