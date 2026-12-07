package dev.directrun

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.directrun.core.analysis.AnalysisStore
import dev.directrun.core.analysis.AnalysisView
import dev.directrun.core.device.DeviceReport
import dev.directrun.core.device.StorageSnapshot
import dev.directrun.core.device.collectDeviceReport
import dev.directrun.core.diagnostics.DiagnosticsBuilder
import dev.directrun.core.engine.EnginePlan
import dev.directrun.core.engine.EngineRequest
import dev.directrun.core.engine.HostProbe
import dev.directrun.core.engine.ImageReport
import dev.directrun.core.engine.LoadReport
import dev.directrun.core.engine.NativeEngine
import dev.directrun.core.pe.AnalysisOutcome
import dev.directrun.core.pe.PeAnalysis
import dev.directrun.core.pe.PeAnalyzer
import dev.directrun.core.readiness.RunReadiness
import dev.directrun.core.readiness.RunReadinessEvaluator
import dev.directrun.core.runtime.DownloadException
import dev.directrun.core.runtime.InstalledRuntimePackage
import dev.directrun.core.runtime.PackageDownloader
import dev.directrun.core.runtime.RuntimeInstallException
import dev.directrun.core.runtime.RuntimeManifestParser
import dev.directrun.core.runtime.RuntimePackageStore
import dev.directrun.core.util.safeExportName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

enum class Tab { HOME, LIBRARY, RUNTIME, SETTINGS }

sealed interface Overlay {
    data object Analyzing : Overlay
    data object Analysis : Overlay
    data object Preflight : Overlay
    data object Device : Overlay
}

data class Busy(val label: String)

data class UiMessage(val id: Long, val text: String, val isError: Boolean)

data class PackageNotice(val title: String, val details: List<String>, val isError: Boolean)

data class DownloadState(val bytesWritten: Long, val totalBytes: Long?)

data class ExportRequest(
    val id: Long,
    val fileName: String,
    val mimeType: String,
    val content: String,
)

