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
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.directrun.AppViewModel
import dev.directrun.Tab
import dev.directrun.core.device.formatBytes
import dev.directrun.core.engine.EnginePlan
import dev.directrun.core.engine.ImageReport
import dev.directrun.core.engine.LoadReport
import dev.directrun.core.readiness.CheckState
import dev.directrun.core.readiness.ReadinessCheck
import dev.directrun.core.readiness.RunReadiness
import java.util.Locale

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
                PreflightBottomBar(
                    onOpenRuntime = { viewModel.selectTab(Tab.RUNTIME) },
                )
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
                        title = "No readiness check yet",
                        message = "Open a successfully parsed executable first.",
                        actionLabel = "Back",
                        onAction = onBack,
                    )
                }
            }
            return@OverlayScaffold
        }

        val passed = readiness.checks.count { it.state == CheckState.PASS }
        val blocked = readiness.checks.count { it.state == CheckState.FAIL }
        val unknown = readiness.checks.count {
            it.state == CheckState.UNKNOWN || it.state == CheckState.NOT_APPLICABLE
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        StatusWord("Blocked", Tone.DANGER)
                        StatusWord(readiness.compatibilityLabel, Tone.WARNING)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        readiness.headline,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        readiness.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Dusk.Ink2,
                    )
                }
            }

            item {
                SectionCard(
                    title = "Readiness totals",
                    subtitle = "Every check is evaluated against this device.",
                ) {
                    TallyRow("Passed", passed.toString(), tone = Tone.POSITIVE)
                    TallyRow("Blocked", blocked.toString(), tone = Tone.DANGER)
                    TallyRow("Unknown or not applicable", unknown.toString(), tone = Tone.WARNING)
                }
            }

            if (readiness.blockers.isNotEmpty()) {
                item {
                    SectionCard(
                        title = "Launch blockers",
                        subtitle = "All of these must be resolved by real implementations.",
                    ) {
                        readiness.blockers.forEachIndexed { index, blocker ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier.padding(vertical = 6.dp),
                            ) {
                                Text(
                                    "${index + 1}.",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = TabularFigures,
                                    ),
                                    color = Dusk.DuskRose,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    blocker,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Dusk.Ink2,
                                )
                            }
                        }
                    }
                }
            }

            item {
                EnginePlanCard(viewModel.enginePlan)
            }

            item {
                LoaderCard(view?.loadReport)
            }

            item {
                ImageCard(view?.imageReport)
            }

            item {
                SectionCard(
                    title = "Checklist",
                    subtitle = "$passed of ${readiness.checks.size} checks pass.",
                ) {
                    readiness.checks.forEachIndexed { index, check ->
                        if (index > 0) {
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(
                                thickness = Dp.Hairline,
                                color = Dusk.GlassRule,
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        CheckRow(check)
                    }
                }
            }

            item {
                SectionCard(
                    title = "What happens next",
                    subtitle = "The only honest path to a working Run button.",
                ) {
                    readiness.nextSteps.forEachIndexed { index, step ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.padding(vertical = 6.dp),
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
                                step,
                                style = MaterialTheme.typography.bodySmall,
                                color = Dusk.Ink2,
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "This screen reports capability state. It did not create, load, or " +
                        "emulate a Windows process.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
            }
        }
    }
}

@Composable
private fun PreflightBottomBar(onOpenRuntime: () -> Unit) {
    Surface(color = Dusk.Paper) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = Dp.Hairline, color = Dusk.Rule)
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Start unavailable")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenRuntime,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Icon(
                        Icons.Rounded.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Open runtime manager")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "No process was created. No execution result exists.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Dusk.Muted,
                )
            }
        }
    }
}

