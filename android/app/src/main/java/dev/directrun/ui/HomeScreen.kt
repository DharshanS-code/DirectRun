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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
    val recent = viewModel.analyses.take(3)

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 14.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "DirectRun",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "Windows executable inspector",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                    )
                }
                Text(
                    "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = TabularFigures,
                    ),
                    color = Dusk.Muted,
                )
            }
        }

        item {
            Reveal {
                Column {
                    Text(
                        "Inspect first.\nNever pretend.",
                        style = MaterialTheme.typography.displaySmall,
                        color = Dusk.Ink,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Read a Windows executable without running it. " +
                            "Store a verified runtime package without promising a launch.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Dusk.Ink2,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onPickExecutable,
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Analyze EXE")
                        }
                        OutlinedButton(
                            onClick = viewModel::quickRun,
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.small,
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
        }

        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .glassSurface()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Text(
                    "On this device",
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
                Spacer(Modifier.height(4.dp))
                TallyRow(
                    label = "Saved inspections",
                    value = viewModel.analyses.size.toString(),
                )
                TallyRow(
                    label = "Runtime packages",
                    value = viewModel.installedPackages.size.toString(),
                )
                TallyRow(
                    label = "Free app storage",
                    value = viewModel.storage?.let { formatBytes(it.freeBytes) } ?: "--",
                    tone = Tone.POSITIVE,
                )
            }
        }

        item {
            SectionCard(
                title = "What works today",
                subtitle = "Stated plainly, with no invented compatibility.",
            ) {
                CapabilityRow(
                    title = "PE inspection",
                    value = "Read-only",
                    detail = "Headers, sections, imported DLLs and symbols. The file is never executed.",
                    tone = Tone.POSITIVE,
                )
                CapabilityRow(
                    title = "Runtime packages",
                    value = "Verified",
                    detail = "Manifest validation, SHA-256 checks and an atomic install in private storage.",
                    tone = Tone.POSITIVE,
                )
                CapabilityRow(
                    title = "Windows execution",
                    value = "Blocked",
                    detail = "No Wine engine, no CPU translator and no display bridge in this build.",
                    tone = Tone.DANGER,
                    showRule = false,
                )
            }
        }

        if (recent.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Recent inspections",
                    actionLabel = "View all",
                    onAction = { viewModel.selectTab(Tab.LIBRARY) },
                )
            }
            items(recent, key = { it.id }) { view ->
                AnalysisRow(
                    view = view,
                    onClick = { viewModel.openAnalysis(view) },
                )
            }
        }

        item {
            SectionCard(
                title = "Device snapshot",
                subtitle = "Collected from documented Android APIs.",
                trailing = {
                    TextButton(onClick = viewModel::openDeviceReport) {
                        Text("Details", color = Dusk.Accent)
                    }
                },
            ) {
                val report = viewModel.deviceReport
                if (report == null) {
                    Text(
                        "Collecting device information.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                    )
                } else {
                    LedgerRow("Device", report.valueOf("Device") ?: "Unknown")
                    LedgerRow("Android", report.valueOf("Android") ?: "Unknown")
                    LedgerRow(
                        "ABIs",
                        report.valueOf("Supported ABIs") ?: "Unknown",
                        mono = true,
                    )
                    LedgerRow("RAM", report.valueOf("RAM") ?: "Unknown")
                    LedgerRow(
                        "Vulkan hardware",
                        report.valueOf("Vulkan hardware") ?: "Unknown",
                        showRule = false,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Graphics feature flags are not a promise of driver compatibility.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                    )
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
                action = {
                    TextButton(onClick = { viewModel.selectTab(Tab.RUNTIME) }) {
                        Text("Open runtime manager", color = Dusk.Apricot)
                    }
                },
            )
        }

        item {
            Text(
                "DirectRun never uploads files, never requests root, and never reports " +
                    "an execution result that did not happen.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
                textAlign = TextAlign.Start,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun CapabilityRow(
    title: String,
    value: String,
    detail: String,
    tone: Tone,
    showRule: Boolean = true,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(3.dp))
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
            }
            Spacer(Modifier.width(12.dp))
            StatusWord(value, tone)
        }
        if (showRule) {
            HorizontalDivider(thickness = Dp.Hairline, color = Dusk.GlassRule)
        }
    }
}
