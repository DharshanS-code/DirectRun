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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import dev.directrun.core.device.formatBytes
import dev.directrun.core.runtime.InstalledRuntimePackage
import dev.directrun.core.runtime.RuntimeManifest
import dev.directrun.core.util.formatTimestamp

@Composable
fun RuntimeScreen(
    viewModel: AppViewModel,
    onPickPackage: () -> Unit,
) {
    var pendingRemove by remember { mutableStateOf<InstalledRuntimePackage?>(null) }

    pendingRemove?.let { packageToRemove ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            containerColor = Dusk.Paper2,
            titleContentColor = Dusk.Ink,
            textContentColor = Dusk.Ink2,
            title = { Text("Remove package files?") },
            text = {
                Text(
                    "This deletes ${packageToRemove.manifest.id} " +
                        "${packageToRemove.manifest.version} and about " +
                        "${formatBytes(packageToRemove.manifest.totalBytes)} of app-private " +
                        "files. The original .drp file is not affected."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemove = null
                        viewModel.removePackage(packageToRemove)
                    }
                ) { Text("Remove", color = Dusk.DuskRose) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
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
                title = "Runtime manager",
                subtitle = "${viewModel.installedPackages.size} package(s) in " +
                    "app-private storage. Nothing is executed.",
            )
        }

        item {
            Column {
                Text(
                    "Import a package.\nIt still will not run.",
                    style = MaterialTheme.typography.displaySmall,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Installation verifies the manifest signature against a pinned key, " +
                        "then checks the file list, paths and hashes. It does not provide " +
                        "the Windows API layer that execution requires.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Dusk.Ink2,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatusWord("SHA-256 verified", Tone.POSITIVE)
                    StatusWord("Signed packages only", Tone.POSITIVE)
                }
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onPickPackage,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Import .drp package")
                }
            }
        }

        item {
            var downloadUrl by remember { mutableStateOf("") }
            SectionCard(
                title = "Download a signed package",
                subtitle = "HTTPS only. An interrupted download resumes from its .part file.",
            ) {
                OutlinedTextField(
                    value = downloadUrl,
                    onValueChange = { downloadUrl = it },
                    label = { Text("Package URL") },
                    singleLine = true,
                    enabled = viewModel.busy == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                val progress = viewModel.downloadProgress
                if (progress != null) {
                    Text(
                        progress.totalBytes?.let {
                            "Downloaded ${formatBytes(progress.bytesWritten)} of " +
                                formatBytes(it)
                        } ?: "Downloaded ${formatBytes(progress.bytesWritten)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Ink2,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = viewModel::cancelDownload,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                    ) { Text("Cancel download") }
                } else {
                    Button(
                        onClick = { viewModel.downloadAndInstall(downloadUrl) },
                        enabled = downloadUrl.isNotBlank() && viewModel.busy == null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                    ) { Text("Download and install") }
                }
            }
        }

        item {
            SectionCard(
                title = "Storage",
                subtitle = "Only app-private directories are counted.",
                trailing = {
                    TextButton(onClick = viewModel::clearCache) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            tint = Dusk.Muted,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Clear cache", color = Dusk.Accent)
                    }
                },
            ) {
                val snapshot = viewModel.storage
                LedgerRow(
                    "Runtime packages",
                    snapshot?.let { formatBytes(it.packageBytes) } ?: "--",
                )
                LedgerRow(
                    "Temporary cache",
                    snapshot?.let { formatBytes(it.cacheBytes) } ?: "--",
                )
                LedgerRow(
                    "Free app storage",
                    snapshot?.let { formatBytes(it.freeBytes) } ?: "--",
                    showRule = false,
                )
            }
        }

        item {
            InfoBanner(
                title = "No execution engine",
                message = "DirectRun 0.3 can store signed, verified runtime files, but this " +
                    "build does not map Windows system calls, translate x86 code, or create " +
                    "a Windows window. Activating a package changes a pointer only.",
                tone = Tone.DANGER,
            )
        }

        if (viewModel.installedPackages.isEmpty()) {
            item {
                EmptyPanel(
                    title = "No runtime packages",
                    message = "Import a schema-v1 .drp package to inspect and verify its " +
                        "declared contents.",
                    actionLabel = "Import package",
                    onAction = onPickPackage,
                )
            }
        } else {
            items(
                viewModel.installedPackages,
                key = { "${it.manifest.id}@${it.manifest.version}" },
            ) { pkg ->
                PackageCard(
                    pkg = pkg,
                    onVerify = { viewModel.verifyPackage(pkg) },
                    onActivate = { viewModel.rollbackPackage(pkg) },
                    onRemove = { pendingRemove = pkg },
                )
            }
        }

        item {
            SectionCard(
                title = "Package format",
                subtitle = "directrun.runtime-package/v1",
            ) {
                listOf(
                    "A .drp file is a ZIP with manifest.json plus declared component files.",
                    "Every component declares a byte size and SHA-256 digest.",
                    "Undeclared files, unsafe paths and size mismatches are rejected.",
                    "Installation is staged and renamed into place, with previous-version tracking.",
                    "The manifest carries an Ed25519 signature; only packages signed by a " +
                        "pinned key are installed.",
                ).forEachIndexed { index, line ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(vertical = 5.dp),
                    ) {
                        Text(
                            "${index + 1}.",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = TabularFigures,
                            ),
                            color = Dusk.Accent,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = Dusk.Ink2,
                        )
                    }
                }
            }
        }

        item {
            Text(
                "Failure to verify is reported as an error. There is no fallback install " +
                    "path and no silent acceptance of corrupted files.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
        }
    }
}

