package dev.directrun.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.directrun.AnalysisView
import dev.directrun.core.device.formatBytes
import dev.directrun.core.pe.AnalysisOutcome

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    recent: List<AnalysisView>,
    onImport: () -> Unit,
    onDevice: () -> Unit,
    onOpenRecent: (AnalysisView) -> Unit,
) {
    Scaffold(topBar = { TopAppBar(title = { Text("DirectRun") }) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Windows compatibility, analyzed first",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = "Import a Windows .exe to inspect its architecture, format, " +
                    "subsystem, sections, and static imports. Files stay on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onImport,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("Import Windows application")
            }
            OutlinedButton(
                onClick = onDevice,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("Device capabilities")
            }

            if (recent.isNotEmpty()) {
                Text("Recent analyses", style = MaterialTheme.typography.titleMedium)
                recent.forEach { view ->
                    RecentCard(view = view, onClick = { onOpenRecent(view) })
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "DirectRun v0.1 is an analyzer. It does not execute Windows " +
                    "applications yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentCard(view: AnalysisView, onClick: () -> Unit) {
    val summary = when (val outcome = view.outcome) {
        is AnalysisOutcome.Success ->
            "${outcome.analysis.architecture} · ${outcome.analysis.format} · " +
                outcome.analysis.subsystemName
        is AnalysisOutcome.Failure -> "Analysis failed"
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(view.name, style = MaterialTheme.typography.titleSmall)
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (view.sizeBytes > 0) {
                Text(
                    text = formatBytes(view.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
