package dev.directrun.core.device

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs

data class CapabilityRow(val label: String, val value: String)

data class DeviceReport(val rows: List<CapabilityRow>)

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

    val rows = mutableListOf(
        CapabilityRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}"),
        CapabilityRow("Android", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"),
        CapabilityRow("Supported ABIs", Build.SUPPORTED_ABIS.joinToString(", ")),
        CapabilityRow("CPU cores", Runtime.getRuntime().availableProcessors().toString()),
        CapabilityRow("RAM", formatBytes(memoryInfo.totalMem)),
        CapabilityRow(
            "OpenGL ES",
            activityManager.deviceConfigurationInfo.glEsVersion.ifBlank { "Not reported" },
        ),
        CapabilityRow(
            "Vulkan hardware",
            if (vulkanVersion) "Reported available" else "Not reported",
        ),
        CapabilityRow(
            "Vulkan feature level",
            if (vulkanLevel) "Reported available" else "Not reported",
        ),
        CapabilityRow("App storage free", formatBytes(storage.availableBytes)),
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        rows += CapabilityRow("Thermal status", thermalStatusName(powerManager.currentThermalStatus))
    } else {
        rows += CapabilityRow("Thermal status", "Not available on this Android version")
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