@Composable
private fun EnginePlanCard(plan: EnginePlan?) {
    SectionCard(
        title = "Engine plan",
        subtitle = "Evaluated by the Rust host. It can only refuse.",
    ) {
        if (plan == null) {
            Text(
                "No plan was produced. The native engine library is not present in " +
                    "this build.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
            return@SectionCard
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusWord(
                if (plan.ready) "Ready" else "Refuses execution",
                if (plan.ready) Tone.POSITIVE else Tone.DANGER,
            )
            Text(
                "${plan.engine} ${plan.engineVersion}",
                style = MaterialTheme.typography.labelSmall,
                color = Dusk.Muted,
            )
        }
        if (plan.reasons.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            plan.reasons.forEach { reason ->
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(vertical = 3.dp),
                ) {
                    Text(
                        "—",
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Rule,
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Ink2,
                    )
                }
            }
        }
        if (plan.steps.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            plan.steps.forEachIndexed { index, step ->
                if (index > 0) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(
                        thickness = Dp.Hairline,
                        color = Dusk.GlassRule,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(step.title, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            step.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = Dusk.Muted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    StatusWord(
                        if (step.available) "Available" else "Missing",
                        if (step.available) Tone.POSITIVE else Tone.DANGER,
                    )
                }
            }
        }
        val host = plan.host
        if (host != null) {
            Spacer(Modifier.height(12.dp))
            LedgerRow("Host", host.architecture, mono = true)
            LedgerRow("Kernel", host.kernel, mono = true)
            LedgerRow("Page size", "${host.pageSize} B", showRule = false)
        }
    }
}

@Composable
private fun LoaderCard(report: LoadReport?) {
    SectionCard(
        title = "PE image loader",
        subtitle = "Rust structure and layout pass. It reads bytes only.",
    ) {
        if (report == null) {
            Text(
                "No loader report exists for this file. Re-inspect it to build one.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
            return@SectionCard
        }
        if (!report.parsed) {
            StatusWord("Layout unreadable", Tone.DANGER)
            Spacer(Modifier.height(10.dp))
            Text(
                report.error ?: "The loader rejected the file without a reason.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Ink2,
            )
            return@SectionCard
        }

        StatusWord(
            if (report.layoutAccepted) "Layout accepted" else "Layout rejected",
            if (report.layoutAccepted) Tone.POSITIVE else Tone.DANGER,
        )
        Spacer(Modifier.height(12.dp))
        LedgerRow("Machine", report.machine, mono = true)
        LedgerRow("Format", report.format)
        LedgerRow("Image base", hex(report.imageBase), mono = true)
        LedgerRow("Entry RVA", hex(report.entryPoint), mono = true)
        LedgerRow("Image size", formatBytes(report.imageSize))
        LedgerRow("Sections", report.sectionCount.toString())
        LedgerRow("Base relocations", report.relocationCount.toString())
        LedgerRow(
            "Imported DLLs",
            report.importedDllCount.toString(),
            showRule = report.reasons.isEmpty(),
        )
        if (report.reasons.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            report.reasons.forEach { reason ->
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(vertical = 3.dp),
                ) {
                    Text("—", style = MaterialTheme.typography.bodySmall, color = Dusk.Rule)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = Dusk.Ink2,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "This layout pass maps no page and executes no instruction. An accepted " +
                "layout is a structure result, not a compatibility claim.",
            style = MaterialTheme.typography.bodySmall,
            color = Dusk.Muted,
        )
    }
}

@Composable
private fun ImageCard(report: ImageReport?) {
    SectionCard(
        title = "Image construction (dry run)",
        subtitle = "Rust mapper. Read/write anonymous memory, relocated, then unmapped.",
    ) {
        if (report == null) {
            Text(
                "No image report exists for this file. Re-inspect it to build one.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
            return@SectionCard
        }
        if (!report.built) {
            StatusWord("Not built", Tone.DANGER)
            Spacer(Modifier.height(10.dp))
            Text(
                report.error ?: "The mapper did not build an image and gave no reason.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Ink2,
            )
            if (report.reasons.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                report.reasons.forEach { reason ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(vertical = 3.dp),
                    ) {
                        Text("—", style = MaterialTheme.typography.bodySmall, color = Dusk.Rule)
                        Spacer(Modifier.width(9.dp))
                        Text(
                            reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = Dusk.Ink2,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Nothing ran. The mapper refuses machines it has no path for.",
                style = MaterialTheme.typography.bodySmall,
                color = Dusk.Muted,
            )
            return@SectionCard
        }

        StatusWord(
            if (report.discarded) "Built and discarded" else "Built, discard unconfirmed",
            if (report.discarded) Tone.POSITIVE else Tone.DANGER,
        )
        Spacer(Modifier.height(12.dp))
        LedgerRow("Preferred base", hex(report.preferredBase), mono = true)
        LedgerRow("Build address", hex(report.baseAddress), mono = true)
        LedgerRow("Relocation delta", hex(report.relocationDelta), mono = true)
        LedgerRow("Image size", formatBytes(report.imageSize))
        LedgerRow("Headers copied", formatBytes(report.headersCopied))
        LedgerRow("Sections copied", report.sectionsCopied.toString())
        LedgerRow("Section bytes", formatBytes(report.bytesCopied))
        LedgerRow("Zero-filled bytes", formatBytes(report.zeroFilledBytes))
        LedgerRow("Relocations applied", report.relocationsApplied.toString())
        LedgerRow(
            "Imported DLLs",
            if (report.importDlls.isEmpty()) {
                report.importDllCount.toString()
            } else {
                "${report.importDllCount}: ${report.importDlls.joinToString(", ")}" +
                    if (report.importsTruncated) " (list capped)" else ""
            },
        )
        LedgerRow("Import functions", report.importFunctionCount.toString())
        if (report.importsTruncated) {
            LedgerRow("Import walk", "Capped; counts are lower bounds")
        }
        LedgerRow("Entry RVA", hex(report.entryPoint), mono = true)
        LedgerRow(
            "Entry bytes",
            if (report.entryWords.isEmpty()) {
                "0"
            } else {
                report.entryWords.joinToString(" ") { hex(it) }
            },
            mono = true,
            showRule = false,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "The image lived in read/write anonymous memory, was never made " +
                "executable, resolved no import, created no thread and executed no " +
                "instruction. It was unmapped before this screen opened.",
            style = MaterialTheme.typography.bodySmall,
            color = Dusk.Muted,
        )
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
    val label = when (check.state) {
        CheckState.PASS -> "Pass"
        CheckState.FAIL -> "Blocked"
        CheckState.UNKNOWN -> "Unknown"
        CheckState.NOT_APPLICABLE -> "Not applicable"
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                check.title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            StatusWord(label, tone)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            check.detail,
            style = MaterialTheme.typography.bodySmall,
            color = Dusk.Muted,
        )
    }
}

private fun hex(value: Long): String = String.format(Locale.US, "0x%X", value)
