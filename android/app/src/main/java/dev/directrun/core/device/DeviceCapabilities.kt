package dev.directrun.core.device

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs

data class CapabilityRow(
    val category: String,
    val label: String,
    val value: String,
)

data class DeviceReport(val rows: List<CapabilityRow>) {
    val categories: List<String> get() = rows.map { it.category }.distinct()

    fun categoryRows(category: String): List<CapabilityRow> =
        rows.filter { it.category == category }

    fun valueOf(label: String): String? =
        rows.firstOrNull { it.label == label }?.value
}

object CapabilityCategory {
    const val SYSTEM = "System"
    const val MEMORY = "Memory and CPU"
    const val GRAPHICS = "Graphics"
    const val STORAGE = "Storage"
    const val THERMAL = "Thermal"
}

/**
 * Collects only information exposed by documented Android APIs. Vendor strings
 * are not treated as proof of GPU driver compatibility.
 */
fun collectDeviceReport(context: Context): DeviceReport {
    val packageManager = context.packageManager
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memoryInfo = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
    val storage = StatFs(context.filesDir.absolutePath)

    val vulkanVersion = packageManager.hasSystemFeature(
        PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
    )
    val vulkanLevel = packageManager.hasSystemFeature(
        PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL
    )
    val vulkanCompute = packageManager.hasSystemFeature(
        PackageManager.FEATURE_VULKAN_HARDWARE_COMPUTE
    )

    val rows = mutableListOf(
        CapabilityRow(CapabilityCategory.SYSTEM, "Device", "${Build.MANUFACTURER} ${Build.MODEL}"),
        CapabilityRow(
            CapabilityCategory.SYSTEM,
            "Android",
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        ),
        CapabilityRow(
            CapabilityCategory.SYSTEM,
            "Security patch",
            Build.VERSION.SECURITY_PATCH.ifBlank { "Not reported" },
        ),
        CapabilityRow(
            CapabilityCategory.SYSTEM,
            "Supported ABIs",
            Build.SUPPORTED_ABIS.joinToString(", "),
        ),
        CapabilityRow(
            CapabilityCategory.SYSTEM,
            "64-bit ABIs",
            Build.SUPPORTED_64_BIT_ABIS.joinToString(", ").ifBlank { "None reported" },
        ),
        CapabilityRow(
            CapabilityCategory.MEMORY,
            "CPU cores",
            Runtime.getRuntime().availableProcessors().toString(),
        ),
        CapabilityRow(CapabilityCategory.MEMORY, "RAM", formatBytes(memoryInfo.totalMem)),
        CapabilityRow(
            CapabilityCategory.MEMORY,
            "Memory class",
            "${activityManager.memoryClass} MiB",
        ),
        CapabilityRow(
            CapabilityCategory.MEMORY,
            "Low-RAM device",
            if (activityManager.isLowRamDevice) "Reported yes" else "Reported no",
        ),
        CapabilityRow(
            CapabilityCategory.MEMORY,
            "Low-memory threshold",
            formatBytes(memoryInfo.threshold),
        ),
        CapabilityRow(
            CapabilityCategory.GRAPHICS,
            "OpenGL ES",
            activityManager.deviceConfigurationInfo.glEsVersion.ifBlank { "Not reported" },
        ),
        CapabilityRow(
            CapabilityCategory.GRAPHICS,
            "Vulkan hardware",
            if (vulkanVersion) "Reported available" else "Not reported",
        ),
        CapabilityRow(
            CapabilityCategory.GRAPHICS,
            "Vulkan feature level",
            if (vulkanLevel) "Reported available" else "Not reported",
        ),
        CapabilityRow(
            CapabilityCategory.GRAPHICS,
            "Vulkan compute",
            if (vulkanCompute) "Reported available" else "Not reported",
        ),
        CapabilityRow(
            CapabilityCategory.STORAGE,
            "App storage free",
            formatBytes(storage.availableBytes),
        ),
        CapabilityRow(
            CapabilityCategory.STORAGE,
            "App storage total",
            formatBytes(storage.totalBytes),
        ),
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        rows += CapabilityRow(
            CapabilityCategory.THERMAL,
            "Thermal status",
            thermalStatusName(powerManager.currentThermalStatus),
        )
    } else {
        rows += CapabilityRow(
            CapabilityCategory.THERMAL,
            "Thermal status",
            "Not available on this Android version",
        )
    }

    return DeviceReport(rows)
}

private fun thermalStatusName(status: Int): String = when (status) {
    PowerManager.THERMAL_STATUS_NONE -> "Nominal"
    PowerManager.THERMAL_STATUS_LIGHT -> "Light"
    PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
    PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
    PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
    PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
    PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown imminent"
    else -> "Unknown ($status)"
}

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "Unknown"
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIndex = -1
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        ++unitIndex
    }
    return String.format("%.1f %s", value, units[unitIndex])
}
