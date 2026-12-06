package dev.directrun.core.analysis

import dev.directrun.core.engine.LoadReport
import dev.directrun.core.pe.AnalysisOutcome

data class AnalysisView(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val analyzedAt: Long,
    val outcome: AnalysisOutcome,
    /** Null when an older saved report has no loader pass. */
    val loadReport: LoadReport? = null,
)
