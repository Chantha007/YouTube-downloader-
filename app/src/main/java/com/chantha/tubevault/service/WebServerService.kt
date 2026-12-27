package com.chantha.tubevault.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.chantha.tubevault.MainActivity
import com.chantha.tubevault.R
import com.chantha.tubevault.TubeVaultApp
import com.chantha.tubevault.server.LocalWebServer
import com.chantha.tubevault.server.NetworkAddressUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class WebServerState(
    val isRunning: Boolean = false,
    val port: Int = 8080,
    val url: String? = null,
    val errorMessage: String? = null
)

/**
 * Android 14/15 compliant foreground service hosting [LocalWebServer] so users can
 * control TubeVault and stream/download saved media from any PC or mobile browser over Wi-Fi.
 */
class WebServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webServer: LocalWebServer? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                val initialPort = intent?.getIntExtra(EXTRA_PORT, 8080) ?: 8080
                val initialUrl = NetworkAddressUtils.getPrimaryLanUrl(initialPort)
                promoteToForeground(initialUrl ?: "Starting on port $initialPort…")
                serviceScope.launch {
                    startServer(initialPort)
                }
            }
        }
        return START_STICKY
    }

    private suspend fun startServer(requestedPort: Int) {
        val container = (application as TubeVaultApp).container
        val settings = container.settingsDataStore.settingsFlow.first()

        // Generate a random 6-digit PIN the first time Web Access runs if PIN protection is on
        if (settings.webAccessRequirePin && settings.webAccessPin.isBlank()) {
            container.settingsDataStore.regenerateWebAccessPin()
        }

        val port = requestedPort.coerceIn(1024, 65535)
        if (webServer?.isRunning == true && webServer?.port == port) {
            val url = NetworkAddressUtils.getPrimaryLanUrl(port)
            _state.value = WebServerState(isRunning = true, port = port, url = url)
            updateNotification(url ?: "Running on port $port (connect to Wi-Fi)")
            return
        }

        stopServer()

        val server = LocalWebServer(
            context = applicationContext,
            downloadRepository = container.downloadRepository,
            mediaRepository = container.mediaRepository,
            settingsDataStore = container.settingsDataStore,
            port = port
        )

        try {
            server.start()
            webServer = server
            val url = NetworkAddressUtils.getPrimaryLanUrl(port)
            _state.value = WebServerState(isRunning = true, port = port, url = url, errorMessage = null)
            updateNotification(url ?: "Running on port $port — connect to Wi-Fi")
        } catch (t: Throwable) {
            _state.value = WebServerState(
                isRunning = false,
                port = port,
                url = null,
                errorMessage = t.message ?: "Unable to start server on port $port"
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopServer() {
        webServer?.stop()
        webServer = null
        _state.value = _state.value.copy(isRunning = false, url = null)
    }

    private fun promoteToForeground(contentText: String) {
        val notification = buildNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, "settings")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WebServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("TubeVault Web Access Active")
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        stopServer()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.chantha.tubevault.action.START_WEB_SERVER"
        const val ACTION_STOP = "com.chantha.tubevault.action.STOP_WEB_SERVER"
        const val EXTRA_PORT = "extra_web_server_port"

        private const val CHANNEL_ID = "tubevault_web_server"
        private const val NOTIFICATION_ID = 1002

        private val _state = MutableStateFlow(WebServerState())
        val state: StateFlow<WebServerState> = _state.asStateFlow()

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.web_server_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.web_server_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        fun start(context: Context, port: Int) {
            val intent = Intent(context, WebServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PORT, port)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WebServerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
