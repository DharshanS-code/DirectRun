package dev.directrun.core.pe

import com.google.gson.Gson
import com.google.gson.JsonParser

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
) {
    val isGuiSubsystem: Boolean get() = subsystem == SUBSYSTEM_WINDOWS_GUI
    val isConsoleSubsystem: Boolean get() = subsystem == SUBSYSTEM_WINDOWS_CUI
    val importedSymbolCount: Int get() = imports.sumOf { it.functions.size }
    val importedDllCount: Int get() = imports.size

    companion object {
        const val SUBSYSTEM_WINDOWS_GUI = 2
        const val SUBSYSTEM_WINDOWS_CUI = 3
    }
}

object PeMachine {
    const val I386 = 0x014C
    const val AMD64 = 0x8664
    const val ARM64 = 0xAA64
}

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

    fun analyze(fileDescriptor: Int): AnalysisOutcome =
        PeResponseParser.parse(nativeAnalyze(fileDescriptor))
}

/**
 * Parses the JSON produced by `native/jni/directrun_jni.cpp`. Kept separate
 * from [PeAnalyzer] so JVM unit tests can exercise it without loading the
 * Android native library.
 */
internal object PeResponseParser {
    private val gson = Gson()

    fun parse(raw: String): AnalysisOutcome {
        return try {
            val root = JsonParser.parseString(raw).asJsonObject
            val ok = root.get("ok")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
            if (!ok) {
                val message = root.get("error")
                    ?.takeIf { it.isJsonPrimitive }
                    ?.asString
                    ?.takeIf { it.isNotBlank() }
                    ?: "Analysis failed."
                AnalysisOutcome.Failure(message)
            } else {
                val native = gson.fromJson(root, NativeAnalysis::class.java)
                if (native == null) {
                    AnalysisOutcome.Failure("The analyzer returned an empty response.")
                } else {
                    AnalysisOutcome.Success(native.toDomain())
                }
            }
        } catch (error: Throwable) {
            AnalysisOutcome.Failure(
                "Could not read the analyzer response: ${error.message ?: "unknown error"}"
            )
        }
    }

    private data class NativeAnalysis(
        val fileSize: Long = 0,
        val format: String? = null,
        val machine: Int = 0,
        val architecture: String? = null,
        val subsystem: Int = 0,
        val subsystemName: String? = null,
        val imageBase: String? = null,
        val sectionCount: Int = 0,
        val characteristics: Int = 0,
        val sections: List<NativeSection>? = null,
        val imports: List<NativeImport>? = null,
        val warnings: List<String>? = null,
    ) {
        fun toDomain(): PeAnalysis = PeAnalysis(
            fileSize = fileSize,
            format = format?.takeIf { it.isNotBlank() } ?: "Unknown",
            machine = machine,
            architecture = architecture?.takeIf { it.isNotBlank() } ?: "Unknown",
            subsystem = subsystem,
            subsystemName = subsystemName?.takeIf { it.isNotBlank() } ?: "Unknown",
            imageBase = imageBase?.takeIf { it.isNotBlank() } ?: "Unknown",
            sectionCount = sectionCount,
            characteristics = characteristics,
            sections = sections.orEmpty().map { it.toDomain() },
            imports = imports.orEmpty().map { it.toDomain() },
            warnings = warnings.orEmpty(),
        )
    }

    private data class NativeSection(
        val name: String? = null,
        val virtualAddress: Long = 0,
        val virtualSize: Long = 0,
        val rawSize: Long = 0,
    ) {
        fun toDomain() = PeSection(
            name = name.orEmpty(),
            virtualAddress = virtualAddress,
            virtualSize = virtualSize,
            rawSize = rawSize,
        )
    }

    private data class NativeImport(
        val dll: String? = null,
        val functions: List<String>? = null,
        val truncated: Boolean = false,
    ) {
        fun toDomain() = PeImport(
            dll = dll.orEmpty(),
            functions = functions.orEmpty(),
            truncated = truncated,
        )
    }
}
