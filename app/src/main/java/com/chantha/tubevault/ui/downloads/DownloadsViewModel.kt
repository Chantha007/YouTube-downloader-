package com.chantha.tubevault.ui.downloads

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chantha.tubevault.data.repository.DownloadRepository
import com.chantha.tubevault.domain.model.DownloadItem
import com.chantha.tubevault.service.DownloadForegroundService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DownloadsViewModel(
    private val appContext: Context,
    private val downloadRepository: DownloadRepository
) : ViewModel() {

    val queueItems: StateFlow<List<DownloadItem>> =
        downloadRepository.observeQueue()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun cancel(item: DownloadItem) {
        DownloadForegroundService.cancelDownload(appContext, item.id)
        viewModelScope.launch {
            downloadRepository.markCancelled(item.id)
        }
    }

    fun retry(item: DownloadItem) {
        viewModelScope.launch {
            downloadRepository.retry(item.id)
            DownloadForegroundService.startQueue(appContext)
        }
    }

    fun remove(item: DownloadItem) {
        DownloadForegroundService.cancelDownload(appContext, item.id)
        viewModelScope.launch {
            downloadRepository.deleteQueueItem(item.id)
        }
    }

    fun clearInactive() {
        viewModelScope.launch {
            downloadRepository.clearInactiveQueue()
        }
    }

    fun resumeQueue() {
        DownloadForegroundService.startQueue(appContext)
    }

    class Factory(
        private val appContext: Context,
        private val downloadRepository: DownloadRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DownloadsViewModel(appContext, downloadRepository) as T
        }
    }
}
