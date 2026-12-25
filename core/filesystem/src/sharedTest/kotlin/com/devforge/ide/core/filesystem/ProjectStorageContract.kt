package com.devforge.ide.core.filesystem

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows

/** Behaviour every [ProjectStorage] must share, run against local files and SAF. */
class ProjectStorageContract(private val storage: ProjectStorage) {

    private fun path(value: String) = RelativePath.parse(value)

    private fun names(directory: String) =
        storage.list(path(directory)).map { it.path.name }.sorted()

    private fun text(file: String) = storage.read(path(file), 1024).decodeToString()

    private fun file(file: String, content: String) {
        storage.createFile(path(file))
        storage.write(path(file), content.toByteArray())
    }

    fun createWriteRead() {
        storage.createDirectory(path("src"))
        file("src/main.py", "print('one')")
        assertEquals("print('one')", text("src/main.py"))

        storage.write(path("src/main.py"), "2".toByteArray())
        assertEquals("2", text("src/main.py"))
        assertEquals(1L, storage.stat(path("src/main.py"))!!.size)
        assertEquals(listOf("main.py"), names("src"))
        assertNull(storage.stat(path("src/missing")))
    }

    fun createRefusesExisting() {
        file("a.txt", "keep")
        assertThrows(FileOperationException.AlreadyExists::class.java) {
            storage.createFile(path("a.txt"))
        }
        assertThrows(FileOperationException.AlreadyExists::class.java) {
            storage.createDirectory(path("a.txt"))
        }
        assertEquals("keep", text("a.txt"))
    }

    fun renameAndMove() {
        storage.createDirectory(path("from"))
        storage.createDirectory(path("to"))
        file("from/a.txt", "a")

        storage.move(path("from/a.txt"), path("from/b.txt"))
        assertEquals(listOf("b.txt"), names("from"))

        storage.move(path("from/b.txt"), path("to/b.txt"))
        assertEquals(emptyList<String>(), names("from"))
        assertEquals("a", text("to/b.txt"))

        storage.move(path("to/b.txt"), path("from/c.txt"))
        assertEquals("a", text("from/c.txt"))

        storage.move(path("from"), path("to/nested"))
        assertEquals("a", text("to/nested/c.txt"))
    }

    fun copyTree() {
        storage.createDirectory(path("src"))
        storage.createDirectory(path("src/pkg"))
        file("src/pkg/mod.py", "x = 1")

        storage.copy(path("src"), path("backup"))

        assertEquals("x = 1", text("backup/pkg/mod.py"))
        assertEquals("x = 1", text("src/pkg/mod.py"))
        assertEquals("src copy", storage.freeName(RelativePath.ROOT, "src").also {
            storage.copy(path("src"), path(it))
        })
        assertEquals("src copy 2", storage.freeName(RelativePath.ROOT, "src"))
    }

    fun transferGuards() {
        storage.createDirectory(path("dir"))
        file("one.txt", "1")
        file("two.txt", "2")

        assertThrows(FileOperationException.AlreadyExists::class.java) {
            storage.move(path("one.txt"), path("two.txt"))
        }
        assertThrows(FileOperationException.AlreadyExists::class.java) {
            storage.copy(path("one.txt"), path("two.txt"))
        }
        assertThrows(FileOperationException.NotAllowed::class.java) {
            storage.move(path("dir"), path("dir/inside"))
        }
        assertThrows(FileOperationException.NotAllowed::class.java) {
            storage.copy(path("dir"), path("dir/inside"))
        }
        assertThrows(FileOperationException.NotFound::class.java) {
            storage.move(path("one.txt"), path("nowhere/one.txt"))
        }
        assertEquals("1", text("one.txt"))
        assertEquals("2", text("two.txt"))
    }

    fun deleteTree() {
        storage.createDirectory(path("dir"))
        storage.createDirectory(path("dir/sub"))
        file("dir/sub/a.txt", "a")
        file("keep.txt", "k")

        storage.delete(path("dir"))

        assertEquals(listOf("keep.txt"), names(""))
        assertThrows(FileOperationException.NotFound::class.java) { storage.delete(path("dir")) }
        assertThrows(FileOperationException.NotAllowed::class.java) { storage.delete(RelativePath.ROOT) }
    }

    fun readLimit() {
        file("big.txt", "0123456789")
        assertThrows(FileOperationException.TooLarge::class.java) { storage.read(path("big.txt"), 5) }
        assertEquals(10, storage.read(path("big.txt"), 10).size)
    }
}
