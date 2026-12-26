package com.devforge.ide.core.common

import java.io.IOException

/** Failures whose [message] is written for the user. */
sealed class FileOperationException(message: String, cause: Throwable? = null) :
    IOException(message, cause) {

    class NotFound(name: String) : FileOperationException("\"$name\" no longer exists.")

    class AlreadyExists(name: String) : FileOperationException("\"$name\" already exists.")

    class InvalidName(reason: String) : FileOperationException(reason)

    class NotAllowed(reason: String) : FileOperationException(reason)

    class AccessLost :
        FileOperationException("DevForge no longer has access to this folder.")

    class NotText(name: String) :
        FileOperationException("\"$name\" is not a UTF-8 text file, so it can't be edited here.")

    class TooLarge(name: String, maxBytes: Long) :
        FileOperationException("\"$name\" is larger than ${maxBytes / (1024 * 1024)} MB.")

    class Failed(message: String, cause: Throwable? = null) : FileOperationException(message, cause)
}
