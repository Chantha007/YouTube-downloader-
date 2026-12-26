package com.chantha.tubevault.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.chantha.tubevault.MainActivity
import com.chantha.tubevault.R
import com.chantha.tubevault.domain.util.FormatUtils

object DownloadNotificationHelper {

    const val CHANNEL_PROGRESS = "tubevault_downloads_progress"
    const val CHANNEL_COMPLETE = "tubevault_downloads_complete"
    const val FOREGROUND_NOTIFICATION_ID = 1001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS,
            context.getString(R.string.download_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.download_channel_desc)
            setShowBadge(false)
        }

        val completeChannel = NotificationChannel(
            CHANNEL_COMPLETE,
            context.getString(R.string.download_complete_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.download_complete_channel_desc)
        }

        manager.createNotificationChannels(listOf(progressChannel, completeChannel))
    }

    fun buildProgressNotification(
        context: Context,
        downloadId: String,
        title: String,
        percent: Float,
        speedLabel: String?,
        etaSeconds: Long?,
        indeterminate: Boolean
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, "downloads")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            context,
            downloadId.hashCode(),
            Intent(context, DownloadForegroundService::class.java).apply {
                action = DownloadForegroundService.ACTION_CANCEL
                putExtra(DownloadForegroundService.EXTRA_DOWNLOAD_ID, downloadId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = buildString {
            if (indeterminate) {
                append("Preparing download…")
            } else {
                append("${percent.toInt()}%")
                if (!speedLabel.isNullOrBlank()) {
                    append(" · $speedLabel")
                }
                val eta = FormatUtils.formatEta(etaSeconds)
                if (eta.isNotBlank()) {
                    append(" · $eta")
                }
            }
        }

        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.toInt().coerceIn(0, 100), indeterminate)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    fun showCompletedNotification(context: Context, downloadId: String, title: String, isError: Boolean, detail: String?) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val openIntent = PendingIntent.getActivity(
            context,
            downloadId.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, if (isError) "downloads" else "library")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setSmallIcon(if (isError) android.R.drawable.stat_notify_error else android.R.drawable.stat_sys_download_done)
            .setContentTitle(if (isError) "Download failed" else "Saved to TubeVault")
            .setContentText(detail?.takeIf { it.isNotBlank() } ?: title)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()

        manager.notify(downloadId.hashCode(), notification)
    }
}
