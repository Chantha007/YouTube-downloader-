package com.chantha.tubevault.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.chantha.tubevault.data.engine.YtDlpEngine
import com.chantha.tubevault.data.local.DownloadDao
import com.chantha.tubevault.data.local.DownloadEntity
import com.chantha.tubevault.data.local.SearchHistoryEntity
import com.chantha.tubevault.data.local.SettingsDataStore
import com.chantha.tubevault.data.storage.MediaStorePublisher
import com.chantha.tubevault.domain.model.DownloadItem
import com.chantha.tubevault.domain.model.DownloadRequestConfig
import com.chantha.tubevault.domain.model.DownloadStatus
import com.chantha.tubevault.domain.model.VideoMetadata
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID

/**
 * Coordinates metadata fetching, download queue state in Room, yt-dlp execution, and Scoped Storage publishing.
 */
class DownloadRepository(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val settingsDataStore: SettingsDataStore,
    private val engine: YtDlpEngine,
    private val publisher: MediaStorePublisher
) {

    fun observeQueue(): Flow<List<DownloadItem>> =
        downloadDao.observeQueue().map { list -> list.map { it.toDomain() } }

    fun observeCompleted(): Flow<List<DownloadItem>> =
        downloadDao.observeCompleted().map { list -> list.map { it.toDomain() } }

    fun observeAll(): Flow<List<DownloadItem>> =
        downloadDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeRecentHistory(): Flow<List<SearchHistoryEntity>> =
        downloadDao.observeRecentHistory()

    fun observeTotalCompletedBytes(): Flow<Long> =
        downloadDao.observeTotalCompletedBytes()

    suspend fun updateYtDlpEngine(channel: com.chantha.tubevault.domain.model.YtDlpChannel = com.chantha.tubevault.domain.model.YtDlpChannel.NIGHTLY): Result<String> {
        return engine.updateEngine(channel).onSuccess {
            val ver = engine.getVersion()
            if (ver.isNotBlank() && ver != "Unavailable") {
                settingsDataStore.updateYtDlpVersion(ver)
            }
            settingsDataStore.updateYtDlpChannel(channel)
        }
    }

    suspend fun fetchMetadata(url: String): Result<VideoMetadata> {
        return engine.fetchMetadata(url).onSuccess { meta ->
            downloadDao.upsertHistory(
                SearchHistoryEntity(
                    url = meta.sourceUrl,
                    title = meta.title,
                    uploader = meta.uploader,
                    thumbnailUrl = meta.thumbnailUrl,
                    durationSeconds = meta.durationSeconds,
                    lastFetchedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun enqueueDownload(
        metadata: VideoMetadata,
        config: DownloadRequestConfig
    ): DownloadItem {
        val item = DownloadItem(
            id = UUID.randomUUID().toString(),
            sourceUrl = metadata.sourceUrl,
            videoId = metadata.id,
            title = metadata.title,
            uploader = metadata.uploader,
            thumbnailUrl = metadata.thumbnailUrl,
            durationSeconds = metadata.durationSeconds,
            mediaKind = config.mediaKind,
            formatSelector = config.formatSelector,
            formatLabel = config.formatLabel,
            containerExt = config.containerExt,
            status = DownloadStatus.QUEUED,
            progressPercent = 0f,
            downloadedBytes = 0L,
            totalBytes = 0L,
            speedLabel = null,
            etaSeconds = null,
            localPath = null,
            contentUri = null,
            errorMessage = null,
            isFavorite = false,
            lastPositionMs = 0L,
            embedThumbnail = config.embedThumbnail,
            embedMetadata = config.embedMetadata,
            embedSubtitles = config.embedSubtitles,
            createdAtMs = System.currentTimeMillis(),
            completedAtMs = null
        )
        downloadDao.upsert(DownloadEntity.fromDomain(item))
        return item
    }

    suspend fun getById(id: String): DownloadItem? = downloadDao.getById(id)?.toDomain()

    suspend fun getNextQueued(): DownloadItem? = downloadDao.getNextQueued()?.toDomain()

    suspend fun resetInterruptedActive() = downloadDao.resetInterruptedActive()

    suspend fun markPreparing(id: String) {
        downloadDao.updateProgress(id, DownloadStatus.PREPARING.name, 0f, null, null)
    }

    suspend fun markCancelled(id: String) {
        engine.cancel(id)
        downloadDao.markCancelled(id)
    }

    suspend fun retry(id: String) {
        downloadDao.resetToQueued(id)
    }

    suspend fun deleteQueueItem(id: String) {
        engine.cancel(id)
        downloadDao.deleteById(id)
    }

    suspend fun clearInactiveQueue() {
        downloadDao.clearInactiveQueue()
    }

    suspend fun deleteHistory(url: String) {
        downloadDao.deleteHistory(url)
    }

    suspend fun clearHistory() {
        downloadDao.clearHistory()
    }

    /**
     * Runs a single queued download synchronously inside the foreground service worker.
     */
    suspend fun runDownloadJob(
        item: DownloadItem,
        onProgress: (percent: Float, etaSeconds: Long?, speedLabel: String?) -> Unit
    ): Result<DownloadItem> {
        val settings = settingsDataStore.settingsFlow.first()
        if (settings.wifiOnly && !isOnUnmeteredNetwork()) {
            val msg = "Waiting for Wi-Fi (Wi-Fi-only downloads enabled in Settings)"
            downloadDao.markFailed(item.id, msg)
            return Result.failure(IllegalStateException(msg))
        }

        val jobDir = File(publisher.stagingRootDir(), item.id).apply { mkdirs() }
        return try {
            downloadDao.updateProgress(item.id, DownloadStatus.PREPARING.name, 0f, null, null)

            val config = DownloadRequestConfig(
                formatSelector = item.formatSelector,
                formatLabel = item.formatLabel,
                mediaKind = item.mediaKind,
                containerExt = item.containerExt,
                embedThumbnail = item.embedThumbnail,
                embedMetadata = item.embedMetadata,
                embedSubtitles = item.embedSubtitles
            )

            val engineResult = engine.executeDownload(
                processId = item.id,
                sourceUrl = item.sourceUrl,
                outputDir = jobDir,
                config = config,
                useAria2c = settings.useAria2c
            ) { progress ->
                onProgress(progress.percent, progress.etaSeconds, progress.speedLabel)
            }

            val stagedFile = engineResult.getOrElse { error ->
                val current = downloadDao.getById(item.id)
                if (current?.status != DownloadStatus.CANCELLED.name) {
                    downloadDao.markFailed(item.id, error.message ?: "Download failed")
                }
                return Result.failure(error)
            }

            downloadDao.updateProgress(item.id, DownloadStatus.MERGING.name, 99f, null, "Saving…")

            val published = publisher.publish(stagedFile, item.title).getOrElse { error ->
                downloadDao.markFailed(item.id, error.message ?: "Failed to save file")
                return Result.failure(error)
            }

            val completedAt = System.currentTimeMillis()
            downloadDao.markCompleted(
                id = item.id,
                totalBytes = published.sizeBytes,
                localPath = published.localPath,
                contentUri = published.contentUri.toString(),
                containerExt = published.extension,
                completedAtMs = completedAt
            )

            val updated = downloadDao.getById(item.id)?.toDomain()
                ?: item.copy(
                    status = DownloadStatus.COMPLETED,
                    progressPercent = 100f,
                    totalBytes = published.sizeBytes,
                    downloadedBytes = published.sizeBytes,
                    localPath = published.localPath,
                    contentUri = published.contentUri.toString(),
                    containerExt = published.extension,
                    completedAtMs = completedAt
                )
            Result.success(updated)
        } finally {
            runCatching { jobDir.deleteRecursively() }
        }
    }

    suspend fun updateProgress(
        id: String,
        status: DownloadStatus,
        percent: Float,
        etaSeconds: Long?,
        speedLabel: String?
    ) {
        downloadDao.updateProgress(id, status.name, percent, etaSeconds, speedLabel)
    }

    private fun isOnUnmeteredNetwork(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}
