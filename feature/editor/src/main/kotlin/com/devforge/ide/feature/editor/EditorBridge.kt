package com.devforge.ide.feature.editor

import com.devforge.ide.domain.model.EditorSettings
import com.devforge.ide.domain.model.MinimapMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Messages from the editor page. The page can only describe the buffers it was given. */
@Serializable
sealed interface EditorMessage {
    @Serializable
    @SerialName("ready")
    data object Ready : EditorMessage

    @Serializable
    @SerialName("opened")
    data class Opened(
        val doc: Int,
        val text: String,
        val language: String,
        val canUndo: Boolean = false,
        val canRedo: Boolean = false,
    ) : EditorMessage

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
    @SerialName("findResult")
    data class FindResult(val matches: Int, val index: Int) : EditorMessage

    @Serializable
    @SerialName("findShortcut")
    data object FindShortcut : EditorMessage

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
    @SerialName("sync")
    data class Sync(val documents: List<Document>, val activeDoc: Int) : EditorCommand {
        @Serializable
        data class Document(val doc: Int, val fileName: String, val text: String)
    }

    @Serializable
    @SerialName("theme")
    data class Theme(val dark: Boolean) : EditorCommand

    @Serializable
    @SerialName("options")
    data class Options(
        val fontSize: Int,
        val wordWrap: Boolean,
        val minimap: String,
        val tabSize: Int,
        val insertSpaces: Boolean,
        val lineNumbers: Boolean,
    ) : EditorCommand {
        companion object {
            fun from(settings: EditorSettings) = Options(
                fontSize = settings.fontSize,
                wordWrap = settings.wordWrap,
                minimap = when (settings.minimap) {
                    MinimapMode.AUTO -> "auto"
                    MinimapMode.ON -> "on"
                    MinimapMode.OFF -> "off"
                },
                tabSize = settings.tabSize,
                insertSpaces = settings.insertSpaces,
                lineNumbers = settings.lineNumbers,
            )
        }
    }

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

    @Serializable
    @SerialName("find")
    data class Find(
        val query: String,
        val matchCase: Boolean,
        val wholeWord: Boolean,
        val regex: Boolean,
        val backwards: Boolean = false,
        val advance: Boolean = false,
    ) : EditorCommand

    @Serializable
    @SerialName("replace")
    data class Replace(
        val query: String,
        val replacement: String,
        val matchCase: Boolean,
        val wholeWord: Boolean,
        val regex: Boolean,
        val all: Boolean,
    ) : EditorCommand

    fun encode(): String = Json.encodeToString<EditorCommand>(this)
}
