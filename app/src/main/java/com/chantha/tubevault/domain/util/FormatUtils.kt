package com.chantha.tubevault.domain.util

import java.util.Locale
import kotlin.math.abs

/**
 * Formatting helpers for durations, file sizes, view counts, filenames, and progress speeds.
 */
object FormatUtils {

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0:00"
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, secs)
        }
    }

    fun formatDurationMs(milliseconds: Long): String {
        return formatDuration((milliseconds / 1000L).coerceAtLeast(0L))
    }

    fun formatFileSize(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatViewCount(views: Long?): String {
        if (views == null || views < 0L) return ""
        val absViews = abs(views)
        return when {
            absViews >= 1_000_000_000L -> String.format(Locale.US, "%.1fB views", absViews / 1_000_000_000.0)
            absViews >= 1_000_000L -> String.format(Locale.US, "%.1fM views", absViews / 1_000_000.0)
            absViews >= 1_000L -> String.format(Locale.US, "%.1fK views", absViews / 1_000.0)
            else -> "$absViews views"
        }
    }

    fun formatEta(etaSeconds: Long?): String {
        if (etaSeconds == null || etaSeconds <= 0L) return ""
        return when {
            etaSeconds >= 3600 -> "${etaSeconds / 3600}h ${(etaSeconds % 3600) / 60}m left"
            etaSeconds >= 60 -> "${etaSeconds / 60}m ${etaSeconds % 60}s left"
            else -> "${etaSeconds}s left"
        }
    }

    fun sanitizeFileName(raw: String, maxLength: Int = 80): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\x00-\x1F]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim { it == '.' || it == ' ' || it == '_' }
            .ifEmpty { "tubevault_media" }
        return if (cleaned.length > maxLength) cleaned.take(maxLength).trimEnd('.', ' ', '_') else cleaned
    }

    fun parseUploadDate(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.length != 8 || raw.any { !it.isDigit() }) return null
        val year = raw.substring(0, 4)
        val month = raw.substring(4, 6)
        val day = raw.substring(6, 8)
        return "$year-$month-$day"
    }

    fun mimeTypeForExtension(ext: String): String {
        return when (ext.lowercase(Locale.US)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            else -> "application/octet-stream"
        }
    }
}