private data class FileMetadata(val name: String, val sizeBytes: Long)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val analysisStore = AnalysisStore(application)
    private val packageStore = RuntimePackageStore(application)

    var tab by mutableStateOf(Tab.HOME)
        private set
    var overlay by mutableStateOf<Overlay?>(null)
        private set
    var currentAnalysis by mutableStateOf<AnalysisView?>(null)
        private set
    var analyses by mutableStateOf<List<AnalysisView>>(emptyList())
        private set
    var readiness by mutableStateOf<RunReadiness?>(null)
        private set
    var engineProbe by mutableStateOf<HostProbe?>(null)
        private set
    var enginePlan by mutableStateOf<EnginePlan?>(null)
        private set
    var deviceReport by mutableStateOf<DeviceReport?>(null)
        private set
    var installedPackages by mutableStateOf<List<InstalledRuntimePackage>>(emptyList())
        private set
    var storage by mutableStateOf<StorageSnapshot?>(null)
        private set
    var analyzingName by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf<Busy?>(null)
        private set
    var message by mutableStateOf<UiMessage?>(null)
        private set
    var packageNotice by mutableStateOf<PackageNotice?>(null)
        private set
    var downloadProgress by mutableStateOf<DownloadState?>(null)
        private set
    var exportRequest by mutableStateOf<ExportRequest?>(null)
        private set

    private var analysisJob: Job? = null
    private var downloadJob: Job? = null
    private var downloader: PackageDownloader? = null
    private var nextEventId = 0L

    init {
        analyses = analysisStore.load()
        viewModelScope.launch {
            deviceReport = withContext(Dispatchers.IO) {
                runCatching { collectDeviceReport(getApplication()) }.getOrNull()
            }
            engineProbe = withContext(Dispatchers.IO) { NativeEngine.probe() }
            reloadRuntime()
        }
    }

    fun selectTab(next: Tab) {
        if (overlay == Overlay.Analyzing) cancelAnalysis()
        overlay = null
        tab = next
        if (next == Tab.RUNTIME) {
            viewModelScope.launch { reloadRuntime() }
        }
    }

    fun refreshAll() {
        analyses = analysisStore.load()
        viewModelScope.launch {
            if (deviceReport == null) {
                deviceReport = withContext(Dispatchers.IO) {
                    runCatching { collectDeviceReport(getApplication()) }.getOrNull()
                }
            }
            reloadRuntime()
        }
    }

    fun dismissOverlay() {
        if (overlay == Overlay.Analyzing) cancelAnalysis() else overlay = null
    }

    fun back() {
        if (overlay != null) {
            dismissOverlay()
        } else if (tab != Tab.HOME) {
            tab = Tab.HOME
        }
    }

    fun analyze(uri: Uri) {
        analysisJob?.cancel()
        overlay = Overlay.Analyzing
        analyzingName = null
        analysisJob = viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val metadata = withContext(Dispatchers.IO) { readMetadata(resolver, uri) }
            if (!isActive) return@launch
            analyzingName = metadata.name

            val inspected = withContext(Dispatchers.IO) {
                runCatching { openAndAnalyze(resolver, uri) }
                    .getOrElse { error ->
                        Inspection(
                            outcome = AnalysisOutcome.Failure(
                                error.message ?: "Analysis failed."
                            ),
                            loadReport = null,
                            imageReport = null,
                        )
                    }
            }
            if (!isActive) return@launch

            val view = AnalysisView(
                id = UUID.randomUUID().toString(),
                name = metadata.name,
                sizeBytes = metadata.sizeBytes,
                analyzedAt = System.currentTimeMillis(),
                outcome = inspected.outcome,
                loadReport = inspected.loadReport,
                imageReport = inspected.imageReport,
            )
            currentAnalysis = view
            readiness = null
            enginePlan = null
            analyses = (listOf(view) + analyses.filterNot {
                it.name == view.name && it.sizeBytes == view.sizeBytes
            }).take(MAX_HISTORY)
            withContext(Dispatchers.IO) { analysisStore.save(analyses) }
            overlay = Overlay.Analysis
        }
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
        analyzingName = null
        overlay = null
    }

    fun openAnalysis(view: AnalysisView) {
        currentAnalysis = view
        readiness = null
        enginePlan = null
        overlay = Overlay.Analysis
    }

    fun openLatestAnalysis() {
        val latest = currentAnalysis ?: analyses.firstOrNull() ?: return
        openAnalysis(latest)
    }

    fun quickRun() {
        val candidate = currentAnalysis?.takeIf {
            it.outcome is AnalysisOutcome.Success
        } ?: analyses.firstOrNull { it.outcome is AnalysisOutcome.Success }
        if (candidate == null) {
            notify("Inspect an executable first. Run readiness needs a parsed file.", true)
            return
        }
        openRunPreflight(candidate)
    }

    fun openRunPreflight() {
        val view = currentAnalysis ?: return
        openRunPreflight(view)
    }

    fun openRunPreflight(view: AnalysisView) {
        val analysis = (view.outcome as? AnalysisOutcome.Success)?.analysis
        if (analysis == null) {
            notify("This analysis failed, so no readiness check is possible.", true)
            return
        }
        val report = deviceReport ?: runCatching {
            collectDeviceReport(getApplication())
        }.getOrNull().also { deviceReport = it }
        val abis = report?.valueOf("Supported ABIs")
            ?.split(", ")
            ?.filter { it.isNotBlank() }
            ?: Build.SUPPORTED_ABIS.toList()
        val enginePackage = installedPackages.firstOrNull {
            it.manifest.engine != "custom"
        }
        val plan = NativeEngine.plan(
            EngineRequest(
                fileArchitecture = analysis.architecture,
                fileFormat = analysis.format,
                requiredAbi = "arm64-v8a",
                deviceAbi = abis.firstOrNull() ?: "unknown",
                androidSdk = Build.VERSION.SDK_INT,
                installedEngine = enginePackage?.manifest?.engine,
                signedPackage = installedPackages.any {
                    it.signature.isTrusted && it.manifest.engine != "custom"
                },
            )
        )
        enginePlan = plan
        readiness = RunReadinessEvaluator.evaluate(
            analysis = analysis,
            supportedAbis = abis,
            installedPackages = installedPackages.map { it.manifest },
            androidSdk = Build.VERSION.SDK_INT,
            enginePlan = plan,
            loadReport = view.loadReport,
            imageReport = view.imageReport,
            allPackagesTrusted = installedPackages.isNotEmpty() &&
                installedPackages.all { it.signature.isTrusted },
        )
        currentAnalysis = view
        overlay = Overlay.Preflight
    }

    fun openDeviceReport() {
        overlay = Overlay.Device
    }

    fun installPackage(uri: Uri) {
        if (busy != null) return
        viewModelScope.launch {
            busy = Busy("Copying package")
            val resolver = getApplication<Application>().contentResolver
            var temp: File? = null
            try {
                val metadata = withContext(Dispatchers.IO) { readMetadata(resolver, uri) }
                val copied = withContext(Dispatchers.IO) {
                    copyPackageToCache(resolver, uri)
                }
                temp = copied
                busy = Busy("Verifying package")
                val report = withContext(Dispatchers.IO) {
                    packageStore.install(copied, metadata.name)
                }
                reloadRuntime()
                packageNotice = PackageNotice(
                    title = "Installed ${report.manifest.id} ${report.manifest.version}",
                    details = listOf(
                        "${report.manifest.name} for ${report.manifest.architecture}.",
                        "Signature: ${report.signatureStatus}.",
                    ) + report.warnings,
                    isError = false,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                packageNotice = PackageNotice(
                    title = "Package not installed",
                    details = listOf(error.message ?: "The package could not be installed."),
                    isError = true,
                )
            } finally {
                temp?.let { file -> withContext(Dispatchers.IO) { file.delete() } }
                busy = null
                refreshStorage()
            }
        }
    }

    fun cancelDownload() {
        downloader?.cancel()
        downloadJob?.cancel()
        downloadJob = null
        downloader = null
        downloadProgress = null
        busy = null
        notify("Download cancelled. A partial file is kept in cache for a later resume.", false)
    }

    fun downloadAndInstall(url: String) {
        if (busy != null || downloadJob?.isActive == true) return
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            notify("Enter an HTTPS package URL first.", true)
            return
        }
        downloadJob = viewModelScope.launch {
            val target = File(
                File(getApplication<Application>().cacheDir, "package-downloads"),
                "download-${shortHash(trimmed)}.drp",
            )
            var installed = false
            var cancelled = false
            val activeDownloader = PackageDownloader()
            downloader = activeDownloader
            try {
                busy = Busy("Downloading package")
                downloadProgress = DownloadState(0, null)
                if (!target.parentFile.isDirectory && !target.parentFile.mkdirs()) {
                    throw IOException("Could not create a temporary download directory.")
                }
                var lastReported = 0L
                val result = withContext(Dispatchers.IO) {
                    activeDownloader.download(
                        urlText = trimmed,
                        destination = target,
                        onProgress = { progress ->
                            if (progress.bytesWritten - lastReported >= 256 * 1024 ||
                                progress.bytesWritten == progress.totalBytes
                            ) {
                                lastReported = progress.bytesWritten
                                viewModelScope.launch(Dispatchers.Main) {
                                    downloadProgress = DownloadState(
                                        progress.bytesWritten,
                                        progress.totalBytes,
                                    )
                                }
                            }
                        },
                    )
                }
                busy = Busy("Verifying package")
                val report = withContext(Dispatchers.IO) {
                    packageStore.install(result.file, trimmed)
                }
                installed = true
                reloadRuntime()
                packageNotice = PackageNotice(
                    title = "Installed ${report.manifest.id} ${report.manifest.version}",
                    details = listOf(
                        "${report.manifest.name} for ${report.manifest.architecture}.",
                        "Downloaded ${result.bytes} byte(s)" +
                            if (result.resumedFrom > 0) " after resuming at ${result.resumedFrom}." else ".",
                        "Signature: ${report.signatureStatus}.",
                    ) + report.warnings,
                    isError = false,
                )
            } catch (error: CancellationException) {
                cancelled = true
                throw error
            } catch (error: Exception) {
                if (error is DownloadException && error.message?.startsWith("Download cancelled") == true) {
                    cancelled = true
                } else {
                    packageNotice = PackageNotice(
                        title = "Package not installed",
                        details = listOf(
                            error.message ?: "The package could not be installed."
                        ),
                        isError = true,
                    )
                }
            } finally {
                if (installed || !cancelled) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        target.delete()
                        File(target.parentFile, target.name + ".part").delete()
                    }
                }
                downloader = null
                downloadJob = null
                downloadProgress = null
                busy = null
                refreshStorage()
            }
        }
    }

    fun verifyPackage(packageToVerify: InstalledRuntimePackage) {
        if (busy != null) return
        viewModelScope.launch {
            busy = Busy("Verifying installed files")
            try {
                val problems = withContext(Dispatchers.IO) { packageStore.verify(packageToVerify) }
                packageNotice = if (problems.isEmpty()) {
                    PackageNotice(
                        title = "Files and signature verified",
                        details = listOf(
                            "${packageToVerify.manifest.id} ${packageToVerify.manifest.version}",
                            "${packageToVerify.manifest.components.size} component file(s) " +
                                "passed the declared size and SHA-256 checks.",
                            "The manifest signature verifies against a pinned trust anchor.",
                        ),
                        isError = false,
                    )
                } else {
                    PackageNotice(
                        title = "Integrity check failed",
                        details = problems,
                        isError = true,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                packageNotice = PackageNotice(
                    title = "Verification failed",
                    details = listOf(error.message ?: "Unknown error."),
                    isError = true,
                )
            } finally {
                busy = null
            }
        }
    }

    fun removePackage(packageToRemove: InstalledRuntimePackage) {
        if (busy != null) return
        viewModelScope.launch {
            busy = Busy("Removing package files")
            try {
                withContext(Dispatchers.IO) { packageStore.remove(packageToRemove) }
                reloadRuntime()
                notify(
                    "Removed ${packageToRemove.manifest.id} " +
                        "${packageToRemove.manifest.version}.",
                    false,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                packageNotice = PackageNotice(
                    title = "Could not remove package",
                    details = listOf(error.message ?: "Unknown error."),
                    isError = true,
                )
            } finally {
                busy = null
                refreshStorage()
            }
        }
    }

    fun rollbackPackage(packageToRollback: InstalledRuntimePackage) {
        if (busy != null) return
        viewModelScope.launch {
            busy = Busy("Switching active version")
            val switched = withContext(Dispatchers.IO) {
                packageStore.rollback(packageToRollback)
            }
            reloadRuntime()
            busy = null
            notify(
                if (switched) {
                    "Active version for ${packageToRollback.manifest.id} was switched."
                } else {
                    "No previous version is available for ${packageToRollback.manifest.id}."
                },
                !switched,
            )
        }
    }

    fun deleteAnalysis(view: AnalysisView) {
        analyses = analyses.filterNot { it.id == view.id }
        if (currentAnalysis?.id == view.id) {
            currentAnalysis = null
            readiness = null
            enginePlan = null
        }
        viewModelScope.launch(Dispatchers.IO) { analysisStore.save(analyses) }
        notify("Removed the saved analysis for ${view.name}.", false)
    }

    fun clearHistory() {
        analyses = emptyList()
        currentAnalysis = null
        readiness = null
        enginePlan = null
        viewModelScope.launch(Dispatchers.IO) { analysisStore.save(emptyList()) }
        notify("Analysis history cleared. Runtime packages were not touched.", false)
    }

    fun exportDiagnostics() {
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                DiagnosticsBuilder.buildDiagnostics(
                    appVersion = BuildConfig.VERSION_NAME,
                    device = deviceReport ?: runCatching {
                        collectDeviceReport(getApplication())
                    }.getOrNull(),
                    analyses = analyses,
                    packages = installedPackages,
                    storage = storage,
                )
            }
            val id = ++nextEventId
            exportRequest = ExportRequest(
                id = id,
                fileName = "directrun-diagnostics-$id.json",
                mimeType = "application/json",
                content = content,
            )
        }
    }

    fun exportAnalysis() {
        val view = currentAnalysis ?: return
        exportAnalysis(view)
    }

    fun exportAnalysis(view: AnalysisView) {
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                DiagnosticsBuilder.buildAnalysisReport(
                    appVersion = BuildConfig.VERSION_NAME,
                    view = view,
                    readiness = readiness.takeIf { currentAnalysis?.id == view.id },
                    analysis = (view.outcome as? AnalysisOutcome.Success)?.analysis,
                )
            }
            val id = ++nextEventId
            exportRequest = ExportRequest(
                id = id,
                fileName = "${safeExportName(view.name, "executable")}-report.json",
                mimeType = "application/json",
                content = content,
            )
        }
    }

    fun consumeExport(id: Long) {
        if (exportRequest?.id == id) exportRequest = null
    }

    fun saveExport(uri: Uri) {
        val request = exportRequest ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver
                        .openOutputStream(uri, "wt")
                        ?.use { output -> output.write(request.content.toByteArray(Charsets.UTF_8)) }
                        ?: throw IOException("Could not open the selected destination.")
                }
            }
            consumeExport(request.id)
            notify(
                if (result.isSuccess) {
                    "Exported ${request.fileName}."
                } else {
                    "Export failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                },
                result.isFailure,
            )
        }
    }

    fun clearCache() {
        if (busy != null) return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                val cache = getApplication<Application>().cacheDir
                val size = directorySize(cache)
                cache.listFiles()?.forEach { it.deleteRecursively() }
                size
            }
            refreshStorage()
            notify("Cleared about ${removed / (1024 * 1024)} MiB of cache.", false)
        }
    }

    fun dismissMessage(id: Long) {
        if (message?.id == id) message = null
    }

    fun dismissPackageNotice() {
        packageNotice = null
    }

    private fun notify(text: String, isError: Boolean) {
        message = UiMessage(++nextEventId, text, isError)
    }

    /** Stable per-URL cache name so a cancelled download can resume. */
    private fun shortHash(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private suspend fun reloadRuntime() {
        val packages = withContext(Dispatchers.IO) { packageStore.installedPackages() }
        val snapshot = withContext(Dispatchers.IO) { buildStorageSnapshot() }
        installedPackages = packages
        storage = snapshot
    }

    private suspend fun refreshStorage() {
        val snapshot = withContext(Dispatchers.IO) { buildStorageSnapshot() }
        storage = snapshot
    }

    private fun buildStorageSnapshot(): StorageSnapshot {
        val cache = directorySize(getApplication<Application>().cacheDir)
        val free = StatFs(getApplication<Application>().filesDir.absolutePath).availableBytes
        return StorageSnapshot(
            packageBytes = packageStore.storageBytes(),
            cacheBytes = cache,
            freeBytes = free,
        )
    }

    private data class Inspection(
        val outcome: AnalysisOutcome,
        val loadReport: LoadReport?,
        val imageReport: ImageReport?,
    )

    private fun openAndAnalyze(
        resolver: ContentResolver,
        uri: Uri,
    ): Inspection {
        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: return Inspection(
                AnalysisOutcome.Failure("Could not open the selected file."),
                loadReport = null,
                imageReport = null,
            )
        return descriptor.use {
            val outcome = PeAnalyzer.analyze(it.fd)
            // Inspect and dry-run only a file the parser accepted, while the
            // descriptor is open. The dry run never executes or keeps memory.
            if (outcome is AnalysisOutcome.Success) {
                Inspection(
                    outcome = outcome,
                    loadReport = NativeEngine.load(it.fd),
                    imageReport = NativeEngine.dryRun(it.fd),
                )
            } else {
                Inspection(outcome, loadReport = null, imageReport = null)
            }
        }
    }

    private fun readMetadata(resolver: ContentResolver, uri: Uri): FileMetadata {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected file"
        var size = -1L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        name = cursor.getString(nameIndex)
                    }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        }
        return FileMetadata(name, size)
    }

    /**
     * Copies the user-selected package into an app cache file because ZIP
     * random access needs a real file. The source is never modified.
     */
    private fun copyPackageToCache(resolver: ContentResolver, uri: Uri): File {
        val directory = File(getApplication<Application>().cacheDir, "package-imports")
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Could not create a temporary package directory.")
        }
        val target = File(directory, "import-${UUID.randomUUID()}.drp")
        val limit = RuntimeManifestParser.MAX_TOTAL_BYTES + MAX_ARCHIVE_OVERHEAD_BYTES
        val available = StatFs(directory.absolutePath).availableBytes
        val input = resolver.openInputStream(uri)
            ?: throw IOException("Could not open the selected package.")
        try {
            input.use { source ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > limit) {
                            throw RuntimeInstallException("Package exceeds the size limit.")
                        }
                        if (total > available) {
                            throw RuntimeInstallException("Not enough free storage for the package.")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            return target
        } catch (error: Exception) {
            target.delete()
            throw error
        }
    }

    private fun directorySize(directory: File): Long {
        var total = 0L
        for (child in directory.listFiles().orEmpty()) {
            total += if (child.isDirectory) directorySize(child) else child.length()
        }
        return total
    }

    private companion object {
        const val MAX_HISTORY = 30
        const val MAX_ARCHIVE_OVERHEAD_BYTES = 512L * 1024 * 1024
    }
}
