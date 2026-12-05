package dev.directrun.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.core.analysis.AnalysisView
import dev.directrun.core.device.formatBytes
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.readiness.RunReadinessEvaluator
import dev.directrun.core.util.formatTimestamp

@Composable
fun LibraryScreen(
    viewModel: AppViewModel,
    onPickExecutable: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var confirmClear by remember { mutableStateOf(false) }

    val filtered = remember(viewModel.analyses, query, filter) {
        viewModel.analyses.filter { view ->
            val matchesQuery = query.isBlank() ||
                view.name.contains(query, ignoreCase = true)
            val matchesFilter = when (filter) {
                "Successful" -> view.outcome is AnalysisOutcome.Success
                "Failed" -> view.outcome is AnalysisOutcome.Failure
                else -> true
            }
            matchesQuery && matchesFilter
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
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
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Library", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${viewModel.analyses.size} saved inspection(s). File contents " +
                            "are never stored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (viewModel.analyses.isNotEmpty()) {
                    IconButton(onClick = { confirmClear = true }) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear history")
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search by file name") },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Successful", "Failed").forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(option) },
                    )
                }
            }
        }

        if (viewModel.analyses.isEmpty()) {
            item {
                EmptyPanel(
                    icon = Icons.Rounded.Description,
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
                    icon = Icons.Rounded.Search,
                    title = "Nothing matches",
                    message = "Try a different search term or filter.",
                )
            }
        } else {
            items(filtered, key = { it.id }) { view ->
                AnalysisCard(
                    view = view,
                    onClick = { viewModel.openAnalysis(view) },
                    onDelete = { viewModel.deleteAnalysis(view) },
                )
            }
        }
    }
}

@Composable
fun AnalysisCard(
    view: AnalysisView,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val success = view.outcome is AnalysisOutcome.Success
    val analysis = (view.outcome as? AnalysisOutcome.Success)?.analysis
    val tone = if (success) Tone.POSITIVE else Tone.DANGER
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tone.containerColor()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (success) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = tone.contentColor(),
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    view.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        if (analysis != null) {
                            append(analysis.format)
                            append(" · ")
                            append(analysis.architecture)
                            append(" · ")
                        }
                        append(formatBytes(view.sizeBytes))
                        append(" · ")
                        append(formatTimestamp(view.analyzedAt))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                if (analysis != null) {
                    StatusPill(
                        RunReadinessEvaluator.compatibilityLabel(analysis),
                        Tone.WARNING,
                    )
                } else {
                    StatusPill("Analysis failed", Tone.DANGER)
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "Delete saved analysis",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(4.dp))
        }
    }
}
