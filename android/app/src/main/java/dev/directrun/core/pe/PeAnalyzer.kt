package dev.directrun.core.pe

import org.json.JSONObject

data class PeSection(
    val name: String,
    val virtualAddress: Long,
    val virtualSize: Long,
    val rawSize: Long,
)

data class PeImport(
    val dll: String,
    val functions: List<String>,
    val truncated: Boolean,
)

data class PeAnalysis(
    val fileSize: Long,
    val format: String,
    val machine: Int,
    val architecture: String,
    val subsystem: Int,
    val subsystemName: String,
    val imageBase: String,
    val sectionCount: Int,
    val characteristics: Int,
    val sections: List<PeSection>,
    val imports: List<PeImport>,
    val warnings: List<String>,
)

sealed interface AnalysisOutcome {
    data class Success(val analysis: PeAnalysis) : AnalysisOutcome
    data class Failure(val message: String) : AnalysisOutcome
}

/**
 * Kotlin side of the native PE analyzer. The native library only inspects file
 * bytes through a read-only descriptor; it never loads or executes the file.
 */
object PeAnalyzer {
    init {
        System.loadLibrary("directrun")
    }

    private external fun nativeAnalyze(fileDescriptor: Int): String

    fun analyze(fileDescriptor: Int): AnalysisOutcome = parse(nativeAnalyze(fileDescriptor))

    internal fun parse(raw: String): AnalysisOutcome {
        return try {
            val json = JSONObject(raw)
            if (!json.optBoolean("ok", false)) {
                AnalysisOutcome.Failure(json.optString("error", "Analysis failed."))
            } else {
                AnalysisOutcome.Success(
                    PeAnalysis(
                        fileSize = json.optLong("fileSize"),
                        format = json.optString("format", "Unknown"),
                        machine = json.optInt("machine"),
                        architecture = json.optString("architecture", "Unknown"),
                        subsystem = json.optInt("subsystem"),
                        subsystemName = json.optString("subsystemName", "Unknown"),
                        imageBase = json.optString("imageBase", "unknown"),
                        sectionCount = json.optInt("sectionCount"),
                        characteristics = json.optInt("characteristics"),
                        sections = json.optJSONArray("sections").toSections(),
                        imports = json.optJSONArray("imports").toImports(),
                        warnings = json.optJSONArray("warnings").toStringList(),
                    )
                )
            }
        } catch (error: Throwable) {
            AnalysisOutcome.Failure(
                "Could not read the analyzer response: ${error.message ?: "unknown error"}"
            )
        }
    }
}

private fun org.json.JSONArray?.toSections(): List<PeSection> {
    if (this == null) return emptyList()
    return (0 until length()).map { index ->
        val section = getJSONObject(index)
        PeSection(
            name = section.optString("name"),
            virtualAddress = section.optLong("virtualAddress"),
            virtualSize = section.optLong("virtualSize"),
            rawSize = section.optLong("rawSize"),
        )
    }
}

private fun org.json.JSONArray?.toImports(): List<PeImport> {
    if (this == null) return emptyList()
    return (0 until length()).map { index ->
        val entry = getJSONObject(index)
        PeImport(
            dll = entry.optString("dll"),
            functions = entry.optJSONArray("functions").toStringList(),
            truncated = entry.optBoolean("truncated", false),
        )
    }
}

private fun org.json.JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).map { getString(it) }
}
