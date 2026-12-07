package dev.directrun.core.readiness

import dev.directrun.core.device.formatBytes
import dev.directrun.core.engine.EnginePlan
import dev.directrun.core.engine.ImageReport
import dev.directrun.core.engine.LoadReport
import dev.directrun.core.pe.PeAnalysis
import dev.directrun.core.pe.PeMachine
import dev.directrun.core.runtime.RuntimeManifest
import java.util.Locale

enum class CheckState { PASS, FAIL, UNKNOWN, NOT_APPLICABLE }

data class ReadinessCheck(
    val title: String,
    val detail: String,
    val state: CheckState,
)

data class RunReadiness(
    val headline: String,
    val summary: String,
    val compatibilityLabel: String,
    val checks: List<ReadinessCheck>,
    val blockers: List<String>,
    val nextSteps: List<String>,
) {
    val canLaunch: Boolean get() = blockers.isEmpty()
}

/**
 * Produces an explicit, conservative preflight report. There is no execution
 * engine in this milestone, so the scheduler always blocks a launch. Returning
 * a "ready" result without a real engine would be a fabricated compatibility
 * claim, which the project forbids.
 */
object RunReadinessEvaluator {
    fun evaluate(
        analysis: PeAnalysis,
        supportedAbis: List<String>,
        installedPackages: List<RuntimeManifest>,
        androidSdk: Int,
        enginePlan: EnginePlan? = null,
        loadReport: LoadReport? = null,
        imageReport: ImageReport? = null,
        allPackagesTrusted: Boolean = false,
    ): RunReadiness {
        val checks = mutableListOf<ReadinessCheck>()
        val blockers = mutableListOf<String>()

        checks += ReadinessCheck(
            title = "Executable structure",
            detail = "${analysis.format}, ${analysis.architecture}, " +
                "${analysis.subsystemName} subsystem. The file was inspected read-only.",
            state = CheckState.PASS,
        )

        checks += ReadinessCheck(
            title = "PE image layout",
            detail = when {
                loadReport == null -> "No loader report exists for this file. " +
                    "Re-inspect it to build one."
                !loadReport.parsed -> "The Rust loader rejected the file: " +
                    (loadReport.error ?: "unknown error")
                loadReport.layoutAccepted -> "Layout accepted: ${loadReport.sectionCount} " +
                    "sections, ${loadReport.relocationCount} base relocations, entry RVA " +
                    "${hex(loadReport.entryPoint)}. Nothing was mapped and no instruction " +
                    "was executed."
                else -> "Layout rejected: ${loadReport.reasons.joinToString(" ")}"
            },
            state = when {
                loadReport == null -> CheckState.UNKNOWN
                loadReport.parsed && loadReport.layoutAccepted -> CheckState.PASS
                else -> CheckState.FAIL
            },
        )
        if (loadReport != null && (!loadReport.parsed || !loadReport.layoutAccepted)) {
            blockers += "The PE image loader did not accept this file's layout."
        }

        val imageDetail: String
        val imageState: CheckState
        if (loadReport == null) {
            imageDetail = "No image construction was attempted."
            imageState = CheckState.UNKNOWN
        } else if (loadReport.machine != "ARM64") {
            imageDetail = "Not attempted for ${loadReport.machine}; it needs a CPU " +
                "path this build does not have."
            imageState = CheckState.NOT_APPLICABLE
        } else if (imageReport == null) {
            imageDetail = "No image report exists for this file. Re-inspect it to " +
                "build one."
            imageState = CheckState.UNKNOWN
        } else if (!imageReport.built) {
            imageDetail = "Construction failed: " +
                (imageReport.error ?: "the mapper gave no reason")
            imageState = CheckState.FAIL
        } else {
            imageDetail = "Built ${formatBytes(imageReport.imageSize)} at " +
                "${hex(imageReport.baseAddress)}, applied " +
                "${imageReport.relocationsApplied} DIR64 relocation(s), recorded " +
                "${imageReport.importFunctionCount} import function(s), then " +
                (if (imageReport.discarded) {
                    "unmapped the image. No instruction was executed."
                } else {
                    "reported without the discard flag. Treat that as a failure."
                })
            imageState = if (imageReport.discarded) CheckState.PASS else CheckState.FAIL
        }
        checks += ReadinessCheck(
            title = "Image construction (dry run)",
            detail = imageDetail,
            state = imageState,
        )
        if (loadReport?.machine == "ARM64") {
            val discarded = imageReport != null && imageReport.built &&
                imageReport.discarded
            if (!discarded) {
                blockers += "The PE image could not be constructed and discarded in memory."
            }
        }

        val arm64Device = supportedAbis.contains("arm64-v8a")
        checks += ReadinessCheck(
            title = "Device architecture",
            detail = if (arm64Device) {
                "This device reports arm64-v8a."
            } else {
                "This build requires an arm64-v8a device."
            },
            state = if (arm64Device) CheckState.PASS else CheckState.FAIL,
        )
        if (!arm64Device) blockers += "This device does not report arm64-v8a support."

        val apiOk = androidSdk >= 26
        checks += ReadinessCheck(
            title = "Android API level",
            detail = "API $androidSdk. DirectRun requires API 26 or newer.",
            state = if (apiOk) CheckState.PASS else CheckState.FAIL,
        )
        if (!apiOk) blockers += "Android API $androidSdk is below the supported minimum."

        val host = enginePlan?.host
        checks += ReadinessCheck(
            title = "Engine host probe",
            detail = if (host != null) {
                "The Rust host answered: ${host.architecture}, kernel ${host.kernel}, " +
                    "${host.pageSize} byte pages. It reports facts only."
            } else {
                "The Rust host did not answer. The native engine library is not " +
                    "present in this build."
            },
            state = if (host != null) CheckState.PASS else CheckState.FAIL,
        )
        if (host == null) {
            blockers += "The native engine host did not answer, so no launch plan exists."
        }

        when (analysis.machine) {
            PeMachine.ARM64 -> checks += ReadinessCheck(
                title = "CPU path",
                detail = "ARM64 Windows code needs no x86 translation, but it still " +
                    "requires a Windows API layer.",
                state = CheckState.PASS,
            )

            PeMachine.I386 -> {
                checks += ReadinessCheck(
                    title = "CPU path",
                    detail = "32-bit x86 needs a 32-bit execution path and CPU translation.",
                    state = CheckState.FAIL,
                )
                blockers += "32-bit x86 execution is not implemented."
            }

            PeMachine.AMD64 -> {
                checks += ReadinessCheck(
                    title = "CPU path",
                    detail = "x86-64 needs a CPU translator such as Box64 or FEX.",
                    state = CheckState.FAIL,
                )
                blockers += "No x86-64 CPU translator is integrated."
            }

            else -> {
                checks += ReadinessCheck(
                    title = "CPU path",
                    detail = "Machine type 0x${analysis.machine.toString(16)} has no " +
                        "execution path in this build.",
                    state = CheckState.FAIL,
                )
                blockers += "This machine type is not supported."
            }
        }

        val verifiedPackages = installedPackages
        val enginePackages = verifiedPackages.filter { it.engine != "custom" }
        checks += ReadinessCheck(
            title = "Runtime engine package",
            detail = when {
                verifiedPackages.isEmpty() -> "No runtime package is installed."
                enginePackages.isEmpty() -> "Packages are installed, but none declares a " +
                    "Windows engine."
                else -> "${enginePackages.size} engine package(s) installed. This build " +
                    "still does not launch them."
            },
            state = when {
                verifiedPackages.isEmpty() -> CheckState.FAIL
                else -> CheckState.UNKNOWN
            },
        )
        if (verifiedPackages.isEmpty()) blockers += "No runtime package is installed."

        checks += ReadinessCheck(
            title = "Engine plan",
            detail = when {
                enginePlan == null -> "No launch plan was produced for this file."
                enginePlan.ready -> "The host reports a complete launch plan."
                else -> enginePlan.reasons.joinToString(" ").ifBlank {
                    "The host refuses to execute this file."
                }
            },
            state = if (enginePlan?.ready == true) CheckState.PASS else CheckState.FAIL,
        )

        checks += ReadinessCheck(
            title = "Windows API layer",
            detail = "No Wine layer and no CPU translator are integrated. The Rust " +
                "host evaluates a plan and refuses every launch.",
            state = CheckState.FAIL,
        )
        blockers += "No Windows execution engine is integrated in this build."

        if (analysis.isGuiSubsystem) {
            checks += ReadinessCheck(
                title = "Display and input bridge",
                detail = "There is no Windows GUI surface, touch, keyboard, or mouse bridge.",
                state = CheckState.FAIL,
            )
        } else if (analysis.isConsoleSubsystem) {
            checks += ReadinessCheck(
                title = "Console host",
                detail = "There is no Windows console host or output bridge.",
                state = CheckState.FAIL,
            )
        } else {
            checks += ReadinessCheck(
                title = "Subsystem support",
                detail = "Subsystem ${analysis.subsystem} has no execution path.",
                state = CheckState.FAIL,
            )
        }

        checks += ReadinessCheck(
            title = "Package authenticity",
            detail = when {
                verifiedPackages.isEmpty() -> "No package has been installed yet."
                allPackagesTrusted -> "Every installed package has a manifest signature " +
                    "that verifies against a pinned key, and its components passed SHA-256."
                else -> "At least one installed package is not signed by a pinned key. " +
                    "Remove and reinstall it from a signed .drp file."
            },
            state = when {
                verifiedPackages.isEmpty() -> CheckState.UNKNOWN
                allPackagesTrusted -> CheckState.PASS
                else -> CheckState.FAIL
            },
        )
        if (verifiedPackages.isNotEmpty() && !allPackagesTrusted) {
            blockers += "Installed runtime packages are not all trusted."
        }

        val compatibility = when (analysis.machine) {
            PeMachine.I386, PeMachine.AMD64 -> "Known limitation"
            PeMachine.ARM64 -> "Not tested"
            else -> "Known limitation"
        }

        return RunReadiness(
            headline = "Execution is not available in this build",
            summary = "DirectRun can inspect this executable and manage runtime packages, " +
                "but it contains no Wine engine. Choosing Run will not start the program.",
            compatibilityLabel = compatibility,
            checks = checks,
            blockers = blockers.distinct(),
            nextSteps = listOf(
                "Runtime packages can be imported and verified in the Runtime manager.",
                "The Rust host probe and plan evaluator ship in this build, but they " +
                    "can only report and refuse; they do not execute.",
                "The Rust loader validates PE layout, then builds a bounded, " +
                    "non-executable copy in anonymous memory, applies the base " +
                    "relocations and unmaps it. It resolves no import and transfers " +
                    "no control.",
                "Phase 4 requires a reproducible Wine/ARM64 build and a successful test " +
                    "on a physical, unrooted device.",
                "This screen will keep blocking launches until that engine exists.",
            ),
        )
    }

    fun compatibilityLabel(analysis: PeAnalysis): String = when (analysis.machine) {
        PeMachine.I386, PeMachine.AMD64 -> "Known limitation"
        PeMachine.ARM64 -> "Not tested"
        else -> "Known limitation"
    }

    private fun hex(value: Long): String = String.format(Locale.US, "0x%X", value)
}
