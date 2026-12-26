package com.devforge.ide.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/** UI handle on the editor page, so the toolbar can drive it. */
@Stable
class EditorPaneState {
    internal var webView: EditorWebView? by mutableStateOf(null)
    var ready by mutableStateOf(false)
        internal set

    fun send(command: EditorCommand) {
        webView?.send(command)
    }

    suspend fun flush() {
        webView?.flush()
    }
}

@Composable
fun rememberEditorPaneState(): EditorPaneState = remember { EditorPaneState() }

private const val START_TIMEOUT_MS = 90_000L

@Composable
internal fun EditorPane(
    pane: EditorPaneState,
    viewModel: EditorViewModel,
    state: EditorState,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var failure by remember(attempt) { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    Box(modifier) {
        key(attempt) {
            val webView = remember {
                EditorWebView.create(
                    context = context,
                    onMessage = { message ->
                        if (message is EditorMessage.Ready) pane.ready = true
                        if (message is EditorMessage.Error && !pane.ready) failure = message.message
                        viewModel.onMessage(message)
                    },
                    onCrashed = {
                        pane.ready = false
                        failure = "The editor process stopped. Your changes are kept."
                    },
                )
            }
            DisposableEffect(Unit) {
                pane.webView = webView
                onDispose {
                    pane.ready = false
                    pane.webView = null
                    webView?.destroy()
                }
            }
            LaunchedEffect(Unit) {
                if (webView == null) {
                    failure = "Update Android System WebView to use the editor."
                } else {
                    delay(START_TIMEOUT_MS)
                    if (!pane.ready) {
                        failure = "The editor didn't start. Update Android System WebView and try again."
                    }
                }
            }
            if (webView != null) {
                AndroidView(factory = { webView.view }, modifier = Modifier.fillMaxSize().testTag("editorWebView"))
            }
        }

        failure?.let { message ->
            Column(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(message, textAlign = TextAlign.Center)
                Button(onClick = { attempt++ }) { Text("Restart editor") }
            }
        }
        if (!pane.ready && failure == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }

    LaunchedEffect(pane.ready, darkTheme) {
        if (pane.ready) pane.send(EditorCommand.Theme(darkTheme))
    }
    LaunchedEffect(pane.ready, state.settings) {
        if (pane.ready) pane.send(EditorCommand.Options.from(state.settings))
    }
    LaunchedEffect(pane.ready, state.session) {
        if (pane.ready) pane.send(viewModel.syncCommand())
    }
}
