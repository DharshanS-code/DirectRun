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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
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
                Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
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
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Column {
                    StatusWord("Read-only inspection", Tone.INFO)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        report?.valueOf("Device") ?: "Collecting",
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        report?.valueOf("Android") ?: "Waiting for device information.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Dusk.Ink2,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "ABIs",
                            style = MaterialTheme.typography.bodySmall,
                            color = Dusk.Muted,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            report?.valueOf("Supported ABIs") ?: "Unknown",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = TabularFigures,
                            ),
                            color = Dusk.Ink,
                        )
                    }
                }
            }

            if (report == null) {
                item {
                    EmptyPanel(
                        title = "No device information yet",
                        message = "Tap refresh to collect the documented values again.",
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
                )
            }

            item {
                Button(
                    onClick = viewModel::exportDiagnostics,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text("Export diagnostics JSON")
                }
            }

            item {
                Text(
                    "Diagnostics exclude file names, executable contents, and package " +
                        "bytes. Device model strings are included for support purposes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
            }
        }
    }
}

@Composable
private fun CategoryCard(report: DeviceReport, category: String) {
    SectionCard(title = category) {
        val rows = report.categoryRows(category)
        rows.forEachIndexed { index, row ->
            LedgerRow(
                row.label,
                row.value,
                mono = row.label.contains("ABI") || row.label == "Security patch",
                showRule = index != rows.lastIndex,
            )
        }
    }
}
