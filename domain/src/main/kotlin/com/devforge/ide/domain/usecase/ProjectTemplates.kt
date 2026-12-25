package com.devforge.ide.domain.usecase

import com.devforge.ide.domain.model.ProjectTemplate

/** Starter files. Templates are plain text and need no runtime. */
object ProjectTemplates {
    fun files(template: ProjectTemplate, projectName: String): Map<String, String> = when (template) {
        ProjectTemplate.EMPTY -> emptyMap()
        ProjectTemplate.WEB -> web(projectName)
    }

    private fun web(name: String): Map<String, String> {
        val title = name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return mapOf(
            "index.html" to """
                |<!doctype html>
                |<html lang="en">
                |<head>
                |  <meta charset="utf-8">
                |  <meta name="viewport" content="width=device-width, initial-scale=1">
                |  <title>$title</title>
                |  <link rel="stylesheet" href="styles.css">
                |</head>
                |<body>
                |  <h1>$title</h1>
                |  <button id="greet">Say hello</button>
                |  <p id="output"></p>
                |  <script src="script.js"></script>
                |</body>
                |</html>
                |
            """.trimMargin(),
            "styles.css" to """
                |body {
                |  font-family: system-ui, sans-serif;
                |  margin: 2rem;
                |}
                |
            """.trimMargin(),
            "script.js" to """
                |const output = document.getElementById("output");
                |
                |document.getElementById("greet").addEventListener("click", () => {
                |  output.textContent = "Hello from DevForge!";
                |});
                |
            """.trimMargin(),
        )
    }
}
