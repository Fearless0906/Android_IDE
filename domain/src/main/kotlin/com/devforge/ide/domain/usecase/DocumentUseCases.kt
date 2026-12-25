package com.devforge.ide.domain.usecase

import com.devforge.ide.core.common.FileOperationException
import com.devforge.ide.core.security.RelativePath
import com.devforge.ide.domain.model.TextDocument
import com.devforge.ide.domain.repository.ProjectFilesRepository
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import javax.inject.Inject

/** Text encoding rules: UTF-8 only, with a byte-order mark preserved if present. */
object TextFiles {
    const val MAX_EDITABLE_BYTES = 2L * 1024 * 1024

    private val BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    fun version(content: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }

    /** Rejects binary or non-UTF-8 content, which saving would corrupt. */
    fun decode(path: RelativePath, content: ByteArray): TextDocument {
        val hasBom = content.size >= BOM.size && BOM.indices.all { content[it] == BOM[it] }
        val offset = if (hasBom) BOM.size else 0
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(content, offset, content.size - offset))
                .toString()
        } catch (_: CharacterCodingException) {
            throw FileOperationException.NotText(path.name)
        }
        if ('\u0000' in text) throw FileOperationException.NotText(path.name)
        return TextDocument(path, text, hasBom, version(content))
    }

    fun encode(text: String, hasBom: Boolean): ByteArray =
        if (hasBom) BOM + text.toByteArray() else text.toByteArray()
}

class OpenDocumentUseCase @Inject constructor(private val files: ProjectFilesRepository) {
    suspend operator fun invoke(projectId: Long, path: RelativePath): TextDocument =
        TextFiles.decode(path, files.read(projectId, path, TextFiles.MAX_EDITABLE_BYTES))
}

sealed interface SaveResult {
    data class Saved(val version: String) : SaveResult

    /** The file changed or disappeared since it was loaded, so nothing was written. */
    data object ChangedOnDisk : SaveResult
}

class SaveDocumentUseCase @Inject constructor(private val files: ProjectFilesRepository) {
    /**
     * Writes [text] if the file still has [expectedVersion]. Pass null to overwrite
     * whatever is there, recreating the file if it was deleted.
     */
    suspend operator fun invoke(
        projectId: Long,
        path: RelativePath,
        text: String,
        hasBom: Boolean,
        expectedVersion: String?,
    ): SaveResult {
        val exists = files.stat(projectId, path) != null
        if (expectedVersion != null) {
            if (!exists) return SaveResult.ChangedOnDisk
            val current = files.read(projectId, path, Long.MAX_VALUE)
            if (TextFiles.version(current) != expectedVersion) return SaveResult.ChangedOnDisk
        }
        if (!exists) files.createFile(projectId, path)
        val content = TextFiles.encode(text, hasBom)
        files.write(projectId, path, content)
        return SaveResult.Saved(TextFiles.version(content))
    }
}
