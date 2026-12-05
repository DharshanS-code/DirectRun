package dev.directrun.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.core.analysis.AnalysisView
import dev.directrun.core.device.formatBytes
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.readiness.RunReadinessEvaluator
import dev.directrun.core.util.formatTimestamp

private val libraryFilters = listOf("All", "Successful", "Failed")

@Composable
fun LibraryScreen(
    viewModel: AppViewModel,
    onPickExecutable: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filterIndex by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }

    val filtered = remember(viewModel.analyses, query, filterIndex) {
        viewModel.analyses.filter { view ->
            val matchesQuery = query.isBlank() ||
                view.name.contains(query, ignoreCase = true)
            val matchesFilter = when (filterIndex) {
                1 -> view.outcome is AnalysisOutcome.Success
                2 -> view.outcome is AnalysisOutcome.Failure
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Dusk.Paper2,
            titleContentColor = Dusk.Ink,
            textContentColor = Dusk.Ink2,
            title = { Text("Clear analysis history?") },
            text = {
                Text(
                    "This removes ${viewModel.analyses.size} saved report(s) from " +
                        "this device. Runtime packages and their files are not affected."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        viewModel.clearHistory()
                    }
                ) { Text("Clear", color = Dusk.DuskRose) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel", color = Dusk.Muted)
                }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            ScreenHeader(
                title = "Library",
                subtitle = "${viewModel.analyses.size} saved inspections. " +
                    "File contents are never stored.",
                trailing = {
                    if (viewModel.analyses.isNotEmpty()) {
                        IconButton(onClick = { confirmClear = true }) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear history",
                                tint = Dusk.Muted,
                            )
                        }
                    }
                },
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text("Search by file name", color = Dusk.Muted)
                },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = Dusk.Muted,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = Dusk.Muted,
                            )
                        }
                    }
                },
                shape = MaterialTheme.shapes.small,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Dusk.Ink,
                    unfocusedTextColor = Dusk.Ink,
                    cursorColor = Dusk.Accent,
                    focusedBorderColor = Dusk.Accent,
                    unfocusedBorderColor = Dusk.Rule,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
            )
        }

        item {
            RuledTabs(
                labels = libraryFilters,
                selectedIndex = filterIndex,
                onSelect = { filterIndex = it },
            )
        }

        if (viewModel.analyses.isEmpty()) {
            item {
                EmptyPanel(
                    title = "No inspections yet",
                    message = "Pick a Windows executable to read its headers, sections " +
                        "and imports. The file is opened read-only.",
                    actionLabel = "Analyze an EXE",
                    onAction = onPickExecutable,
                )
            }
        } else if (filtered.isEmpty()) {
            item {
                EmptyPanel(
                    title = "Nothing matches",
                    message = "Try a different search term or filter.",
                )
            }
        } else {
            items(filtered, key = { it.id }) { view ->
                AnalysisRow(
                    view = view,
                    onClick = { viewModel.openAnalysis(view) },
                    onDelete = { viewModel.deleteAnalysis(view) },
                )
            }
        }
    }
}

@Composable
fun AnalysisRow(
    view: AnalysisView,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
) {
    val analysis = (view.outcome as? AnalysisOutcome.Success)?.analysis
    val meta = if (analysis != null) {
        "${analysis.format}, ${analysis.architecture}"
    } else {
        "Not parsed"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    view.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(7.dp))
                if (analysis != null) {
                    StatusWord(
                        RunReadinessEvaluator.compatibilityLabel(analysis),
                        Tone.WARNING,
                    )
                } else {
                    StatusWord("Analysis failed", Tone.DANGER)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatBytes(view.sizeBytes),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = TabularFigures,
                    ),
                    color = Dusk.Ink2,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    formatTimestamp(view.analyzedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = Dusk.Muted,
                    maxLines = 2,
                    textAlign = TextAlign.End,
                )
            }
            if (onDelete != null) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onDelete, modifier = Modifier.width(40.dp)) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Delete saved analysis",
                        tint = Dusk.Muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(thickness = Dp.Hairline, color = Dusk.GlassRule)
    }
}
