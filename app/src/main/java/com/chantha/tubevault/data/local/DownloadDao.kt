package com.chantha.tubevault.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' ORDER BY completedAtMs DESC, createdAtMs DESC")
    fun observeCompleted(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'PREPARING', 'DOWNLOADING', 'MERGING', 'FAILED', 'CANCELLED') ORDER BY createdAtMs DESC")
    fun observeQueue(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = 'QUEUED' ORDER BY createdAtMs ASC LIMIT 1")
    suspend fun getNextQueued(): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Query(
        """
        UPDATE downloads
        SET status = :status,
            progressPercent = :progress,
            etaSeconds = :etaSeconds,
            speedLabel = :speedLabel,
            errorMessage = :errorMessage
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: String,
        status: String,
        progress: Float,
        etaSeconds: Long?,
        speedLabel: String?,
        errorMessage: String? = null
    )

    @Query(
        """
        UPDATE downloads
        SET status = 'COMPLETED',
            progressPercent = 100,
            totalBytes = :totalBytes,
            downloadedBytes = :totalBytes,
            localPath = :localPath,
            contentUri = :contentUri,
            containerExt = :containerExt,
            speedLabel = NULL,
            etaSeconds = NULL,
            errorMessage = NULL,
            completedAtMs = :completedAtMs
        WHERE id = :id
        """
    )
    suspend fun markCompleted(
        id: String,
        totalBytes: Long,
        localPath: String?,
        contentUri: String?,
        containerExt: String,
        completedAtMs: Long
    )

    @Query("UPDATE downloads SET status = 'FAILED', errorMessage = :errorMessage, speedLabel = NULL, etaSeconds = NULL WHERE id = :id")
    suspend fun markFailed(id: String, errorMessage: String)

    @Query("UPDATE downloads SET status = 'CANCELLED', speedLabel = NULL, etaSeconds = NULL WHERE id = :id")
    suspend fun markCancelled(id: String)

    @Query("UPDATE downloads SET status = 'QUEUED', progressPercent = 0, errorMessage = NULL, speedLabel = NULL, etaSeconds = NULL WHERE id = :id")
    suspend fun resetToQueued(id: String)

    @Query("UPDATE downloads SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE downloads SET lastPositionMs = :positionMs WHERE id = :id")
    suspend fun updateLastPosition(id: String, positionMs: Long)

    @Query("UPDATE downloads SET title = :newTitle WHERE id = :id")
    suspend fun updateTitle(id: String, newTitle: String)

    @Query("UPDATE downloads SET status = 'QUEUED', speedLabel = NULL, etaSeconds = NULL WHERE status IN ('PREPARING', 'DOWNLOADING', 'MERGING')")
    suspend fun resetInterruptedActive()

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM downloads WHERE status IN ('FAILED', 'CANCELLED')")
    suspend fun clearInactiveQueue()

    @Query("SELECT COALESCE(SUM(totalBytes), 0) FROM downloads WHERE status = 'COMPLETED'")
    fun observeTotalCompletedBytes(): Flow<Long>

    // Search History
    @Query("SELECT * FROM search_history ORDER BY lastFetchedAtMs DESC LIMIT 20")
    fun observeRecentHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE url = :url")
    suspend fun deleteHistory(url: String)

    @Query("DELETE FROM search_history")
    suspend fun clearHistory()
}
