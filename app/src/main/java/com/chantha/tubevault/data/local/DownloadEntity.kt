package com.chantha.tubevault.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.chantha.tubevault.domain.model.DownloadItem
import com.chantha.tubevault.domain.model.DownloadStatus
import com.chantha.tubevault.domain.model.MediaKind

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val videoId: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val mediaKind: String,
    val formatSelector: String,
    val formatLabel: String,
    val containerExt: String,
    val status: String,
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
) {
    fun toDomain(): DownloadItem = DownloadItem(
        id = id,
        sourceUrl = sourceUrl,
        videoId = videoId,
        title = title,
        uploader = uploader,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        mediaKind = runCatching { MediaKind.valueOf(mediaKind) }.getOrDefault(MediaKind.VIDEO),
        formatSelector = formatSelector,
        formatLabel = formatLabel,
        containerExt = containerExt,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED),
        progressPercent = progressPercent,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        speedLabel = speedLabel,
        etaSeconds = etaSeconds,
        localPath = localPath,
        contentUri = contentUri,
        errorMessage = errorMessage,
        isFavorite = isFavorite,
        lastPositionMs = lastPositionMs,
        embedThumbnail = embedThumbnail,
        embedMetadata = embedMetadata,
        embedSubtitles = embedSubtitles,
        createdAtMs = createdAtMs,
        completedAtMs = completedAtMs
    )

    companion object {
        fun fromDomain(item: DownloadItem): DownloadEntity = DownloadEntity(
            id = item.id,
            sourceUrl = item.sourceUrl,
            videoId = item.videoId,
            title = item.title,
            uploader = item.uploader,
            thumbnailUrl = item.thumbnailUrl,
            durationSeconds = item.durationSeconds,
            mediaKind = item.mediaKind.name,
            formatSelector = item.formatSelector,
            formatLabel = item.formatLabel,
            containerExt = item.containerExt,
            status = item.status.name,
            progressPercent = item.progressPercent,
            downloadedBytes = item.downloadedBytes,
            totalBytes = item.totalBytes,
            speedLabel = item.speedLabel,
            etaSeconds = item.etaSeconds,
            localPath = item.localPath,
            contentUri = item.contentUri,
            errorMessage = item.errorMessage,
            isFavorite = item.isFavorite,
            lastPositionMs = item.lastPositionMs,
            embedThumbnail = item.embedThumbnail,
            embedMetadata = item.embedMetadata,
            embedSubtitles = item.embedSubtitles,
            createdAtMs = item.createdAtMs,
            completedAtMs = item.completedAtMs
        )
    }
}
