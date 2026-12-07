package dev.directrun.core.runtime

import android.content.Context
import android.os.Build
import android.os.StatFs
import com.google.gson.Gson
import dev.directrun.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

data class InstalledRuntimePackage(
    val manifest: RuntimeManifest,
    val directory: File,
    val installedAt: Long,
    val sourceName: String,
    val active: Boolean,
    val previous: Boolean,
    val signature: SignatureVerification,
)

data class RuntimeInstallReport(
    val manifest: RuntimeManifest,
    val warnings: List<String>,
    val signatureStatus: String,
    val signature: SignatureVerification,
)

class RuntimeInstallException(message: String) : IOException(message)

/**
 * Manages verified runtime packages in app-private storage. A package is
 * installed atomically and never executed. A package is installed only when
 * its manifest signature verifies against a pinned trust anchor and its
 * required dependencies are already installed.
 */
class RuntimePackageStore(
    private val context: Context,
    private val anchors: List<TrustAnchor> =
        DirectRunTrustAnchors.forBuild(BuildConfig.DEBUG),
) {
    private val gson = Gson()
    private val packagesRoot = File(context.filesDir, "runtime/packages")
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun installedPackages(): List<InstalledRuntimePackage> {
        ensureRoot()
        val pointers = loadBook().packages
        val result = mutableListOf<InstalledRuntimePackage>()
        val ids = packagesRoot.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }.orEmpty()
        for (idDir in ids) {
            for (versionDir in idDir.listFiles()?.filter { it.isDirectory }.orEmpty()) {
                val manifest = readInstalledManifest(versionDir) ?: continue
                val metadata = readMetadata(versionDir)
                val pointer = pointers[manifest.id]
                result += InstalledRuntimePackage(
                    manifest = manifest,
                    directory = versionDir,
                    installedAt = metadata.installedAt,
                    sourceName = metadata.sourceName,
                    active = pointer?.active == manifest.version,
                    previous = pointer?.previous == manifest.version,
                    signature = RuntimeSignatureVerifier.verify(manifest, anchors),
                )
            }
        }
        return result.sortedWith(
            compareBy<InstalledRuntimePackage> { it.manifest.id }
                .thenByDescending { it.installedAt }
        )
    }

    fun install(archive: File, sourceName: String): RuntimeInstallReport {
        val manifest = RuntimePackageArchive.readManifest(archive)

        // Trust comes only from a pinned anchor. A declared signature is not
        // evidence; there is no install path for unsigned or invalid packages.
        val signature = RuntimeSignatureVerifier.verify(manifest, anchors)
        if (!signature.isTrusted) {
            throw RuntimeInstallException(
                "Package signature is not trusted: ${signature.detail} " +
                    "DirectRun installs only packages signed by a pinned key."
            )
        }

        if (manifest.minAndroidSdk > Build.VERSION.SDK_INT) {
            throw RuntimeInstallException(
                "Package requires Android API ${manifest.minAndroidSdk}; this device runs " +
                    "API ${Build.VERSION.SDK_INT}."
            )
        }
        if (manifest.abi !in Build.SUPPORTED_ABIS) {
            throw RuntimeInstallException(
                "Package targets ${manifest.abi}, which this device does not support."
            )
        }

        val resolution = RuntimeDependencyResolver.resolve(
            packageId = manifest.id,
            dependencies = manifest.dependencies,
            installed = installedVersions(),
        )
        if (!resolution.satisfied) {
            throw RuntimeInstallException(
                "Package dependencies are not satisfied: " +
                    resolution.blockers.joinToString(" ")
            )
        }

        val available = StatFs(context.filesDir.absolutePath).availableBytes
        val required = manifest.totalBytes + STORAGE_MARGIN_BYTES
        if (available < required) {
            throw RuntimeInstallException(
                "Not enough free storage. Need about ${required / (1024 * 1024)} MiB."
            )
        }

        ensureRoot()
        val idDir = File(packagesRoot, manifest.id)
        val target = File(idDir, manifest.version)
        if (target.exists()) {
            throw RuntimeInstallException(
                "Version ${manifest.version} of ${manifest.id} is already installed."
            )
        }

        val staging = File(packagesRoot, ".staging-${UUID.randomUUID()}")
        try {
            RuntimePackageArchive.verifyAndExtract(archive, manifest, staging)
            FileOutputStream(File(staging, METADATA_ENTRY)).use { output ->
                output.write(
                    gson.toJson(
                        InstallMetadata(
                            installedAt = System.currentTimeMillis(),
                            sourceName = sourceName.take(200),
                            verified = true,
                        )
                    ).toByteArray(Charsets.UTF_8)
                )
            }
            if (!idDir.mkdirs() && !idDir.isDirectory) {
                throw RuntimeInstallException("Could not create the package directory.")
            }
            if (!staging.renameTo(target)) {
                throw RuntimeInstallException("Could not move the package into place.")
            }
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }

        updatePointersForInstall(manifest)
        return RuntimeInstallReport(
            manifest = manifest,
            warnings = buildWarnings(manifest, resolution),
            signatureStatus = signature.describe(),
            signature = signature,
        )
    }

    fun verify(packageToVerify: InstalledRuntimePackage): List<String> {
        val problems = RuntimePackageArchive.verifyInstalled(
            packageToVerify.directory,
            packageToVerify.manifest,
        ).toMutableList()

        val onDisk = readInstalledManifest(packageToVerify.directory)
        if (onDisk == null) {
            problems += "manifest.json is missing or no longer valid."
        } else {
            if (onDisk != packageToVerify.manifest) {
                problems += "manifest.json changed since the package was listed."
            }
            val signature = RuntimeSignatureVerifier.verify(onDisk, anchors)
            if (!signature.isTrusted) {
                problems += "Signature is not trusted: ${signature.detail}"
            }
        }
        return problems
    }

    fun remove(packageToRemove: InstalledRuntimePackage) {
        val target = safePackageDirectory(packageToRemove.directory)
            ?: throw RuntimeInstallException("Package directory is outside app storage.")
        if (!target.deleteRecursively()) {
            throw RuntimeInstallException("Could not remove all package files.")
        }

        val book = loadBook().packages.toMutableMap()
        val pointer = book[packageToRemove.manifest.id]
        if (pointer != null) {
            var active = pointer.active
            var previous = pointer.previous
            if (active == packageToRemove.manifest.version) {
                active = previous?.takeIf { versionExists(packageToRemove.manifest.id, it) }
                previous = null
            } else if (previous == packageToRemove.manifest.version) {
                previous = null
            }
            book[packageToRemove.manifest.id] = PackagePointer(active = active, previous = previous)
        }
        saveBook(PointerBook(book))

        val idDir = target.parentFile
        if (idDir != null && idDir.isDirectory && idDir.listFiles().isNullOrEmpty()) {
            idDir.delete()
        }
    }

    fun rollback(packageToActivate: InstalledRuntimePackage): Boolean {
        val id = packageToActivate.manifest.id
        val book = loadBook().packages.toMutableMap()
        val pointer = book[id] ?: return false
        val previousVersion = pointer.previous ?: return false
        if (!versionExists(id, previousVersion)) return false
        val currentActive = pointer.active
        book[id] = PackagePointer(active = previousVersion, previous = currentActive)
        saveBook(PointerBook(book))
        return true
    }

    fun storageBytes(): Long {
        ensureRoot()
        return directorySize(packagesRoot, 0)
    }

    private fun updatePointersForInstall(manifest: RuntimeManifest) {
        val book = loadBook().packages.toMutableMap()
        val old = book[manifest.id]
        book[manifest.id] = PackagePointer(
            active = manifest.version,
            previous = old?.active,
        )
        saveBook(PointerBook(book))
    }

    private fun buildWarnings(
        manifest: RuntimeManifest,
        resolution: DependencyResolution,
    ): List<String> {
        val warnings = mutableListOf<String>()
        warnings += resolution.warnings
        if (manifest.components.isEmpty()) {
            warnings += "Package declares no component files."
        }
        if (manifest.architecture != "arm64") {
            warnings += "Package targets ${manifest.architecture}. DirectRun has no " +
                "working CPU translator in this build."
        }
        warnings += "No execution engine is integrated. Installing a package does not " +
            "make Windows applications runnable."
        return warnings
    }

    private fun installedVersions(): Map<String, List<String>> =
        installedPackages().groupBy(
            keySelector = { it.manifest.id },
            valueTransform = { it.manifest.version },
        )

    private fun readInstalledManifest(directory: File): RuntimeManifest? {
        val file = File(directory, RuntimePackageArchive.MANIFEST_ENTRY)
        if (!file.isFile || file.length() > RuntimeManifestParser.MAX_MANIFEST_BYTES) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return when (val result = RuntimeManifestParser.parse(bytes)) {
            is ManifestResult.Valid -> result.manifest
            is ManifestResult.Invalid -> null
        }
    }

    private fun readMetadata(directory: File): InstallMetadata {
        val file = File(directory, METADATA_ENTRY)
        if (!file.isFile) return InstallMetadata()
        return runCatching {
            gson.fromJson(file.readText(Charsets.UTF_8), InstallMetadata::class.java)
        }.getOrNull() ?: InstallMetadata()
    }

    private fun versionExists(id: String, version: String): Boolean {
        val dir = File(File(packagesRoot, id), version)
        return dir.isDirectory && File(dir, RuntimePackageArchive.MANIFEST_ENTRY).isFile
    }

    private fun safePackageDirectory(directory: File): File? {
        val root = runCatching { packagesRoot.canonicalFile }.getOrNull() ?: return null
        val target = runCatching { directory.canonicalFile }.getOrNull() ?: return null
        return if (target.path.startsWith(root.path + File.separator)) target else null
    }

    private fun ensureRoot() {
        if (!packagesRoot.isDirectory) packagesRoot.mkdirs()
    }

    private fun loadBook(): PointerBook {
        val raw = prefs.getString(KEY_POINTERS, null) ?: return PointerBook()
        return runCatching {
            gson.fromJson(raw, PointerBook::class.java)
        }.getOrNull() ?: PointerBook()
    }

    private fun saveBook(book: PointerBook) {
        prefs.edit().putString(KEY_POINTERS, gson.toJson(book)).apply()
    }

    private fun directorySize(directory: File, depth: Int): Long {
        if (depth > 8) return 0
        var total = 0L
        val children = directory.listFiles() ?: return 0
        for (child in children) {
            total += if (child.isDirectory) directorySize(child, depth + 1) else child.length()
        }
        return total
    }

    private data class InstallMetadata(
        val installedAt: Long = 0,
        val sourceName: String = "",
        val verified: Boolean = false,
    )

    private data class PackagePointer(
        val active: String? = null,
        val previous: String? = null,
    )

    private data class PointerBook(
        val packages: Map<String, PackagePointer> = emptyMap(),
    )

    private companion object {
        const val PREFS_NAME = "directrun.runtime.v1"
        const val KEY_POINTERS = "pointers"
        const val METADATA_ENTRY = "install.json"
        const val STORAGE_MARGIN_BYTES = 64L * 1024 * 1024
    }
}