@Composable
private fun PackageCard(
    pkg: InstalledRuntimePackage,
    onVerify: () -> Unit,
    onActivate: () -> Unit,
    onRemove: () -> Unit,
) {
    val manifest: RuntimeManifest = pkg.manifest
    SectionCard(
        title = manifest.name,
        subtitle = "${manifest.id} ${manifest.version}",
        trailing = {
            when {
                pkg.active -> StatusWord("Active", Tone.POSITIVE)
                pkg.previous -> StatusWord("Previous", Tone.NEUTRAL)
                else -> Unit
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                manifest.architecture,
                style = MaterialTheme.typography.labelMedium,
                color = Dusk.Ink2,
            )
            Text(
                "engine: ${manifest.engine}",
                style = MaterialTheme.typography.labelMedium,
                color = Dusk.Ink2,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (pkg.signature.isTrusted) {
            StatusWord("Signed: ${pkg.signature.keyId}", Tone.POSITIVE)
        } else {
            StatusWord("Untrusted: ${pkg.signature.describe()}", Tone.DANGER)
        }
        Spacer(Modifier.height(12.dp))
        LedgerRow("ABI", manifest.abi, mono = true)
        LedgerRow("Minimum Android API", manifest.minAndroidSdk.toString())
        LedgerRow("Components", manifest.components.size.toString())
        LedgerRow("Declared size", formatBytes(manifest.totalBytes))
        LedgerRow("Installed", formatTimestamp(pkg.installedAt))
        if (pkg.sourceName.isNotBlank()) {
            LedgerRow("Source name", pkg.sourceName)
        }
        if (manifest.publisher != null) {
            LedgerRow("Publisher", manifest.publisher)
        }
        if (manifest.notes != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                manifest.notes,
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onVerify) {
                Icon(
                    Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = Dusk.Accent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text("Verify", color = Dusk.Accent)
            }
            TextButton(onClick = onActivate, enabled = pkg.previous) {
                Icon(
                    Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text("Activate")
            }
            TextButton(onClick = onRemove) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = null,
                    tint = Dusk.DuskRose,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text("Remove", color = Dusk.DuskRose)
            }
        }
    }
}
