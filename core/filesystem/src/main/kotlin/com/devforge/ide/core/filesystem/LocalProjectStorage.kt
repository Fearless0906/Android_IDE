package com.devforge.ide.core.filesystem

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.core.security.RelativePath.Companion.existingChild
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

/** Project files on a real filesystem path, used for projects in app-private storage. */
class LocalProjectStorage(private val root: File) : ProjectStorage {

    override fun stat(path: RelativePath): StorageEntry? {
        val file = resolve(path)
        return if (file.exists()) entry(path, file) else null
    }

    override fun list(directory: RelativePath): List<StorageEntry> {
        val children = resolve(directory).listFiles()
            ?: throw FileOperationException.NotFound(directory.name.ifEmpty { root.name })
        return children
            .filterNot { it.name.endsWith(TEMP_SUFFIX) }
            .map { entry(directory.existingChild(it.name), it) }
    }

    override fun openInput(path: RelativePath): InputStream = io(path) {
        resolve(path).inputStream()
    }

    override fun openOutput(path: RelativePath): OutputStream = io(path) {
        resolve(path).outputStream()
    }

    override fun write(path: RelativePath, content: ByteArray) {
        val target = resolve(path)
        if (!target.isFile) throw FileOperationException.NotFound(path.name)
        io(path) {
            // Write beside the target, then rename over it: a crash leaves either the old
            // or the new content, never a truncated file.
            val temp = File.createTempFile(".df-", TEMP_SUFFIX, target.parentFile)
            try {
                FileOutputStream(temp).use {
                    it.write(content)
                    it.fd.sync()
                }
                if (target.canExecute()) temp.setExecutable(true)
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } finally {
                temp.delete()
            }
        }
    }

    override fun createFile(path: RelativePath): StorageEntry {
        val file = prepareNew(path)
        io(path) { Files.createFile(file.toPath()) }
        return entry(path, file)
    }

    override fun createDirectory(path: RelativePath): StorageEntry {
        val file = prepareNew(path)
        io(path) { Files.createDirectory(file.toPath()) }
        return entry(path, file)
    }

    override fun delete(path: RelativePath) {
        if (path.isRoot) throw FileOperationException.NotAllowed("The project root can't be deleted here.")
        val file = resolveLink(path)
        if (!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            throw FileOperationException.NotFound(path.name)
        }
        io(path) { deleteTree(file.toPath()) }
    }

    override fun move(source: RelativePath, destination: RelativePath) {
        requireTransferable(source, destination)
        io(source) { Files.move(resolveLink(source).toPath(), resolve(destination).toPath()) }
    }

    private fun prepareNew(path: RelativePath): File {
        if (path.isRoot) throw FileOperationException.AlreadyExists(root.name)
        val file = resolve(path)
        if (file.exists()) throw FileOperationException.AlreadyExists(path.name)
        if (!file.parentFile!!.isDirectory) throw FileOperationException.NotFound(path.parent.name)
        return file
    }

    /** Resolves [path] and refuses it if a symlink leads outside the project. */
    private fun resolve(path: RelativePath): File {
        if (!root.isDirectory) throw FileOperationException.NotFound(root.name)
        val file = path.segments.fold(root, ::File)
        requireInsideRoot(file)
        return file
    }

    /** Like [resolve], but a final symlink stays a link so delete/move act on it alone. */
    private fun resolveLink(path: RelativePath): File = File(resolve(path.parent), path.name)

    private fun requireInsideRoot(file: File) {
        if (!file.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())) {
            throw FileOperationException.NotAllowed("\"${file.name}\" links outside the project.")
        }
    }

    private fun entry(path: RelativePath, file: File) = StorageEntry(
        path = path,
        isDirectory = file.isDirectory,
        size = if (file.isDirectory) 0 else file.length(),
        lastModified = file.lastModified(),
    )

    private fun deleteTree(path: Path) {
        Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.delete(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                if (exc != null) throw exc
                Files.delete(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }

    private inline fun <T> io(path: RelativePath, block: () -> T): T = try {
        block()
    } catch (e: FileOperationException) {
        throw e
    } catch (e: FileAlreadyExistsException) {
        throw FileOperationException.AlreadyExists(path.name)
    } catch (e: NoSuchFileException) {
        throw FileOperationException.NotFound(path.name)
    } catch (e: IOException) {
        throw FileOperationException.Failed("Couldn't access \"${path.name}\": ${e.message}", e)
    }

    private companion object {
        const val TEMP_SUFFIX = ".devforge-tmp"
    }
}
