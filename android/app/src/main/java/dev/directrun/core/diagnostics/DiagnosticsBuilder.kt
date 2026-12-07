package dev.directrun.core.diagnostics

import com.google.gson.Gson
import dev.directrun.core.analysis.AnalysisView
import dev.directrun.core.device.DeviceReport
import dev.directrun.core.device.StorageSnapshot
import dev.directrun.core.engine.ImageReport
import dev.directrun.core.engine.LoadReport
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.pe.PeAnalysis
import dev.directrun.core.readiness.ReadinessCheck
import dev.directrun.core.readiness.RunReadiness
import dev.directrun.core.runtime.InstalledRuntimePackage

/**
 * Builds exportable JSON reports. Diagnostics deliberately exclude file names,
 * imported executable contents, and package component bytes.
 */
object DiagnosticsBuilder {
    private val gson = Gson()

    fun buildDiagnostics(
        appVersion: String,
        device: DeviceReport?,
        analyses: List<AnalysisView>,
        packages: List<InstalledRuntimePackage>,
        storage: StorageSnapshot?,
    ): String {
        val success = analyses.filter { it.outcome is AnalysisOutcome.Success }
        val failure = analyses.size - success.size
        val architectures = success.groupingBy {
            (it.outcome as AnalysisOutcome.Success).analysis.architecture
        }.eachCount()
        val formats = success.groupingBy {
            (it.outcome as AnalysisOutcome.Success).analysis.format
        }.eachCount()

        val report = DiagnosticsReport(
            generatedAt = System.currentTimeMillis(),
            appVersion = appVersion,
            device = device?.rows?.map { DeviceEntry(it.category, it.label, it.value) }.orEmpty(),
            analyses = AnalysisSummary(
                total = analyses.size,
                successful = success.size,
                failed = failure,
                architectures = architectures,
                formats = formats,
            ),
            runtimePackages = packages.map { pkg ->
                PackageEntry(
                    id = pkg.manifest.id,
                    version = pkg.manifest.version,
                    engine = pkg.manifest.engine,
                    architecture = pkg.manifest.architecture,
                    abi = pkg.manifest.abi,
                    componentCount = pkg.manifest.components.size,
                    totalBytes = pkg.manifest.totalBytes,
                    active = pkg.active,
                    signatureStatus = pkg.signature.trust.name.lowercase(),
                    signatureKeyId = pkg.signature.keyId,
                )
            },
            storage = storage?.let {
                StorageEntry(
                    runtimePackagesBytes = it.packageBytes,
                    cacheBytes = it.cacheBytes,
                    freeBytes = it.freeBytes,
                )
            },
            limitations = LIMITATIONS,
        )
        return gson.toJson(report)
    }

    fun buildAnalysisReport(
        appVersion: String,
        view: AnalysisView,
        readiness: RunReadiness?,
        analysis: PeAnalysis?,
    ): String {
        val report = AnalysisReport(
            generatedAt = System.currentTimeMillis(),
            appVersion = appVersion,
            fileName = view.name,
            sizeBytes = view.sizeBytes,
            analyzedAt = view.analyzedAt,
            analysis = analysis,
            loader = view.loadReport,
            image = view.imageReport,
            failureMessage = (view.outcome as? AnalysisOutcome.Failure)?.message,
            compatibilityLabel = readiness?.compatibilityLabel
                ?: analysis?.let {
                    dev.directrun.core.readiness.RunReadinessEvaluator.compatibilityLabel(it)
                },
            runHeadline = readiness?.headline,
            checks = readiness?.checks?.map { CheckEntry(it.title, it.state.name, it.detail) },
            blockers = readiness?.blockers,
            note = "The report contains parsed metadata only. The executable itself is not " +
                "included and was never executed.",
        )
        return gson.toJson(report)
    }

    private data class DiagnosticsReport(
        val generatedAt: Long,
        val appVersion: String,
        val device: List<DeviceEntry>,
        val analyses: AnalysisSummary,
        val runtimePackages: List<PackageEntry>,
        val storage: StorageEntry?,
        val limitations: List<String>,
    )

    private data class DeviceEntry(
        val category: String,
        val label: String,
        val value: String,
    )

    private data class AnalysisSummary(
        val total: Int,
        val successful: Int,
        val failed: Int,
        val architectures: Map<String, Int>,
        val formats: Map<String, Int>,
    )

    private data class PackageEntry(
        val id: String,
        val version: String,
        val engine: String,
        val architecture: String,
        val abi: String,
        val componentCount: Int,
        val totalBytes: Long,
        val active: Boolean,
        val signatureStatus: String,
        val signatureKeyId: String?,
    )

    private data class StorageEntry(
        val runtimePackagesBytes: Long,
        val cacheBytes: Long,
        val freeBytes: Long,
    )

    private data class AnalysisReport(
        val generatedAt: Long,
        val appVersion: String,
        val fileName: String,
        val sizeBytes: Long,
        val analyzedAt: Long,
        val analysis: PeAnalysis?,
        val loader: LoadReport?,
        val image: ImageReport?,
        val failureMessage: String?,
        val compatibilityLabel: String?,
        val runHeadline: String?,
        val checks: List<CheckEntry>?,
        val blockers: List<String>?,
        val note: String,
    )

    private data class CheckEntry(
        val title: String,
        val state: String,
        val detail: String,
    )

    private val LIMITATIONS = listOf(
        "No Windows execution engine is integrated.",
        "Wine integration is Phase 4 and has not passed a physical-device test.",
        "CPU translation for x86 and x86-64 is not implemented.",
        "The image dry run copies a bounded, non-executable mapping, applies base relocations and unmaps it; it resolves no import.",
        "Runtime package signatures are verified against pinned Ed25519 keys; a package is installed only when its signature is trusted.",
        "Static import analysis cannot discover LoadLibrary/GetProcAddress dependencies.",
    )
}
