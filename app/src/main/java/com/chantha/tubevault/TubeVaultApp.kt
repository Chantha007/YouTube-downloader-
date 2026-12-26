package com.chantha.tubevault

import android.app.Application
import com.chantha.tubevault.di.AppContainer
import com.chantha.tubevault.service.DownloadNotificationHelper

class TubeVaultApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        DownloadNotificationHelper.ensureChannels(this)
    }
}
