package com.chantha.tubevault.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.chantha.tubevault.TubeVaultApp
import com.chantha.tubevault.domain.model.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Android 14/15 compliant foreground service (`dataSync`) processing queued yt-dlp downloads.
 * Supports configurable concurrency (1–3 simultaneous jobs), live throttled progress notifications,
 * and per-item cancellation.
 */
class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val lastProgressEmit = ConcurrentHashMap<String, Long>()

    @Volatile
    private var primaryDownloadId: String? = null

    override fun onCreate() {
        super.onCreate()
        DownloadNotificationHelper.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_QUEUE
        val repo = (application as TubeVaultApp).container.downloadRepository

        when (action) {
            ACTION_CANCEL -> {
                val id = intent?.getStringExtra(EXTRA_DOWNLOAD_ID)
                if (!id.isNullOrBlank()) {
                    activeJobs.remove(id)?.cancel()
                    serviceScope.launch {
                        repo.markCancelled(id)
                        maybeStopIfIdle()
                    }
                }
            }

            ACTION_START_QUEUE -> {
                promoteToForeground(
                    downloadId = "queue",
                    title = "TubeVault Downloads",
                    percent = 0f,
                    speedLabel = null,
                    etaSeconds = null,
                    indeterminate = true
                )
                serviceScope.launch {
                    repo.resetInterruptedActive()
                    dispatchAvailableJobs()
                }
            }
        }

        return START_NOT_STICKY
    }

    private suspend fun dispatchAvailableJobs(): Unit = queueMutex.withLock {
        val container = (application as TubeVaultApp).container
        val repo = container.downloadRepository
        val maxConcurrent = container.settingsDataStore.settingsFlow.first().maxConcurrentDownloads

        while (activeJobs.size < maxConcurrent) {
            val next = repo.getNextQueued() ?: break
            if (activeJobs.containsKey(next.id)) continue

            // Reserve slot immediately so the loop does not pick the same item twice
            repo.markPreparing(next.id)
            primaryDownloadId = primaryDownloadId ?: next.id

            val job = serviceScope.launch {
                try {
                    updateNotification(
                        downloadId = next.id,
                        title = next.title,
                        percent = 0f,
                        speedLabel = null,
                        etaSeconds = null,
                        indeterminate = true
                    )

                    val result = repo.runDownloadJob(next) { percent, eta, speed ->
                        val now = System.currentTimeMillis()
                        val previous = lastProgressEmit[next.id] ?: 0L
                        if (now - previous >= 350L || percent >= 100f) {
                            lastProgressEmit[next.id] = now
                            serviceScope.launch {
                                repo.updateProgress(next.id, DownloadStatus.DOWNLOADING, percent, eta, speed)
                            }
                            if (primaryDownloadId == next.id) {
                                updateNotification(
                                    downloadId = next.id,
                                    title = next.title,
                                    percent = percent,
                                    speedLabel = speed,
                                    etaSeconds = eta,
                                    indeterminate = false
                                )
                            }
                        }
                    }

                    result.onSuccess { finished ->
                        DownloadNotificationHelper.showCompletedNotification(
                            context = this@DownloadForegroundService,
                            downloadId = finished.id,
                            title = finished.title,
                            isError = false,
                            detail = "${finished.title} (${finished.formatLabel})"
                        )
                    }.onFailure { error ->
                        val latest = repo.getById(next.id)
                        if (latest?.status != DownloadStatus.CANCELLED) {
                            DownloadNotificationHelper.showCompletedNotification(
                                context = this@DownloadForegroundService,
                                downloadId = next.id,
                                title = next.title,
                                isError = true,
                                detail = error.message
                            )
                        }
                    }
                } finally {
                    activeJobs.remove(next.id)
                    lastProgressEmit.remove(next.id)
                    if (primaryDownloadId == next.id) {
                        primaryDownloadId = activeJobs.keys.firstOrNull()
                    }
                    dispatchAvailableJobs()
                    maybeStopIfIdle()
                }
            }

            activeJobs[next.id] = job
        }

        maybeStopIfIdle()
    }

    private fun maybeStopIfIdle() {
        if (activeJobs.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun promoteToForeground(
        downloadId: String,
        title: String,
        percent: Float,
        speedLabel: String?,
        etaSeconds: Long?,
        indeterminate: Boolean
    ) {
        val notification = DownloadNotificationHelper.buildProgressNotification(
            context = this,
            downloadId = downloadId,
            title = title,
            percent = percent,
            speedLabel = speedLabel,
            etaSeconds = etaSeconds,
            indeterminate = indeterminate
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                DownloadNotificationHelper.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(DownloadNotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(
        downloadId: String,
        title: String,
        percent: Float,
        speedLabel: String?,
        etaSeconds: Long?,
        indeterminate: Boolean
    ) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notification = DownloadNotificationHelper.buildProgressNotification(
            context = this,
            downloadId = downloadId,
            title = title,
            percent = percent,
            speedLabel = speedLabel,
            etaSeconds = etaSeconds,
            indeterminate = indeterminate
        )
        manager.notify(DownloadNotificationHelper.FOREGROUND_NOTIFICATION_ID, notification)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_QUEUE = "com.chantha.tubevault.action.START_QUEUE"
        const val ACTION_CANCEL = "com.chantha.tubevault.action.CANCEL_DOWNLOAD"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"

        fun startQueue(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_START_QUEUE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelDownload(context: Context, downloadId: String) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            context.startService(intent)
        }
    }
}
