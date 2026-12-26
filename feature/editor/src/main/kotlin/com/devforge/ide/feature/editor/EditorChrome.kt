package com.devforge.ide.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.devforge.ide.core.security.RelativePath

@Composable
internal fun EditorTabBar(
    tabs: List<EditorTab>,
    active: RelativePath?,
    onActivate: (RelativePath) -> Unit,
    onClose: (RelativePath) -> Unit,
) {
    if (tabs.isEmpty()) return
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .horizontalScroll(rememberScrollState())
            .testTag("editorTabs"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val selected = tab.path == active
            Row(
                Modifier
                    .background(
                        if (selected) MaterialTheme.colorScheme.surface
                        else MaterialTheme.colorScheme.surfaceContainer,
                    )
                    .clickable { onActivate(tab.path) }
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    .testTag("tab:${tab.path}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tab.path.name + if (tab.dirty) " •" else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                IconButton(
                    onClick = { onClose(tab.path) },
                    modifier = Modifier.testTag("closeTab:${tab.path}"),
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close ${tab.path.name}")
                }
            }
        }
    }
}

@Composable
internal fun FindReplaceBar(
    query: String,
    replacement: String,
    replaceMode: Boolean,
    matchCase: Boolean,
    wholeWord: Boolean,
    regex: Boolean,
    matches: Int,
    index: Int,
    onQuery: (String) -> Unit,
    onReplacement: (String) -> Unit,
    onMatchCase: () -> Unit,
    onWholeWord: () -> Unit,
    onRegex: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onToggleReplace: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("findBar"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                placeholder = { Text("Find") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSearch = { onNext() }),
                modifier = Modifier.weight(1f).testTag("findQuery"),
            )
            Text(
                if (query.isEmpty()) "" else if (matches == 0) "0" else "${index + 1}/$matches",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 8.dp).testTag("findCount"),
            )
            IconButton(onClick = onPrevious, modifier = Modifier.testTag("findPrevious")) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
            }
            IconButton(onClick = onNext, modifier = Modifier.testTag("findNext")) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("findClose")) {
                Icon(Icons.Default.Close, contentDescription = "Close find")
            }
        }
        if (replaceMode) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = replacement,
                    onValueChange = onReplacement,
                    singleLine = true,
                    placeholder = { Text("Replace") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { onReplace() }),
                    modifier = Modifier.weight(1f).testTag("replaceQuery"),
                )
                TextButton(onClick = onReplace, modifier = Modifier.testTag("replaceOne")) { Text("Replace") }
                TextButton(onClick = onReplaceAll, modifier = Modifier.testTag("replaceAll")) { Text("All") }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(selected = matchCase, onClick = onMatchCase, label = { Text("Match case") })
            FilterChip(selected = wholeWord, onClick = onWholeWord, label = { Text("Whole word") })
            FilterChip(selected = regex, onClick = onRegex, label = { Text("Regex") })
            TextButton(onClick = onToggleReplace) {
                Text(if (replaceMode) "Hide replace" else "Replace")
            }
        }
    }
}
