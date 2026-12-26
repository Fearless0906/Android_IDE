package com.devforge.ide.feature.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

// The only constructor call is in create(), which checks WEB_MESSAGE_LISTENER first.
/**
 * A WebView locked to the bundled editor page. Assets are served from a virtual HTTPS
 * origin, every other request is refused, and the only bridge is a message channel
 * restricted to that origin.
 */
@SuppressLint("RequiresFeature")
class EditorWebView private constructor(
    context: Context,
    private val onMessage: (EditorMessage) -> Unit,
    private val onCrashed: () -> Unit,
) {
    val view = WebView(context)

    private var reply: JavaScriptReplyProxy? = null
    private var flushId = 0
    private val flushes = mutableMapOf<Int, CompletableDeferred<Unit>>()

    init {
        configure(context)
        view.loadUrl("$ORIGIN/assets/editor/index.html")
    }

    fun send(command: EditorCommand) {
        reply?.postMessage(command.encode())
    }

    /** Waits for the page to report edits still in its debounce window. */
    suspend fun flush() {
        if (reply == null) return
        val id = ++flushId
        val done = CompletableDeferred<Unit>()
        flushes[id] = done
        send(EditorCommand.Flush(id))
        withTimeoutOrNull(FLUSH_TIMEOUT_MS) { done.await() }
        flushes.remove(id)
    }

    fun destroy() {
        reply = null
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure(context: Context) {
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        view.setBackgroundColor(Color.TRANSPARENT)
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
        }
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                assets.shouldInterceptRequest(request.url) ?: refused()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                reply = null
                onCrashed()
                return true
            }
        }
        WebViewCompat.addWebMessageListener(view, BRIDGE_NAME, setOf(ORIGIN)) { _, message, _, isMainFrame, proxy ->
            val parsed = message.data?.let(EditorMessage::parse)
            if (!isMainFrame || parsed == null) return@addWebMessageListener
            if (parsed is EditorMessage.Ready) reply = proxy
            if (parsed is EditorMessage.Flushed) flushes[parsed.id]?.complete(Unit)
            onMessage(parsed)
        }
    }

    private fun refused() =
        WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    companion object {
        private const val ORIGIN = "https://appassets.androidplatform.net"
        private const val BRIDGE_NAME = "devforgeBridge"
        private const val FLUSH_TIMEOUT_MS = 1_000L

        /** Null when the installed Android System WebView is too old for the bridge. */
        fun create(
            context: Context,
            onMessage: (EditorMessage) -> Unit,
            onCrashed: () -> Unit,
        ): EditorWebView? =
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                EditorWebView(context, onMessage, onCrashed)
            } else {
                null
            }
    }
}
