@file:OptIn(ExperimentalLayoutApi::class)

package dev.directrun.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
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

private val analysisTabs = listOf("Overview", "Sections", "Imports", "Notes")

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

    var tab by rememberSaveable(view.id) { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    val analysis = (view.outcome as? AnalysisOutcome.Success)?.analysis
    val failure = (view.outcome as? AnalysisOutcome.Failure)?.message

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Dusk.Paper2,
            titleContentColor = Dusk.Ink,
            textContentColor = Dusk.Ink2,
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
                ) { Text("Delete", color = Dusk.DuskRose) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Cancel", color = Dusk.Muted)
                }
            },
        )
    }

    OverlayScaffold(
        title = view.name,
        subtitle = "${formatBytes(view.sizeBytes)}, ${formatTimestamp(view.analyzedAt)}",
        onBack = onBack,
        actions = {
            IconButton(onClick = { viewModel.exportAnalysis(view) }) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = "Export JSON report",
                    tint = Dusk.Ink,
                )
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = "Delete saved report",
                    tint = Dusk.Ink,
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (analysis != null) {
                            StatusWord("Parsed read-only", Tone.POSITIVE)
                            StatusWord(
                                RunReadinessEvaluator.compatibilityLabel(analysis),
                                Tone.WARNING,
                            )
                        } else {
                            StatusWord("Parse failed", Tone.DANGER)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (analysis != null) {
                            "${analysis.architecture}, ${analysis.format}"
                        } else {
                            "The file could not be parsed"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (analysis != null) {
                            "${analysis.subsystemName} subsystem, " +
                                "${analysis.sectionCount} sections, " +
                                "${analysis.importedDllCount} imported DLLs"
                        } else {
                            failure ?: "Unknown analyzer error."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Dusk.Muted,
                    )
                }
            }

            if (analysis != null) {
                item {
                    RuledTabs(
                        labels = analysisTabs,
                        selectedIndex = tab,
                        onSelect = { tab = it },
                    )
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
                    )
                }
                item {
                    Button(
                        onClick = { viewModel.dismissOverlay() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                    ) {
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
        ) {
            InfoBanner(
                title = "Launching is blocked",
                message = "This build has no Windows API layer. The readiness screen " +
                    "lists every missing component instead of pretending.",
                tone = Tone.DANGER,
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { viewModel.openRunPreflight(view) },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Run EXE readiness check")
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "The executable will not be launched at any point.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
        }
    }

    item {
        SectionCard(
            title = "At a glance",
            subtitle = "Counts read from the PE headers. Nothing was loaded.",
        ) {
            TallyRow("Sections", analysis.sectionCount.toString())
            TallyRow("Imported DLLs", analysis.importedDllCount.toString())
            TallyRow("Imported symbols", analysis.importedSymbolCount.toString())
            LedgerRow("Format", analysis.format)
            LedgerRow("Architecture", analysis.architecture)
            LedgerRow(
                "Subsystem",
                if (analysis.isGuiSubsystem) {
                    "GUI"
                } else if (analysis.isConsoleSubsystem) {
                    "Console"
                } else {
                    analysis.subsystemName
                },
                showRule = false,
            )
        }
    }

    item {
        SectionCard(title = "PE metadata") {
            LedgerRow(
                "Machine",
                "0x${analysis.machine.toString(16).uppercase(Locale.US)}",
                mono = true,
            )
            LedgerRow("Image base", analysis.imageBase, mono = true)
            LedgerRow(
                "Characteristics",
                "0x${analysis.characteristics.toString(16).uppercase(Locale.US)}",
                mono = true,
            )
            LedgerRow("File size", formatBytes(analysis.fileSize))
            LedgerRow(
                "Subsystem value",
                analysis.subsystem.toString(),
                showRule = false,
            )
        }
    }

    if (analysis.imports.isNotEmpty()) {
        item {
            SectionCard(
                title = "Import summary",
                subtitle = "Static imports only. Dynamic loading is invisible here.",
            ) {
                analysis.imports.take(6).forEach { imported ->
                    LedgerRow(
                        imported.dll,
                        "${imported.functions.size} symbols" +
                            if (imported.truncated) ", truncated" else "",
                    )
                }
                if (analysis.imports.size > 6) {
                    Text(
                        "${analysis.imports.size - 6} more DLLs are listed in the " +
                            "Imports tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                        modifier = Modifier.padding(top = 8.dp),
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
        )
    }
    if (analysis.sections.isEmpty()) {
        item {
            EmptyPanel(
                title = "No sections reported",
                message = "The parser returned no section entries for this file.",
            )
        }
    } else {
        itemsIndexed(
            analysis.sections,
            key = { index, _ -> "section-$index" },
            contentType = { _, _ -> "section" },
        ) { index, section ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .glassSurface()
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        section.name.ifBlank { "(unnamed)" },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "#${index + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = TabularFigures,
                        ),
                        color = Dusk.Muted,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LedgerRow("Virtual address", hex(section.virtualAddress), mono = true)
                LedgerRow("Virtual size", formatBytes(section.virtualSize))
                LedgerRow("Raw size", formatBytes(section.rawSize), showRule = false)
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
        )
    }
    if (analysis.imports.isEmpty()) {
        item {
            EmptyPanel(
                title = "No static imports",
                message = "The import directory is empty or could not be parsed. This " +
                    "does not prove the executable has no dependencies.",
            )
        }
    } else {
        itemsIndexed(
            analysis.imports,
            key = { index, _ -> "import-$index" },
            contentType = { _, _ -> "import" },
        ) { _, imported ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .glassSurface()
                    .padding(16.dp),
            ) {
                Text(
                    imported.dll,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${imported.functions.size} static symbols" +
                        if (imported.truncated) ", list truncated" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
                Spacer(Modifier.height(10.dp))
                if (imported.functions.isEmpty()) {
                    Text(
                        "No function names were recovered for this DLL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        imported.functions.take(MAX_FUNCTIONS_SHOWN).forEach { function ->
                            Text(
                                function,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = Dusk.Ink2,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Dusk.Paper3)
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (imported.functions.size > MAX_FUNCTIONS_SHOWN) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "${imported.functions.size - MAX_FUNCTIONS_SHOWN} more symbols " +
                                "are omitted from this view.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Dusk.Muted,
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
        SectionCard(title = "Parser warnings") {
            if (analysis.warnings.isEmpty()) {
                Text(
                    "The parser reported no warnings. This is not a safety verdict.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
            } else {
                analysis.warnings.forEachIndexed { index, warning ->
                    if (index > 0) {
                        Spacer(Modifier.height(8.dp))
                    }
                    StatusWord(warning, Tone.WARNING, maxLines = Int.MAX_VALUE)
                }
            }
        }
    }
    item {
        SectionCard(title = "Limits of this report") {
            listOf(
                "Analysis is static and read-only; the file was never executed.",
                "Imports loaded dynamically at runtime are not listed.",
                "No compatibility percentage or performance prediction is made.",
                "A valid PE header does not make a file safe or trustworthy.",
            ).forEachIndexed { index, line ->
                if (index > 0) {
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Ink2,
                )
            }
        }
    }
    item {
        Button(
            onClick = { viewModel.exportAnalysis(view) },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
        ) {
            Icon(
                Icons.Rounded.Download,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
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
            title = "No analysis selected",
            message = "Open an inspection from the library.",
            actionLabel = "Back",
            onAction = onBack,
        )
    }
}
