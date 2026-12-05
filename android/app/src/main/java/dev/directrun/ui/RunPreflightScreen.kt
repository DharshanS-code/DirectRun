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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.Tab
import dev.directrun.core.readiness.CheckState
import dev.directrun.core.readiness.ReadinessCheck
import dev.directrun.core.readiness.RunReadiness

@Composable
fun RunPreflightScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
) {
    val readiness = viewModel.readiness
    val view = viewModel.currentAnalysis

    OverlayScaffold(
        title = "Run readiness",
        subtitle = view?.name,
        onBack = onBack,
        bottomBar = {
            if (readiness != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                ) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Button(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Start unavailable")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.selectTab(Tab.RUNTIME) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Open runtime manager")
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "No process was created. No execution result exists.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (readiness == null) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(20.dp),
            ) {
                item {
                    EmptyPanel(
                        icon = Icons.Rounded.Info,
                        title = "No readiness check yet",
                        message = "Open a successfully parsed executable first.",
                        actionLabel = "Back",
                        onAction = onBack,
                    )
                }
            }
            return@OverlayScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                GradientHero {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(
                            "Blocked",
                            Tone.DANGER,
                            icon = Icons.Rounded.Block,
                        )
                        Spacer(Modifier.width(8.dp))
                        StatusPill(readiness.compatibilityLabel, Tone.WARNING)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        readiness.headline,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        readiness.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                val passed = readiness.checks.count { it.state == CheckState.PASS }
                val blocked = readiness.checks.count { it.state == CheckState.FAIL }
                val unknown = readiness.checks.count {
                    it.state == CheckState.UNKNOWN || it.state == CheckState.NOT_APPLICABLE
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(
                        "Passed",
                        passed.toString(),
                        Icons.Rounded.CheckCircle,
                        Tone.POSITIVE,
                        Modifier.weight(1f),
                    )
                    StatTile(
                        "Blocked",
                        blocked.toString(),
                        Icons.Rounded.Block,
                        Tone.DANGER,
                        Modifier.weight(1f),
                    )
                    StatTile(
                        "Unknown",
                        unknown.toString(),
                        Icons.Rounded.Info,
                        Tone.WARNING,
                        Modifier.weight(1f),
                    )
                }
            }

            if (readiness.blockers.isNotEmpty()) {
                item {
                    SectionCard(
                        title = "Launch blockers",
                        subtitle = "All of these must be resolved by real implementations.",
                        icon = Icons.Rounded.Block,
                    ) {
                        readiness.blockers.forEachIndexed { index, blocker ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(vertical = 5.dp),
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.error,
                                    shape = MaterialTheme.shapes.extraSmall,
                                ) {
                                    Text(
                                        "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(
                                            horizontal = 7.dp,
                                            vertical = 2.dp,
                                        ),
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(blocker, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "Checklist")
            }

            itemsIndexed(readiness.checks) { _, check ->
                CheckRow(check)
            }

            item {
                SectionCard(
                    title = "What happens next",
                    subtitle = "The only honest path to a working Run button.",
                    icon = Icons.Rounded.PlayArrow,
                ) {
                    readiness.nextSteps.forEachIndexed { index, step ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(vertical = 5.dp),
                        ) {
                            Text(
                                "${index + 1}.",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(step, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item {
                Text(
                    "This screen reports capability state. It did not create, load, or " +
                        "emulate a Windows process.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CheckRow(check: ReadinessCheck) {
    val tone = when (check.state) {
        CheckState.PASS -> Tone.POSITIVE
        CheckState.FAIL -> Tone.DANGER
        CheckState.UNKNOWN -> Tone.WARNING
        CheckState.NOT_APPLICABLE -> Tone.NEUTRAL
    }
    val icon = when (check.state) {
        CheckState.PASS -> Icons.Rounded.CheckCircle
        CheckState.FAIL -> Icons.Rounded.Block
        CheckState.UNKNOWN -> Icons.Rounded.Warning
        CheckState.NOT_APPLICABLE -> Icons.Rounded.Info
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(
                icon,
                contentDescription = null,
                tint = tone.contentColor(),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        check.title,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        when (check.state) {
                            CheckState.PASS -> "PASS"
                            CheckState.FAIL -> "BLOCKED"
                            CheckState.UNKNOWN -> "UNKNOWN"
                            CheckState.NOT_APPLICABLE -> "N/A"
                        },
                        tone,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    check.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
