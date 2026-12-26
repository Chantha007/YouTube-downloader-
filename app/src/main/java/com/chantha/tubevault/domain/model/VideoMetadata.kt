package com.chantha.tubevault.domain.model

/**
 * Normalized metadata extracted from a video URL via yt-dlp.
 */
data class VideoMetadata(
    val id: String,
    val sourceUrl: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val viewCount: Long?,
    val uploadDate: String?,
    val description: String?,
    val isLive: Boolean = false,
    val formats: List<FormatOption> = emptyList(),
    val directStreamUrl: String? = null,
    val extractor: String? = null
)
