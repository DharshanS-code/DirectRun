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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.ui.text.font.FontFamily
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
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("Cancel") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Runtime manager", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Verified files in app-private storage. Never executed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill("${viewModel.installedPackages.size} package(s)", Tone.ACCENT)
            }
        }

        item {
            GradientHero {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill("SHA-256 verified", Tone.POSITIVE, icon = Icons.Rounded.VerifiedUser)
                    Spacer(Modifier.width(8.dp))
                    StatusPill("Signatures unverified", Tone.WARNING)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Import a package.\nIt still will not run.",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Package installation checks the manifest, file list, paths and " +
                        "hashes. It does not provide the Windows API layer that execution " +
                        "requires.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = onPickPackage, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Import .drp package")
                }
            }
        }

        item {
            SectionCard(
                title = "Storage",
                subtitle = "Only app-private directories are counted.",
                icon = Icons.Rounded.Storage,
                trailing = {
                    TextButton(onClick = viewModel::clearCache) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Clear cache")
                    }
                },
            ) {
                val snapshot = viewModel.storage
                KeyValueRow("Runtime packages", snapshot?.let { formatBytes(it.packageBytes) } ?: "--")
                KeyValueRow("Temporary cache", snapshot?.let { formatBytes(it.cacheBytes) } ?: "--")
                KeyValueRow("Free app storage", snapshot?.let { formatBytes(it.freeBytes) } ?: "--")
            }
        }

        item {
            InfoBanner(
                title = "No execution engine",
                message = "DirectRun 0.2 can store verified runtime files, but nothing in " +
                    "this build maps Windows system calls, translates x86 code, or creates " +
                    "a Windows window. Activating a package changes a pointer only.",
                tone = Tone.DANGER,
                icon = Icons.Rounded.Lock,
            )
        }

        if (viewModel.installedPackages.isEmpty()) {
            item {
                EmptyPanel(
                    icon = Icons.Rounded.Layers,
                    title = "No runtime packages",
                    message = "Import a schema-v1 .drp package to inspect and verify its " +
                        "declared contents.",
                    actionLabel = "Import package",
                    onAction = onPickPackage,
                )
            }
        } else {
            items(viewModel.installedPackages, key = { "${it.manifest.id}@${it.manifest.version}" }) { pkg ->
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
                icon = Icons.Rounded.Info,
            ) {
                listOf(
                    "A .drp file is a ZIP with manifest.json plus declared component files.",
                    "Every component declares a byte size and SHA-256 digest.",
                    "Undeclared files, unsafe paths and size mismatches are rejected.",
                    "Installation is staged and renamed into place, with previous-version tracking.",
                    "A signature block may be present, but DirectRun does not verify it yet.",
                ).forEach { line ->
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
                        Text("•", color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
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
            Text(
                "Failure to verify is reported as an error. There is no fallback install " +
                    "path and no silent acceptance of corrupted files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        icon = Icons.Rounded.Layers,
        trailing = {
            when {
                pkg.active -> StatusPill("ACTIVE", Tone.POSITIVE)
                pkg.previous -> StatusPill("PREVIOUS", Tone.NEUTRAL)
                else -> Unit
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPill(manifest.architecture, Tone.INFO)
            StatusPill(manifest.engine, Tone.ACCENT)
            if (manifest.signature == null) {
                StatusPill("Unsigned", Tone.WARNING)
            } else {
                StatusPill("Signature unverified", Tone.WARNING)
            }
        }
        Spacer(Modifier.height(10.dp))
        KeyValueRow("ABI", manifest.abi, mono = true)
        KeyValueRow("Minimum Android API", manifest.minAndroidSdk.toString())
        KeyValueRow("Components", manifest.components.size.toString())
        KeyValueRow("Declared size", formatBytes(manifest.totalBytes))
        KeyValueRow("Installed", formatTimestamp(pkg.installedAt))
        if (pkg.sourceName.isNotBlank()) {
            KeyValueRow("Source name", pkg.sourceName)
        }
        if (manifest.publisher != null) {
            KeyValueRow("Publisher (self-declared)", manifest.publisher)
        }
        if (manifest.notes != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                manifest.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = FontFamily.Default,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onVerify) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Verify")
            }
            TextButton(onClick = onActivate, enabled = pkg.previous) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Activate")
            }
            TextButton(onClick = onRemove) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
