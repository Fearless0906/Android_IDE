package com.devforge.ide.core.filesystem

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalProjectStorageTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val root by lazy { temp.newFolder("project") }
    private val storage by lazy { LocalProjectStorage(root) }

    private fun path(value: String) = RelativePath.parse(value)

    private fun contract() = ProjectStorageContract(storage)

    @Test
    fun `creates, writes and reads files`() = contract().createWriteRead()

    @Test
    fun `refuses to overwrite on create`() = contract().createRefusesExisting()

    @Test
    fun `renames and moves`() = contract().renameAndMove()

    @Test
    fun `copies folders recursively`() = contract().copyTree()

    @Test
    fun `refuses destructive transfers`() = contract().transferGuards()

    @Test
    fun `deletes folders recursively`() = contract().deleteTree()

    @Test
    fun `read enforces the size limit`() = contract().readLimit()

    @Test
    fun `write leaves no temporary files`() {
        storage.createFile(path("a.txt"))
        storage.write(path("a.txt"), "hello".toByteArray())
        assertEquals(listOf("a.txt"), root.list()!!.toList())
    }

    @Test
    fun `symlinks can't reach outside the project`() {
        val outside = temp.newFolder("outside")
        File(outside, "secret.txt").writeText("secret")
        Files.createSymbolicLink(File(root, "link").toPath(), outside.toPath())

        assertThrows(FileOperationException.NotAllowed::class.java) {
            storage.read(path("link/secret.txt"), 100)
        }
        assertThrows(FileOperationException.NotAllowed::class.java) {
            storage.createFile(path("link/new.txt"))
        }
        assertThrows(FileOperationException.NotAllowed::class.java) {
            storage.delete(path("link/secret.txt"))
        }
    }

    @Test
    fun `deleting a symlink or its parent keeps the target`() {
        val outside = temp.newFolder("outside")
        val secret = File(outside, "secret.txt").apply { writeText("secret") }
        storage.createDirectory(path("dir"))
        Files.createSymbolicLink(File(root, "dir/link").toPath(), outside.toPath())
        Files.createSymbolicLink(File(root, "direct").toPath(), outside.toPath())

        storage.delete(path("direct"))
        storage.delete(path("dir"))

        assertTrue(secret.exists())
        assertFalse(File(root, "direct").exists())
        assertFalse(File(root, "dir").exists())
    }

    @Test
    fun `a missing root is reported, not recreated`() {
        root.deleteRecursively()
        assertThrows(FileOperationException.NotFound::class.java) { storage.list(RelativePath.ROOT) }
        assertFalse(root.exists())
    }
}
