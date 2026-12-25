package com.devforge.ide.core.security

import com.devforge.ide.core.common.FileOperationException

object FileNames {
    private const val MAX_BYTES = 255

    /** Characters rejected by the FAT/exFAT volumes that back much shared storage. */
    private const val RESERVED = "/\\:*?\"<>|"

    /** Returns a user-facing reason why [name] can't be a file or folder name, or null. */
    fun problem(name: String): String? = when {
        name.isBlank() -> "Enter a name."
        name == "." || name == ".." -> "\"$name\" is reserved."
        name.any { it in RESERVED } -> "Names can't contain any of $RESERVED"
        name.any { it.code < 0x20 || it.code == 0x7f } -> "Names can't contain control characters."
        name.toByteArray().size > MAX_BYTES -> "That name is too long."
        else -> null
    }

    fun requireValid(name: String): String {
        problem(name)?.let { throw FileOperationException.InvalidName(it) }
        return name
    }
}
