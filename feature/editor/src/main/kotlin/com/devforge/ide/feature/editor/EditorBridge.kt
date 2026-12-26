package com.devforge.ide.feature.editor

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Messages from the editor page. The page can only describe the buffer it was given. */
@Serializable
sealed interface EditorMessage {
    @Serializable
    @SerialName("ready")
    data object Ready : EditorMessage

    @Serializable
    @SerialName("opened")
    data class Opened(val doc: Int, val text: String, val language: String) : EditorMessage

    @Serializable
    @SerialName("change")
    data class Changed(val doc: Int, val text: String, val canUndo: Boolean, val canRedo: Boolean) :
        EditorMessage

    @Serializable
    @SerialName("save")
    data class Save(val doc: Int, val text: String) : EditorMessage

    @Serializable
    @SerialName("flushed")
    data class Flushed(val id: Int) : EditorMessage

    @Serializable
    @SerialName("error")
    data class Error(val message: String) : EditorMessage

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(data: String): EditorMessage? =
            runCatching { json.decodeFromString<EditorMessage>(data) }.getOrNull()
    }
}

/** Instructions to the editor page. */
@Serializable
sealed interface EditorCommand {
    @Serializable
    @SerialName("open")
    data class Open(val doc: Int, val fileName: String, val text: String) : EditorCommand

    @Serializable
    @SerialName("close")
    data object Close : EditorCommand

    @Serializable
    @SerialName("rename")
    data class Rename(val fileName: String) : EditorCommand

    @Serializable
    @SerialName("theme")
    data class Theme(val dark: Boolean) : EditorCommand

    @Serializable
    @SerialName("undo")
    data object Undo : EditorCommand

    @Serializable
    @SerialName("redo")
    data object Redo : EditorCommand

    @Serializable
    @SerialName("save")
    data object Save : EditorCommand

    @Serializable
    @SerialName("flush")
    data class Flush(val id: Int) : EditorCommand

    fun encode(): String = Json.encodeToString<EditorCommand>(this)
}
