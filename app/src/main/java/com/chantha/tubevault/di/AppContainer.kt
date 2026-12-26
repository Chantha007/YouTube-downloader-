package com.chantha.tubevault.di

import android.content.Context
import com.chantha.tubevault.data.engine.YtDlpEngine
import com.chantha.tubevault.data.local.SettingsDataStore
import com.chantha.tubevault.data.local.TubeVaultDatabase
import com.chantha.tubevault.data.repository.DownloadRepository
import com.chantha.tubevault.data.repository.MediaRepository
import com.chantha.tubevault.data.storage.MediaStorePublisher

/**
 * Simple manual dependency container scoped to the Application lifecycle.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: TubeVaultDatabase by lazy {
        TubeVaultDatabase.getInstance(appContext)
    }

    val settingsDataStore: SettingsDataStore by lazy {
        SettingsDataStore(appContext)
    }

    val ytDlpEngine: YtDlpEngine by lazy {
        YtDlpEngine(appContext)
    }

    val mediaStorePublisher: MediaStorePublisher by lazy {
        MediaStorePublisher(appContext)
    }

    val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(
            context = appContext,
            downloadDao = database.downloadDao(),
            settingsDataStore = settingsDataStore,
            engine = ytDlpEngine,
            publisher = mediaStorePublisher
        )
    }

    val mediaRepository: MediaRepository by lazy {
        MediaRepository(
            context = appContext,
            downloadDao = database.downloadDao(),
            publisher = mediaStorePublisher
        )
    }
}
