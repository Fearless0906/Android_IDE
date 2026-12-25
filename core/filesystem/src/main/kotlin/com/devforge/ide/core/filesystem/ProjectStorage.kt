package com.devforge.ide.core.filesystem

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

data class StorageEntry(
    val path: RelativePath,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
)

/**
 * File operations confined to one project root. All calls block, so run them off the main
 * thread. Failures are reported as [FileOperationException].
 *
 * Nothing here overwrites an existing entry except [write], which targets a file the
 * caller has already opened.
 */
interface ProjectStorage {
    fun stat(path: RelativePath): StorageEntry?

    fun list(directory: RelativePath): List<StorageEntry>

    fun openInput(path: RelativePath): InputStream

    /** Streams content into a file that was just created with [createFile]. */
    fun openOutput(path: RelativePath): OutputStream

    /** Replaces the content of a file, keeping the old content if the write fails. */
    fun write(path: RelativePath, content: ByteArray)

    fun createFile(path: RelativePath): StorageEntry

    fun createDirectory(path: RelativePath): StorageEntry

    fun delete(path: RelativePath)

    /** Moves or renames. The destination must not exist. */
    fun move(source: RelativePath, destination: RelativePath)
}

fun ProjectStorage.exists(path: RelativePath): Boolean = stat(path) != null

fun ProjectStorage.read(path: RelativePath, maxBytes: Long): ByteArray {
    val entry = stat(path) ?: throw FileOperationException.NotFound(path.name)
    if (entry.isDirectory) throw FileOperationException.NotAllowed("\"${path.name}\" is a folder.")
    val output = ByteArrayOutputStream()
    openInput(path).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
            // Providers may report a stale or unknown size, so enforce the cap on the stream.
            if (output.size() > maxBytes) throw FileOperationException.TooLarge(path.name, maxBytes)
        }
    }
    return output.toByteArray()
}

/** Checks shared by every implementation before a move or copy. */
internal fun ProjectStorage.requireTransferable(source: RelativePath, destination: RelativePath) {
    if (source.isRoot || destination.isRoot) {
        throw FileOperationException.NotAllowed("The project root can't be moved or copied.")
    }
    if (destination.isSameOrInside(source)) {
        throw FileOperationException.NotAllowed("A folder can't be moved or copied into itself.")
    }
    if (stat(source) == null) throw FileOperationException.NotFound(source.name)
    if (stat(destination.parent)?.isDirectory != true) {
        throw FileOperationException.NotFound(destination.parent.name)
    }
    if (exists(destination)) throw FileOperationException.AlreadyExists(destination.name)
}

/** Recursively copies [source] to [destination], removing the partial copy on failure. */
fun ProjectStorage.copy(source: RelativePath, destination: RelativePath) {
    requireTransferable(source, destination)
    try {
        copyTree(checkNotNull(stat(source)), destination)
    } catch (e: Exception) {
        runCatching { if (exists(destination)) delete(destination) }
        throw e
    }
}

private fun ProjectStorage.copyTree(source: StorageEntry, destination: RelativePath) {
    if (source.isDirectory) {
        createDirectory(destination)
        list(source.path).forEach { copyTree(it, destination.child(it.path.name)) }
    } else {
        createFile(destination)
        openInput(source.path).use { input ->
            openOutput(destination).use { output -> input.copyTo(output) }
        }
    }
}

/** A name based on [name] that's free in [directory]: "a.txt", "a copy.txt", "a copy 2.txt". */
fun ProjectStorage.freeName(directory: RelativePath, name: String): String {
    val taken = list(directory).mapTo(HashSet()) { it.path.name.lowercase() }
    if (name.lowercase() !in taken) return name
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val extension = if (dot > 0) name.substring(dot) else ""
    return generateSequence(1) { it + 1 }
        .map { if (it == 1) "$stem copy$extension" else "$stem copy $it$extension" }
        .first { it.lowercase() !in taken }
}
