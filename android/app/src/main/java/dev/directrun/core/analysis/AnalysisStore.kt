package dev.directrun.core.analysis

import android.content.Context
import com.google.gson.Gson
import dev.directrun.core.engine.ImageReport
import dev.directrun.core.engine.LoadReport
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.pe.PeAnalysis

/**
 * Small local store for recent analyses. Only report metadata and parsed PE
 * fields are kept; the imported executable is never copied or retained.
 */
class AnalysisStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    @Synchronized
    fun load(): List<AnalysisView> {
        val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            gson.fromJson(raw, Array<StoredAnalysis>::class.java)
                .orEmpty()
                .mapNotNull { it.toView() }
        }.getOrElse { emptyList() }
    }

    @Synchronized
    fun save(items: List<AnalysisView>) {
        val stored = items.take(MAX_ITEMS).map { it.toStored() }
        prefs.edit().putString(KEY_ITEMS, gson.toJson(stored)).apply()
    }

    private data class StoredAnalysis(
        val id: String? = null,
        val name: String? = null,
        val sizeBytes: Long = 0,
        val analyzedAt: Long = 0,
        val analysis: PeAnalysis? = null,
        val failure: String? = null,
        val loadReport: LoadReport? = null,
        val imageReport: ImageReport? = null,
    ) {
        fun toView(): AnalysisView? {
            val storedId = id?.takeIf { it.isNotBlank() } ?: return null
            val storedName = name?.takeIf { it.isNotBlank() } ?: return null
            val outcome = when {
                analysis != null -> AnalysisOutcome.Success(analysis)
                failure != null -> AnalysisOutcome.Failure(failure)
                else -> return null
            }
            return AnalysisView(
                id = storedId,
                name = storedName,
                sizeBytes = sizeBytes,
                analyzedAt = analyzedAt,
                outcome = outcome,
                loadReport = loadReport,
                imageReport = imageReport,
            )
        }
    }

    private fun AnalysisView.toStored() = StoredAnalysis(
        id = id,
        name = name,
        sizeBytes = sizeBytes,
        analyzedAt = analyzedAt,
        analysis = (outcome as? AnalysisOutcome.Success)?.analysis,
        failure = (outcome as? AnalysisOutcome.Failure)?.message,
        loadReport = loadReport,
        imageReport = imageReport,
    )

    private companion object {
        const val PREFS_NAME = "directrun.analyses.v1"
        const val KEY_ITEMS = "items"
        const val MAX_ITEMS = 30
    }
}
