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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhoneAndroid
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
            containerColor = Dusk.Paper2,
            titleContentColor = Dusk.Ink,
            textContentColor = Dusk.Ink2,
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
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            ScreenHeader(
                title = "Settings",
                subtitle = "Controls, storage, diagnostics and safety boundaries.",
            )
        }

        item {
            SectionCard(
                title = "Application",
                subtitle = "Honest capability reporting is a feature.",
            ) {
                LedgerRow("Version", BuildConfig.VERSION_NAME)
                LedgerRow("Build code", BuildConfig.VERSION_CODE.toString())
                LedgerRow("Mode", "Static analyzer and package manager")
                LedgerRow("Execution", "Blocked", tone = Tone.DANGER)
                LedgerRow("Minimum Android API", "26")
                LedgerRow("Supported ABI", "arm64-v8a", mono = true, showRule = false)
            }
        }

        item {
            SectionCard(
                title = "Storage",
                subtitle = "App-private directories only.",
            ) {
                val snapshot = viewModel.storage
                LedgerRow(
                    "Runtime package files",
                    snapshot?.let { formatBytes(it.packageBytes) } ?: "--",
                )
                LedgerRow(
                    "Temporary cache",
                    snapshot?.let { formatBytes(it.cacheBytes) } ?: "--",
                )
                LedgerRow(
                    "Free app storage",
                    snapshot?.let { formatBytes(it.freeBytes) } ?: "--",
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = viewModel::clearCache,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(
                        Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Clear temporary cache")
                }
            }
        }

        item {
            SectionCard(
                title = "Execution engine",
                subtitle = "Rust host, plan only. It refuses every launch.",
            ) {
                val probe = viewModel.engineProbe
                if (probe == null) {
                    Text(
                        "Probe unavailable. The native engine library is not present in " +
                            "this build, so no host facts can be reported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                    )
                } else {
                    LedgerRow("Host architecture", probe.architecture, mono = true)
                    LedgerRow("Kernel", probe.kernel, mono = true)
                    LedgerRow("Page size", "${probe.pageSize} B")
                    LedgerRow("CPU cores", probe.cpuCores.toString())
                    LedgerRow("seccomp mode", probe.seccompMode.toString())
                    LedgerRow(
                        "No new privileges",
                        if (probe.noNewPrivs) "Set" else "Not set",
                    )
                    LedgerRow(
                        "ASIMD",
                        if (probe.hasFpAsimd) "Reported" else "Not reported",
                    )
                    LedgerRow(
                        "Engine version",
                        probe.engineVersion,
                        mono = true,
                        showRule = false,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Probe values are read from the kernel and /proc. They are not a " +
                            "compatibility promise.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Muted,
                    )
                }
            }
        }

        item {
            SectionCard(
                title = "Data and privacy",
                subtitle = "No telemetry; network access is limited to package downloads.",
            ) {
                NoteLines(
                    listOf(
                        "The only permission is INTERNET, used when you start an HTTPS package download.",
                        "No background requests, accounts, or remote logging.",
                        "Selected executables are opened read-only and never copied into history.",
                        "Analysis history stores parsed metadata only.",
                        "Diagnostics exclude file names and package contents.",
                        "There is no account, cloud sync, or remote logging.",
                    )
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = viewModel::exportDiagnostics,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = null,
                            tint = Dusk.Accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Export diagnostics", color = Dusk.Accent)
                    }
                    TextButton(
                        onClick = { confirmClear = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Clear history", color = Dusk.Muted)
                    }
                }
            }
        }

        item {
            SectionCard(title = "Device information") {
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
                subtitle = "Enforced by design, not by good intentions.",
            ) {
                NoteLines(
                    listOf(
                        "No root access is requested or used.",
                        "No shell command is executed from the app.",
                        "Executables are treated as untrusted input.",
                        "PE parsing is bounds-checked and fuzz-tested in CI.",
                        "Package extraction refuses path traversal and undeclared files.",
                        "Run readiness never returns a fabricated success.",
                    )
                )
            }
        }

        item {
            InfoBanner(
                title = "Execution roadmap",
                message = "Phase 4 groundwork is in place: a Rust host probe and a launch " +
                    "plan evaluator that refuses every launch. A working Run still needs a " +
                    "reproducible Wine build, a CPU translator for x86 files, and a pass on " +
                    "a physical, unrooted ARM64 device.",
                tone = Tone.WARNING,
            )
        }

        item {
            Button(
                onClick = onAddExecutable,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Analyze another executable")
            }
        }

        item {
            Text(
                "DirectRun is open source. See the repository for licenses and the " +
                    "package format design.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
        }
    }
}

@Composable
private fun NoteLines(lines: List<String>) {
    lines.forEach { line ->
        Row(
            verticalAlignment = androidx.compose.ui.Alignment.Top,
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            Text(
                "—",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Rule,
            )
            Spacer(Modifier.width(9.dp))
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Ink2,
            )
        }
    }
}
