package dev.directrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.BuildConfig
import dev.directrun.Tab
import dev.directrun.core.device.formatBytes

@Composable
fun HomeScreen(
    viewModel: AppViewModel,
    onPickExecutable: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 18.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "D",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("DirectRun", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Windows executable inspector",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill("v${BuildConfig.VERSION_NAME}", Tone.ACCENT)
            }
        }

        item {
            GradientHero {
                StatusPill("Analyzer + package manager", Tone.POSITIVE)
                Spacer(Modifier.height(14.dp))
                Text(
                    "Inspect first.\nNever pretend.",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "DirectRun reads PE headers, sections and imports without running " +
                        "the file. Runtime packages can be imported, hash-verified and " +
                        "managed in app-private storage.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onPickExecutable, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Analyze EXE")
                    }
                    FilledTonalButton(
                        onClick = viewModel::quickRun,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Run EXE")
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(
                    label = "Saved analyses",
                    value = viewModel.analyses.size.toString(),
                    icon = Icons.Rounded.Insights,
                    tone = Tone.INFO,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Runtime packages",
                    value = viewModel.installedPackages.size.toString(),
                    icon = Icons.Rounded.Layers,
                    tone = Tone.ACCENT,
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = "Free storage",
                    value = viewModel.storage?.let { formatBytes(it.freeBytes) } ?: "--",
                    icon = Icons.Rounded.Storage,
                    tone = Tone.POSITIVE,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            SectionCard(
                title = "What works today",
                subtitle = "Stated plainly, with no invented compatibility.",
                icon = Icons.Rounded.Security,
            ) {
                CapabilityLine(
                    icon = Icons.Rounded.CheckCircle,
                    title = "PE inspection",
                    detail = "Headers, sections, imported DLLs and functions, read-only.",
                    tone = Tone.POSITIVE,
                )
                Spacer(Modifier.height(10.dp))
                CapabilityLine(
                    icon = Icons.Rounded.CheckCircle,
                    title = "Runtime package management",
                    detail = "Manifest validation, SHA-256 verification, atomic install.",
                    tone = Tone.POSITIVE,
                )
                Spacer(Modifier.height(10.dp))
                CapabilityLine(
                    icon = Icons.Rounded.Block,
                    title = "Windows execution",
                    detail = "Blocked. No Wine engine, no CPU translator, no display bridge.",
                    tone = Tone.DANGER,
                )
            }
        }

        if (viewModel.analyses.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recent inspections",
                    actionLabel = "View all",
                    onAction = { viewModel.selectTab(Tab.LIBRARY) },
                )
            }
            items(viewModel.analyses.take(3).size) { index ->
                val view = viewModel.analyses[index]
                AnalysisCard(view = view, onClick = { viewModel.openAnalysis(view) })
            }
        }

        item {
            SectionCard(
                title = "Device snapshot",
                subtitle = "Collected from documented Android APIs.",
                icon = Icons.Rounded.PhoneAndroid,
                trailing = {
                    TextButton(onClick = viewModel::openDeviceReport) {
                        Text("Details")
                    }
                },
            ) {
                val report = viewModel.deviceReport
                if (report == null) {
                    Text(
                        "Collecting device information...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    KeyValueRow("Device", report.valueOf("Device") ?: "Unknown")
                    KeyValueRow("Android", report.valueOf("Android") ?: "Unknown")
                    KeyValueRow("ABIs", report.valueOf("Supported ABIs") ?: "Unknown")
                    KeyValueRow("RAM", report.valueOf("RAM") ?: "Unknown")
                    KeyValueRow("Vulkan", report.valueOf("Vulkan hardware") ?: "Unknown")
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Rounded.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Graphics feature flags are not a promise of driver compatibility.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            InfoBanner(
                title = "Reality check",
                message = "Run EXE opens a readiness checklist. Every launch stays " +
                    "blocked until a real Windows API layer and, for x86 files, a CPU " +
                    "translator exist and pass physical-device testing.",
                tone = Tone.WARNING,
                icon = Icons.Rounded.Warning,
                action = {
                    TextButton(onClick = { viewModel.selectTab(Tab.RUNTIME) }) {
                        Text("Open runtime manager")
                    }
                },
            )
        }

        item {
            Text(
                "DirectRun never uploads files, never requests root, and never reports " +
                    "an execution result that did not happen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun CapabilityLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    tone: Tone,
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            icon,
            contentDescription = null,
            tint = tone.contentColor(),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
