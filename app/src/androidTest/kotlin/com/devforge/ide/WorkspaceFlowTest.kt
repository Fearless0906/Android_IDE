package com.devforge.ide

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the real app: create a project, manage files in the explorer, edit in Monaco,
 * save, and reopen after the activity is recreated.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class WorkspaceFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val projectName = "e2e-${System.currentTimeMillis()}"
    private val projectDir
        get() = File(instrumentation.targetContext.filesDir, "projects/$projectName")

    // Generous: the suite also has to pass on emulators without hardware acceleration.
    private val timeout = 180_000L

    @After
    fun deleteProjectFiles() {
        projectDir.deleteRecursively()
    }

    @Test
    fun createEditSaveAndReopen() {
        compose.waitUntilAtLeastOneExists(hasTestTag("newProject"), timeout)
        compose.onNodeWithTag("newProject").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("projectName"), timeout)
        compose.onNodeWithTag("projectName").performTextInput(projectName)
        compose.waitUntilAtLeastOneExists(hasTestTag("createProject") and isEnabled(), timeout)
        compose.onNodeWithTag("createProject").performClick()

        openExplorer()
        createFile("notes.py")
        waitForTitle("notes.py")
        assertTrue(File(projectDir, "notes.py").exists())
        waitForEditorModel("python")
        compose.waitUntilAtLeastOneExists(hasTestTag("tab:notes.py"), timeout)

        typeInEditor("print('saved from Monaco')")
        waitForTitle("notes.py •")
        compose.waitUntilAtLeastOneExists(hasTestTag("save") and isEnabled(), timeout)
        compose.onNodeWithTag("save").performClick()
        compose.waitUntil(timeout) { File(projectDir, "notes.py").readText() == "print('saved from Monaco')" }
        waitForTitle("notes.py")

        openExplorer()
        compose.onNodeWithTag("entry:index.html").performClick()
        waitForTitle("index.html")
        waitForEditorModel("html")
        compose.waitUntilAtLeastOneExists(hasTestTag("tab:notes.py"), timeout)
        compose.waitUntilAtLeastOneExists(hasTestTag("tab:index.html"), timeout)
        compose.onNodeWithTag("tab:notes.py").performClick()
        waitForTitle("notes.py")
        waitForEditorModel("python")

        compose.onNodeWithTag("find").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("findQuery"), timeout)
        compose.onNodeWithTag("findQuery").performTextInput("saved")
        compose.waitUntil(timeout) {
            evaluate("monaco.editor.getEditors()[0].getSelection() ? monaco.editor.getModel().getValueInRange(monaco.editor.getEditors()[0].getSelection()) : ''")
                .contains("saved")
        }
        compose.onNodeWithTag("findClose").performClick()

        openExplorer()
        renameEntry("notes.py", "main.py")
        compose.waitUntil(timeout) { File(projectDir, "main.py").exists() }
        assertFalse(File(projectDir, "notes.py").exists())
        waitForTitle("main.py")

        deleteEntry("styles.css")
        compose.waitUntil(timeout) { !File(projectDir, "styles.css").exists() }

        compose.activityRule.scenario.recreate()
        waitForTitle("main.py")
        waitForEditorModel("python")
        compose.waitUntilAtLeastOneExists(hasTestTag("tab:index.html"), timeout)
        assertEquals("print('saved from Monaco')", evaluate("monaco.editor.getEditors()[0].getModel().getValue()"))
    }

    private fun openExplorer() {
        compose.waitUntilAtLeastOneExists(hasTestTag("toggleExplorer"), timeout)
        if (compose.activity.resources.configuration.screenWidthDp < 600) {
            compose.onNodeWithTag("toggleExplorer").performClick()
        }
        compose.waitUntilAtLeastOneExists(hasTestTag("entry:index.html"), timeout)
    }

    private fun createFile(name: String) {
        compose.onNodeWithContentDescription("New file").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("nameField"), timeout)
        compose.onNodeWithTag("nameField").performTextInput(name)
        compose.onNodeWithTag("nameConfirm").performClick()
    }

    private fun renameEntry(name: String, newName: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("entry:$name"), timeout)
        compose.onNodeWithContentDescription("Options for $name").performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("nameField"), timeout)
        compose.onNodeWithTag("nameField").performTextClearance()
        compose.onNodeWithTag("nameField").performTextInput(newName)
        compose.onNodeWithTag("nameConfirm").performClick()
    }

    private fun deleteEntry(name: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("entry:$name"), timeout)
        compose.onNodeWithContentDescription("Options for $name").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitUntilAtLeastOneExists(hasTestTag("confirmAction"), timeout)
        compose.onNodeWithTag("confirmAction").performClick()
    }

    private fun waitForTitle(title: String) {
        compose.waitUntilAtLeastOneExists(hasTestTag("title") and hasText(title), timeout)
    }

    private fun waitForEditorModel(language: String) {
        compose.waitUntil(timeout) {
            evaluate(
                "(window.monaco && monaco.editor.getEditors()[0] && monaco.editor.getEditors()[0].getModel()) " +
                    "? monaco.editor.getEditors()[0].getModel().getLanguageId() : ''",
            ) == language
        }
    }

    private fun typeInEditor(text: String) {
        evaluate("monaco.editor.getEditors()[0].trigger('test', 'type', { text: \"$text\" })")
    }

    /** Runs [script] in the editor page and returns a string result without its JSON quotes. */
    private fun evaluate(script: String): String {
        var webView: WebView? = null
        instrumentation.runOnMainSync { webView = compose.activity.window.decorView.findWebView() }
        val target = webView ?: return ""
        var result = ""
        val done = CountDownLatch(1)
        instrumentation.runOnMainSync {
            target.evaluateJavascript(script) {
                result = it
                done.countDown()
            }
        }
        done.await(30, TimeUnit.SECONDS)
        return result.removeSurrounding("\"")
    }

    private fun View.findWebView(): WebView? = when (this) {
        is WebView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findWebView() }
        else -> null
    }
}
