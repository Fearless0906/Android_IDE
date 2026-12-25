package com.devforge.ide.core.security

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath.Companion.existingChild
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RelativePathTest {

    @Test
    fun `parses nested paths`() {
        val path = RelativePath.parse("src/main/app.py")
        assertEquals(listOf("src", "main", "app.py"), path.segments)
        assertEquals("app.py", path.name)
        assertEquals("src/main", path.parent.toString())
        assertTrue(RelativePath.parse("").isRoot)
    }

    @Test
    fun `rejects traversal and absolute paths`() {
        listOf("..", "../x", "a/../../x", "a/./b", "/etc/passwd", "a//b", "a/", "a\u0000b").forEach {
            assertThrows(it, FileOperationException.NotAllowed::class.java) { RelativePath.parse(it) }
        }
    }

    @Test
    fun `child rejects separators and reserved names`() {
        listOf("..", ".", "a/b", "a\\b", "", "  ", "a\nb", "x".repeat(256)).forEach {
            assertThrows(it, FileOperationException.InvalidName::class.java) {
                RelativePath.ROOT.child(it)
            }
        }
        assertEquals(".env", RelativePath.ROOT.child(".env").toString())
    }

    @Test
    fun `existing files may use characters we would not create`() {
        assertEquals("notes/a:b.txt", RelativePath.parse("notes").existingChild("a:b.txt").toString())
        assertThrows(FileOperationException.NotAllowed::class.java) {
            RelativePath.ROOT.existingChild("a/b")
        }
        assertThrows(FileOperationException.NotAllowed::class.java) {
            RelativePath.ROOT.existingChild("..")
        }
    }

    @Test
    fun `containment compares whole segments`() {
        val src = RelativePath.parse("src")
        assertTrue(RelativePath.parse("src/a.kt").isSameOrInside(src))
        assertTrue(src.isSameOrInside(src))
        assertFalse(RelativePath.parse("src2/a.kt").isSameOrInside(src))
    }

    @Test
    fun `rebase follows a moved ancestor`() {
        val moved = RelativePath.parse("a/b/c.txt")
            .rebase(RelativePath.parse("a"), RelativePath.parse("z/y"))
        assertEquals("z/y/b/c.txt", moved.toString())
    }

    @Test
    fun `file name problems are reported`() {
        assertNull(FileNames.problem("main.kt"))
        assertNotNull(FileNames.problem("what?.txt"))
    }
}
