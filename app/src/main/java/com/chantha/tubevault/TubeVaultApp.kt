package com.chantha.tubevault

import android.app.Application
import com.chantha.tubevault.di.AppContainer
import com.chantha.tubevault.service.DownloadNotificationHelper
import com.chantha.tubevault.service.WebServerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TubeVaultApp : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        DownloadNotificationHelper.ensureChannels(this)
        WebServerService.ensureChannel(this)
        // Silently refresh bundled yt-dlp if outdated (respects 12h cooldown)
        appScope.launch {
            runCatching { container.ytDlpEngine.autoUpdateIfStale() }
        }
    }
}
