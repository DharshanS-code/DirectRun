package dev.directrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.core.device.CapabilityCategory
import dev.directrun.core.device.DeviceReport

@Composable
fun DeviceScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
) {
    val report = viewModel.deviceReport

    OverlayScaffold(
        title = "Device report",
        subtitle = "Documented Android APIs only",
        onBack = onBack,
        actions = {
            IconButton(onClick = viewModel::refreshAll) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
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
                    StatusPill("Read-only inspection", Tone.INFO)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        report?.valueOf("Device") ?: "Collecting...",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        report?.valueOf("Android") ?: "Waiting for device information.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(16.dp).height(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "ABIs: ${report?.valueOf("Supported ABIs") ?: "Unknown"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (report == null) {
                item {
                    EmptyPanel(
                        icon = Icons.Rounded.Info,
                        title = "No device information yet",
                        message = "Pull to refresh or tap the refresh action.",
                    )
                }
            } else {
                report.categories.forEach { category ->
                    item(key = "category-$category") {
                        CategoryCard(report = report, category = category)
                    }
                }
            }

            item {
                InfoBanner(
                    title = "What these values mean",
                    message = "These are feature flags and API values, not a benchmark. " +
                        "A reported Vulkan feature does not prove that a particular GPU " +
                        "driver will run a Windows application correctly.",
                    tone = Tone.WARNING,
                    icon = Icons.Rounded.Info,
                )
            }

            item {
                Button(
                    onClick = viewModel::exportDiagnostics,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Export diagnostics JSON")
                }
            }

            item {
                Text(
                    "Diagnostics exclude file names, executable contents, and package " +
                        "bytes. Device model strings are included for support purposes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CategoryCard(report: DeviceReport, category: String) {
    SectionCard(
        title = category,
        icon = categoryIcon(category),
    ) {
        report.categoryRows(category).forEach { row ->
            KeyValueRow(
                row.label,
                row.value,
                mono = row.label.contains("ABI") || row.label == "Security patch",
            )
        }
    }
}

private fun categoryIcon(category: String): ImageVector = when (category) {
    CapabilityCategory.SYSTEM -> Icons.Rounded.PhoneAndroid
    CapabilityCategory.MEMORY -> Icons.Rounded.Memory
    CapabilityCategory.GRAPHICS -> Icons.Rounded.Palette
    CapabilityCategory.STORAGE -> Icons.Rounded.Storage
    CapabilityCategory.THERMAL -> Icons.Rounded.Thermostat
    else -> Icons.Rounded.Tune
}
