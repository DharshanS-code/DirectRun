package dev.directrun.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.BuildConfig
import dev.directrun.core.device.formatBytes

@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    onAddExecutable: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear analysis history?") },
            text = {
                Text(
                    "Saved reports will be removed. Runtime package files and the " +
                        "original executables are not affected."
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
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text("Settings", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Controls, storage, diagnostics and safety boundaries.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard(
                title = "Application",
                subtitle = "Honest capability reporting is a feature.",
                icon = Icons.Rounded.Tune,
            ) {
                KeyValueRow("Version", BuildConfig.VERSION_NAME)
                KeyValueRow("Build code", BuildConfig.VERSION_CODE.toString())
                KeyValueRow("Mode", "Static analyzer + package manager")
                KeyValueRow("Execution engine", "Not integrated", tone = Tone.DANGER)
                KeyValueRow("Minimum Android API", "26")
                KeyValueRow("Supported ABI", "arm64-v8a", mono = true)
            }
        }

        item {
            SectionCard(
                title = "Storage",
                subtitle = "App-private directories only.",
                icon = Icons.Rounded.Storage,
            ) {
                val snapshot = viewModel.storage
                KeyValueRow("Runtime package files", snapshot?.let { formatBytes(it.packageBytes) } ?: "--")
                KeyValueRow("Temporary cache", snapshot?.let { formatBytes(it.cacheBytes) } ?: "--")
                KeyValueRow("Free app storage", snapshot?.let { formatBytes(it.freeBytes) } ?: "--")
                Spacer(Modifier.height(10.dp))
                Button(onClick = viewModel::clearCache, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Clear temporary cache")
                }
            }
        }

        item {
            SectionCard(
                title = "Data and privacy",
                subtitle = "No network permission and no telemetry.",
                icon = Icons.Rounded.Security,
            ) {
                listOf(
                    "The app manifest requests no internet permission.",
                    "Selected executables are opened read-only and never copied into history.",
                    "Analysis history stores parsed metadata only.",
                    "Diagnostics exclude file names and package contents.",
                    "There is no account, cloud sync, or remote logging.",
                ).forEach { line ->
                    BulletLine(line)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = viewModel::exportDiagnostics,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export diagnostics")
                    }
                    TextButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Clear history")
                    }
                }
            }
        }

        item {
            SectionCard(
                title = "Device information",
                icon = Icons.Rounded.PhoneAndroid,
            ) {
                ClickableRow(
                    title = "Open device report",
                    subtitle = "ABIs, memory, graphics flags, storage and thermal state",
                    onClick = viewModel::openDeviceReport,
                    leading = Icons.Rounded.PhoneAndroid,
                )
            }
        }

        item {
            SectionCard(
                title = "Safety boundaries",
                subtitle = "These are enforced by design, not by good intentions.",
                icon = Icons.Rounded.Security,
            ) {
                listOf(
                    "No root access is requested or used.",
                    "No shell command is executed from the app.",
                    "Executables are treated as untrusted input.",
                    "PE parsing is bounds-checked and fuzz-tested in CI.",
                    "Package extraction refuses path traversal and undeclared files.",
                    "Run readiness never returns a fabricated success.",
                ).forEach { line ->
                    BulletLine(line)
                }
            }
        }

        item {
            InfoBanner(
                title = "Execution roadmap",
                message = "Phase 4 requires a reproducible Wine build plus a CPU translator " +
                    "for x86 files, and it must pass on a physical, unrooted ARM64 device " +
                    "before Run is enabled. Until then, Run stays a diagnostic checklist.",
                tone = Tone.WARNING,
                icon = Icons.Rounded.Warning,
            )
        }

        item {
            Button(onClick = onAddExecutable, modifier = Modifier.fillMaxWidth()) {
                Text("Analyze another executable")
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "DirectRun is open source. See the repository for licenses and " +
                        "the package format design.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BulletLine(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.padding(vertical = 4.dp),
    ) {
        Text("•", color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
