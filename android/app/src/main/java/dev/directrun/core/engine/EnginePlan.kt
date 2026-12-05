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

    fun probe(): HostProbe? {
        if (!loaded) return null
        val raw = runCatching { nativeProbe() }.getOrNull() ?: return null
        return runCatching { gson.fromJson(raw, HostProbe::class.java) }.getOrNull()
    }

    fun plan(request: EngineRequest): EnginePlan? {
        if (!loaded) return null
        val raw = runCatching {
            nativePlan(gson.toJson(request))
        }.getOrNull() ?: return null
        return runCatching { gson.fromJson(raw, EnginePlan::class.java) }.getOrNull()
    }
}
