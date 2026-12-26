package com.devforge.ide.core.filesystem

import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.devforge.ide.core.security.RelativePath
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SafProjectStorageTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val rootDir = File(context.filesDir, "saf-test-root")
    private val backupDir = File(context.cacheDir, "saf-test-backups")
    private lateinit var storage: SafProjectStorage

    @Before
    fun setUp() {
        rootDir.deleteRecursively()
        backupDir.deleteRecursively()
        rootDir.mkdirs()
        val treeUri = DocumentsContract.buildTreeDocumentUri(
            "${context.packageName}.documents",
            TestDocumentsProvider.ROOT_ID,
        )
        storage = SafProjectStorage(context.contentResolver, treeUri, TestDocumentsProvider.ROOT_ID, backupDir)
    }

    @After
    fun tearDown() {
        rootDir.deleteRecursively()
        backupDir.deleteRecursively()
    }

    private fun contract() = ProjectStorageContract(storage)

    @Test
    fun createsWritesAndReadsFiles() = contract().createWriteRead()

    @Test
    fun refusesToOverwriteOnCreate() = contract().createRefusesExisting()

    @Test
    fun renamesAndMoves() = contract().renameAndMove()

    @Test
    fun copiesFoldersRecursively() = contract().copyTree()

    @Test
    fun refusesDestructiveTransfers() = contract().transferGuards()

    @Test
    fun deletesFoldersRecursively() = contract().deleteTree()

    @Test
    fun readEnforcesTheSizeLimit() = contract().readLimit()

    @Test
    fun savingKeepsABackupOfThePreviousContent() {
        val path = RelativePath.parse("notes.txt")
        storage.createFile(path)
        storage.write(path, "first".toByteArray())
        storage.write(path, "second".toByteArray())

        assertEquals("second", File(rootDir, "notes.txt").readText())
        assertEquals(listOf("first"), backupDir.listFiles()!!.map { it.readText() })
    }
}
