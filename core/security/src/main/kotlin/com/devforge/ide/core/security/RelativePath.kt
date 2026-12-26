package com.devforge.ide.core.security

import com.devforge.ide.core.common.FileOperationException

/**
 * A path inside a project root. It can't express anything outside the root: there is no
 * absolute form, and "." / ".." segments are rejected.
 */
class RelativePath private constructor(val segments: List<String>) {
    val isRoot: Boolean get() = segments.isEmpty()

    /** The last segment, or "" for the root. */
    val name: String get() = segments.lastOrNull().orEmpty()

    val parent: RelativePath
        get() = if (isRoot) this else RelativePath(segments.dropLast(1))

    fun child(name: String): RelativePath = RelativePath(segments + FileNames.requireValid(name))

    fun isSameOrInside(other: RelativePath): Boolean =
        segments.size >= other.segments.size && segments.subList(0, other.segments.size) == other.segments

    /** Rewrites this path after [from] (an ancestor or itself) moved to [to]. */
    fun rebase(from: RelativePath, to: RelativePath): RelativePath {
        require(isSameOrInside(from)) { "$this is not inside $from" }
        return RelativePath(to.segments + segments.drop(from.segments.size))
    }

    override fun toString(): String = segments.joinToString("/")

    override fun equals(other: Any?): Boolean = other is RelativePath && other.segments == segments

    override fun hashCode(): Int = segments.hashCode()

    companion object {
        val ROOT = RelativePath(emptyList())

        /**
         * Parses a "/"-separated path. Existing files may use characters that
         * [FileNames] would reject for new ones, so only traversal and NUL are refused.
         */
        fun parse(path: String): RelativePath {
            if (path.isEmpty()) return ROOT
            val segments = path.split('/')
            if (segments.any { it.isEmpty() || it == "." || it == ".." || '\u0000' in it }) {
                throw FileOperationException.NotAllowed("Unsafe path: $path")
            }
            return RelativePath(segments)
        }

        /** For names reported by the filesystem, which may predate our naming rules. */
        fun RelativePath.existingChild(name: String): RelativePath =
            parse(if (isRoot) name else "$this/$name").also {
                if (it.segments.size != segments.size + 1) {
                    throw FileOperationException.NotAllowed("Unsafe file name: $name")
                }
            }
    }
}
