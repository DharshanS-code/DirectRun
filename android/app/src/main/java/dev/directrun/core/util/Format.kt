package dev.directrun.core.util

import java.text.DateFormat
import java.util.Date

fun formatTimestamp(millis: Long): String {
    if (millis <= 0) return "Unknown time"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(millis))
}

fun formatDateTime(millis: Long): String = formatTimestamp(millis)

fun formatCount(value: Int, singular: String, plural: String = "${singular}s"): String =
    "$value ${if (value == 1) singular else plural}"

fun safeExportName(fileName: String, fallback: String): String {
    val stem = fileName.substringBeforeLast('.').ifBlank { fallback }
    val cleaned = stem.map { character ->
        if (character.isLetterOrDigit() || character == '-' || character == '_') {
            character
        } else {
            '-'
        }
    }.joinToString("").trim('-').take(48)
    return cleaned.ifBlank { fallback }
}
