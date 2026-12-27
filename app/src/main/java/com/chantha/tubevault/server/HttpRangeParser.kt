package com.chantha.tubevault.server

/**
 * Pure Kotlin parser for single-range HTTP `Range: bytes=...` headers.
 * Used to support instant seeking in HTML5 <video> and <audio> browser players.
 */
data class ByteRange(
    val start: Long,
    val end: Long
) {
    val contentLength: Long
        get() = (end - start) + 1L

    fun toContentRangeHeader(totalSize: Long): String = "bytes $start-$end/$totalSize"
}

object HttpRangeParser {

    /**
     * Parses a `Range` header value against [totalSize].
     * Returns null if the header is absent, malformed, or unsatisfiable (caller can return 416 or 200).
     */
    fun parse(rangeHeader: String?, totalSize: Long): ByteRange? {
        if (rangeHeader.isNullOrBlank() || totalSize <= 0L) return null
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null

        val spec = trimmed.substringAfter("=").substringBefore(",").trim()
        val dashIdx = spec.indexOf('-')
        if (dashIdx < 0) return null

        val startPart = spec.substring(0, dashIdx).trim()
        val endPart = spec.substring(dashIdx + 1).trim()

        return try {
            when {
                startPart.isEmpty() && endPart.isNotEmpty() -> {
                    val suffixLength = endPart.toLong()
                    if (suffixLength <= 0L) return null
                    val start = (totalSize - suffixLength).coerceAtLeast(0L)
                    ByteRange(start = start, end = totalSize - 1L)
                }
                startPart.isNotEmpty() -> {
                    val start = startPart.toLong()
                    if (start < 0L || start >= totalSize) return null
                    val end = if (endPart.isEmpty()) {
                        totalSize - 1L
                    } else {
                        endPart.toLong().coerceAtMost(totalSize - 1L)
                    }
                    if (end < start) return null
                    ByteRange(start = start, end = end)
                }
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }
}
