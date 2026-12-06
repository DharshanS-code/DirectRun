package dev.directrun.core.engine

import com.google.gson.Gson

/**
 * Host facts reported by the Rust engine host. These are kernel values, not a
 * benchmark or a compatibility claim.
 */
data class HostProbe(
    val architecture: String,
    val kernel: String,
    val pageSize: Int,
    val cpuCores: Int,
    val seccompMode: Int,
    val noNewPrivs: Boolean,
    val hasFpAsimd: Boolean,
    val memTotalKb: Long,
    val engineVersion: String,
)

data class EngineStep(
    val title: String,
    val detail: String,
    val available: Boolean,
)

/**
 * The Rust host evaluates a launch plan and reports what is missing. It never
 * starts a process: [ready] is false until a real engine exists.
 */
data class EnginePlan(
    val ready: Boolean,
    val engine: String,
    val engineVersion: String,
    val host: HostProbe?,
    val reasons: List<String>,
    val steps: List<EngineStep>,
)

/**
 * What the Rust PE loader found. [layoutAccepted] says the file's structure
 * could be mapped on the ARM64 path; no page was mapped and no instruction was
 * executed. [reasons] lists everything that still blocks execution.
 */
data class LoadReport(
    val parsed: Boolean,
    val error: String?,
    val machine: String,
    val format: String,
    val imageBase: Long,
    val entryPoint: Long,
    val imageSize: Long,
    val sectionCount: Int,
    val relocationCount: Int,
    val importedDllCount: Int,
    val layoutAccepted: Boolean,
    val reasons: List<String>,
)

data class EngineRequest(
    val fileArchitecture: String,
    val fileFormat: String,
    val requiredAbi: String,
    val deviceAbi: String,
    val androidSdk: Int,
    val installedEngine: String?,
    val signedPackage: Boolean,
)

/**
 * JNI bridge to `libdirectrun_engine.so` (Rust). Every call returns null when
 * the library is absent or the host rejects the request, so the UI can say
 * "probe unavailable" instead of guessing.
 */
object NativeEngine {
    private val gson = Gson()
    private val loaded: Boolean = runCatching {
        System.loadLibrary("directrun_engine")
    }.isSuccess

    private external fun nativeProbe(): String?

    private external fun nativePlan(requestJson: String): String?

    private external fun nativeLoad(fileDescriptor: Int): String?

    fun probe(): HostProbe? {
        if (!loaded) return null
        val raw = runCatching { nativeProbe() }.getOrNull() ?: return null
        return runCatching { gson.fromJson(raw, HostProbe::class.java) }.getOrNull()
    }

    /**
     * Inspects an open, read-only descriptor. The caller keeps the descriptor
     * open for the call; nothing is mapped or executed.
     */
    fun load(fileDescriptor: Int): LoadReport? {
        if (!loaded) return null
        val raw = runCatching { nativeLoad(fileDescriptor) }.getOrNull() ?: return null
        return runCatching { gson.fromJson(raw, LoadReport::class.java) }.getOrNull()
    }

    fun plan(request: EngineRequest): EnginePlan? {
        if (!loaded) return null
        val raw = runCatching {
            nativePlan(gson.toJson(request))
        }.getOrNull() ?: return null
        return runCatching { gson.fromJson(raw, EnginePlan::class.java) }.getOrNull()
    }
}
