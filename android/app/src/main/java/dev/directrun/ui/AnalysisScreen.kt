@file:OptIn(ExperimentalLayoutApi::class)

package dev.directrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.core.analysis.AnalysisView
import dev.directrun.core.device.formatBytes
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.pe.PeAnalysis
import dev.directrun.core.readiness.RunReadinessEvaluator
import dev.directrun.core.util.formatTimestamp
import java.util.Locale

@Composable
fun AnalysisScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
) {
    val view = viewModel.currentAnalysis
    if (view == null) {
        EmptyAnalysis(onBack)
        return
    }

    var tab by rememberSaveable(view.id) { mutableStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    val analysis = (view.outcome as? AnalysisOutcome.Success)?.analysis
    val failure = (view.outcome as? AnalysisOutcome.Failure)?.message

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this saved report?") },
            text = {
                Text(
                    "The saved metadata for ${view.name} will be removed. " +
                        "The original file is not touched."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.deleteAnalysis(view)
                        onBack()
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    OverlayScaffold(
        title = view.name,
        subtitle = "${formatBytes(view.sizeBytes)} · ${formatTimestamp(view.analyzedAt)}",
        onBack = onBack,
        actions = {
            IconButton(onClick = { viewModel.exportAnalysis(view) }) {
                Icon(Icons.Rounded.Download, contentDescription = "Export JSON report")
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete saved report")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                GradientHero {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(
                            if (analysis != null) "Parsed read-only" else "Parse failed",
                            if (analysis != null) Tone.POSITIVE else Tone.DANGER,
                            icon = if (analysis != null) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Error
                            },
                        )
                        Spacer(Modifier.width(8.dp))
                        if (analysis != null) {
                            StatusPill(
                                RunReadinessEvaluator.compatibilityLabel(analysis),
                                Tone.WARNING,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (analysis != null) {
                            "${analysis.architecture} · ${analysis.format}"
                        } else {
                            "The file could not be parsed"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (analysis != null) {
                            "${analysis.subsystemName} subsystem · " +
                                "${analysis.sectionCount} sections · " +
                                "${analysis.importedDllCount} imported DLLs"
                        } else {
                            failure ?: "Unknown analyzer error."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (analysis != null) {
                item {
                    TabRow(
                        selectedTabIndex = tab,
                        containerColor = MaterialTheme.colorScheme.background,
                    ) {
                        listOf("Overview", "Sections", "Imports", "Notes").forEachIndexed { index, label ->
                            Tab(
                                selected = tab == index,
                                onClick = { tab = index },
                                text = { Text(label, style = MaterialTheme.typography.labelLarge) },
                            )
                        }
                    }
                }

                when (tab) {
                    0 -> overviewContent(viewModel, view, analysis)
                    1 -> sectionsContent(analysis)
                    2 -> importsContent(analysis)
                    else -> notesContent(viewModel, view, analysis)
                }
            } else {
                item {
                    InfoBanner(
                        title = "No execution or compatibility result exists",
                        message = "A failed parse means DirectRun cannot describe this " +
                            "file. Check that it is a Windows PE executable and try again.",
                        tone = Tone.DANGER,
                        icon = Icons.Rounded.Error,
                    )
                }
                item {
                    Button(
                        onClick = { viewModel.dismissOverlay() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Back to library")
                    }
                }
            }
        }
    }
}

private fun LazyListScope.overviewContent(
    viewModel: AppViewModel,
    view: AnalysisView,
    analysis: PeAnalysis,
) {
    item {
        SectionCard(
            title = "Run readiness",
            subtitle = "A preflight check, not an execution.",
            icon = Icons.Rounded.PlayArrow,
        ) {
            InfoBanner(
                title = "Launching is blocked",
                message = "This build has no Windows execution engine. The readiness " +
                    "screen lists every missing component instead of pretending.",
                tone = Tone.DANGER,
                icon = Icons.Rounded.Block,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { viewModel.openRunPreflight(view) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Run EXE readiness check")
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "The executable will not be launched at any point.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                "Format",
                analysis.format,
                Icons.Rounded.Description,
                Tone.INFO,
                Modifier.weight(1f),
            )
            StatTile(
                "Architecture",
                analysis.architecture,
                Icons.Rounded.Memory,
                Tone.ACCENT,
                Modifier.weight(1f),
            )
            StatTile(
                "Sections",
                analysis.sectionCount.toString(),
                Icons.Rounded.Layers,
                Tone.POSITIVE,
                Modifier.weight(1f),
            )
        }
    }

    item {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(
                "Imported DLLs",
                analysis.importedDllCount.toString(),
                Icons.Rounded.Code,
                Tone.INFO,
                Modifier.weight(1f),
            )
            StatTile(
                "Imported symbols",
                analysis.importedSymbolCount.toString(),
                Icons.Rounded.Code,
                Tone.ACCENT,
                Modifier.weight(1f),
            )
            StatTile(
                "Subsystem",
                if (analysis.isGuiSubsystem) "GUI" else if (analysis.isConsoleSubsystem) "Console" else analysis.subsystemName,
                Icons.Rounded.Info,
                Tone.NEUTRAL,
                Modifier.weight(1f),
            )
        }
    }

    item {
        SectionCard(title = "PE metadata", icon = Icons.Rounded.Description) {
            KeyValueRow("Machine", "0x${analysis.machine.toString(16).uppercase(Locale.US)}", mono = true)
            KeyValueRow("Image base", analysis.imageBase, mono = true)
            KeyValueRow(
                "Characteristics",
                "0x${analysis.characteristics.toString(16).uppercase(Locale.US)}",
                mono = true,
            )
            KeyValueRow("File size", formatBytes(analysis.fileSize))
            KeyValueRow("Subsystem value", analysis.subsystem.toString())
        }
    }

    if (analysis.imports.isNotEmpty()) {
        item {
            SectionCard(
                title = "Import summary",
                subtitle = "Static imports only. Dynamic loading is invisible here.",
                icon = Icons.Rounded.Code,
            ) {
                analysis.imports.take(6).forEach { imported ->
                    KeyValueRow(
                        imported.dll,
                        "${imported.functions.size} symbol(s)" +
                            if (imported.truncated) " · truncated" else "",
                    )
                }
                if (analysis.imports.size > 6) {
                    Text(
                        "+${analysis.imports.size - 6} more DLL(s) in the Imports tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (analysis.warnings.isNotEmpty()) {
        item {
            InfoBanner(
                title = "${analysis.warnings.size} parser warning(s)",
                message = analysis.warnings.first(),
                tone = Tone.WARNING,
                icon = Icons.Rounded.Warning,
            )
        }
    }
}

private fun LazyListScope.sectionsContent(analysis: PeAnalysis) {
    item {
        InfoBanner(
            title = "Section table",
            message = "Addresses are virtual addresses from the PE optional header. " +
                "Raw sizes describe bytes present in the file; nothing is loaded.",
            tone = Tone.INFO,
            icon = Icons.Rounded.Info,
        )
    }
    if (analysis.sections.isEmpty()) {
        item {
            EmptyPanel(
                icon = Icons.Rounded.Layers,
                title = "No sections reported",
                message = "The parser returned no section entries for this file.",
            )
        }
    } else {
        itemsIndexed(analysis.sections) { index, section ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            contentColor = MaterialTheme.colorScheme.primary,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                "#${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            section.name.ifBlank { "(unnamed)" },
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    KeyValueRow(
                        "Virtual address",
                        hex(section.virtualAddress),
                        mono = true,
                    )
                    KeyValueRow("Virtual size", formatBytes(section.virtualSize))
                    KeyValueRow("Raw size", formatBytes(section.rawSize))
                }
            }
        }
    }
}

private fun LazyListScope.importsContent(analysis: PeAnalysis) {
    item {
        InfoBanner(
            title = "Static import table",
            message = "Only names in the import directory are listed. Calls resolved " +
                "at runtime with LoadLibrary or GetProcAddress are not discoverable " +
                "without running the file.",
            tone = Tone.INFO,
            icon = Icons.Rounded.Info,
        )
    }
    if (analysis.imports.isEmpty()) {
        item {
            EmptyPanel(
                icon = Icons.Rounded.Code,
                title = "No static imports",
                message = "The import directory is empty or could not be parsed. This " +
                    "does not prove the executable has no dependencies.",
            )
        }
    } else {
        itemsIndexed(analysis.imports) { _, imported ->
            SectionCard(
                title = imported.dll,
                subtitle = "${imported.functions.size} static symbol(s)" +
                    if (imported.truncated) " · list truncated" else "",
                icon = Icons.Rounded.Code,
            ) {
                if (imported.functions.isEmpty()) {
                    Text(
                        "No function names were recovered for this DLL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        imported.functions.take(MAX_FUNCTIONS_SHOWN).forEach { function ->
                            AssistChip(
                                onClick = {},
                                label = {
                                    Text(
                                        function,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    if (imported.functions.size > MAX_FUNCTIONS_SHOWN) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "+${imported.functions.size - MAX_FUNCTIONS_SHOWN} more symbol(s) " +
                                "omitted from this view.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.notesContent(
    viewModel: AppViewModel,
    view: AnalysisView,
    analysis: PeAnalysis,
) {
    item {
        SectionCard(title = "Parser warnings", icon = Icons.Rounded.Warning) {
            if (analysis.warnings.isEmpty()) {
                Text(
                    "The parser reported no warnings. This is not a safety verdict.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                analysis.warnings.forEach { warning ->
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
                        Icon(
                            Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = Tone.WARNING.contentColor(),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(warning, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    item {
        SectionCard(title = "Limits of this report", icon = Icons.Rounded.Info) {
            listOf(
                "Analysis is static and read-only; the file was never executed.",
                "Imports loaded dynamically at runtime are not listed.",
                "No compatibility percentage or performance prediction is made.",
                "A valid PE header does not make a file safe or trustworthy.",
            ).forEach { line ->
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    item {
        Button(
            onClick = { viewModel.exportAnalysis(view) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Export JSON report")
        }
    }
}

private fun hex(value: Long): String = String.format(Locale.US, "0x%X", value)

private const val MAX_FUNCTIONS_SHOWN = 60

@Composable
private fun EmptyAnalysis(onBack: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        EmptyPanel(
            icon = Icons.Rounded.Description,
            title = "No analysis selected",
            message = "Open an inspection from the library.",
            actionLabel = "Back",
            onAction = onBack,
        )
    }
}
