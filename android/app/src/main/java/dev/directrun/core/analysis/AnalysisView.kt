package dev.directrun.core.analysis

import dev.directrun.core.pe.AnalysisOutcome

data class AnalysisView(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val analyzedAt: Long,
    val outcome: AnalysisOutcome,
)
