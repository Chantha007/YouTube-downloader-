package com.chantha.tubevault.domain.model

enum class DownloadStatus {
    QUEUED,
    PREPARING,
    DOWNLOADING,
    MERGING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isActive: Boolean
        get() = this == PREPARING || this == DOWNLOADING || this == MERGING

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

/**
 * Domain representation of a download queue item or saved library media file.
 */
data class DownloadItem(
    val id: String,
    val sourceUrl: String,
    val videoId: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val mediaKind: MediaKind,
    val formatSelector: String,
    val formatLabel: String,
    val containerExt: String,
    val status: DownloadStatus,
    val progressPercent: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedLabel: String?,
    val etaSeconds: Long?,
    val localPath: String?,
    val contentUri: String?,
    val errorMessage: String?,
    val isFavorite: Boolean,
    val lastPositionMs: Long,
    val embedThumbnail: Boolean,
    val embedMetadata: Boolean,
    val embedSubtitles: Boolean,
    val createdAtMs: Long,
    val completedAtMs: Long?
)

enum class LibraryFilter(val label: String) {
    ALL("All"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    FAVORITES("Favorites")
}

enum class LibrarySort(val label: String) {
    NEWEST("Newest"),
    TITLE("Title"),
    SIZE("Size"),
    DURATION("Duration")
}
