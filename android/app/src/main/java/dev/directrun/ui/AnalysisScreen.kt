package dev.directrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.directrun.AnalysisView
import dev.directrun.core.device.formatBytes
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.pe.PeAnalysis
import dev.directrun.core.pe.PeImport

@Composable
fun AnalyzingScreen(fileName: String?, onCancel: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(20.dp))
        Text(
            text = fileName ?: "Selected file",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Reading PE headers and static imports…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onCancel) {
            Text("Cancel")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisScreen(
    view: AnalysisView,
    onBack: () -> Unit,
    onImportAnother: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Analysis") },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(view.name, style = MaterialTheme.typography.titleLarge)
            when (val outcome = view.outcome) {
                is AnalysisOutcome.Failure -> FailureContent(outcome.message, onImportAnother)
                is AnalysisOutcome.Success -> SuccessContent(view, outcome.analysis, onImportAnother)
            }
        }
    }
}

@Composable
private fun FailureContent(message: String, onImportAnother: () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Analysis failed", style = MaterialTheme.typography.titleMedium)
            Text(message, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "The file was inspected as untrusted input. It was never loaded " +
                    "or executed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Button(
        onClick = onImportAnother,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Text("Import another file")
    }
}

@Composable
private fun SuccessContent(
    view: AnalysisView,
    analysis: PeAnalysis,
    onImportAnother: () -> Unit,
) {
    val size = if (view.sizeBytes > 0) view.sizeBytes else analysis.fileSize
    Text(
        text = formatBytes(size),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Executable", style = MaterialTheme.typography.titleMedium)
            InfoRow("Architecture", analysis.architecture)
            InfoRow("PE format", analysis.format)
            InfoRow("Subsystem", analysis.subsystemName)
            InfoRow("Image base", analysis.imageBase)
            InfoRow("Sections", analysis.sectionCount.toString())
            InfoRow("Characteristics", "0x" + analysis.characteristics.toString(16).uppercase())
        }
    }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Compatibility status", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Not tested",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "DirectRun v0.1 analyzes files only. Running Windows applications " +
                    "is a later milestone and has not been validated on this device.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (analysis.sections.isNotEmpty()) {
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sections", style = MaterialTheme.typography.titleMedium)
                analysis.sections.forEach { section ->
                    Column {
                        Text(section.name.ifEmpty { "(unnamed)" },
                            style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "VA 0x${section.virtualAddress.toString(16).uppercase()} · " +
                                "virtual ${formatBytes(section.virtualSize.toLong())} · " +
                                "raw ${formatBytes(section.rawSize.toLong())}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Static imports", style = MaterialTheme.typography.titleMedium)
            if (analysis.imports.isEmpty()) {
                Text(
                    text = "No static import directory was found.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            analysis.imports.forEach { entry -> ImportBlock(entry) }
            Text(
                text = "This list covers the static import table only. Dependencies " +
                    "loaded at runtime with LoadLibrary or GetProcAddress are not visible. " +
                    "Listing a DLL does not mean DirectRun supports it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (analysis.warnings.isNotEmpty()) {
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Analyzer warnings", style = MaterialTheme.typography.titleMedium)
                analysis.warnings.forEach { warning ->
                    Text("• $warning", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    Button(
        onClick = onImportAnother,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Text("Import another file")
    }
}

@Composable
private fun ImportBlock(entry: PeImport) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = entry.dll,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${entry.functions.size} symbols",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val preview = if (entry.functions.isEmpty()) {
            "No named imports (this DLL may be imported by ordinal)."
        } else {
            val shown = entry.functions.take(40).joinToString(", ")
            val more = entry.functions.size - 40
            if (more > 0) "$shown (+$more more)" else shown
        }
        Text(
            text = preview,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
        if (entry.truncated) {
            Text(
                text = "Symbol list was truncated by the analyzer.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1.2f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
        )
    }
}
