package com.chantha.tubevault.data.repository

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.chantha.tubevault.data.local.DownloadDao
import com.chantha.tubevault.data.local.DownloadEntity
import com.chantha.tubevault.data.storage.MediaStorePublisher
import com.chantha.tubevault.domain.model.DownloadItem
import com.chantha.tubevault.domain.model.DownloadStatus
import com.chantha.tubevault.domain.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Manages the offline media library: favorites, rename, delete, resume position, and local file import.
 */
class MediaRepository(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val publisher: MediaStorePublisher
) {

    suspend fun toggleFavorite(id: String, current: Boolean) {
        downloadDao.setFavorite(id, !current)
    }

    suspend fun rename(id: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isNotEmpty()) {
            downloadDao.updateTitle(id, trimmed)
        }
    }

    suspend fun savePlaybackPosition(id: String, positionMs: Long) {
        downloadDao.updateLastPosition(id, positionMs.coerceAtLeast(0L))
    }

    suspend fun deleteItem(item: DownloadItem, deleteFromStorage: Boolean) {
        if (deleteFromStorage) {
            publisher.deleteMedia(item.contentUri, item.localPath)
        }
        downloadDao.deleteById(item.id)
    }

    /**
     * Imports a user-selected local video or audio file into the TubeVault library via SAF.
     */
    suspend fun importLocalUri(uri: Uri): Result<DownloadItem> = withContext(Dispatchers.IO) {
        runCatching {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri).orEmpty()
            var displayName = "Imported Media"
            var sizeBytes = 0L

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }

            val durationSec = runCatching {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                retriever.release()
                ms / 1000L
            }.getOrDefault(0L)

            val ext = displayName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
            val isAudio = mimeType.startsWith("audio/") || ext in setOf("mp3", "m4a", "opus", "ogg", "wav", "flac")
            val title = displayName.substringBeforeLast('.').ifBlank { displayName }

            val item = DownloadItem(
                id = UUID.randomUUID().toString(),
                sourceUrl = uri.toString(),
                videoId = "local_${System.currentTimeMillis()}",
                title = title,
                uploader = "Local Storage",
                thumbnailUrl = null,
                durationSeconds = durationSec,
                mediaKind = if (isAudio) MediaKind.AUDIO else MediaKind.VIDEO,
                formatSelector = "local",
                formatLabel = if (ext.isNotBlank()) ext.uppercase() else if (isAudio) "Audio" else "Video",
                containerExt = ext.ifBlank { if (isAudio) "m4a" else "mp4" },
                status = DownloadStatus.COMPLETED,
                progressPercent = 100f,
                downloadedBytes = sizeBytes,
                totalBytes = sizeBytes,
                speedLabel = null,
                etaSeconds = null,
                localPath = null,
                contentUri = uri.toString(),
                errorMessage = null,
                isFavorite = false,
                lastPositionMs = 0L,
                embedThumbnail = false,
                embedMetadata = false,
                embedSubtitles = false,
                createdAtMs = System.currentTimeMillis(),
                completedAtMs = System.currentTimeMillis()
            )
            downloadDao.upsert(DownloadEntity.fromDomain(item))
            item
        }
    }

    suspend fun clearCache(): Long = publisher.clearStagingCache()
}
