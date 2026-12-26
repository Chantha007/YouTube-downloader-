package com.chantha.tubevault.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chantha.tubevault.data.repository.DownloadRepository
import com.chantha.tubevault.data.repository.MediaRepository
import com.chantha.tubevault.domain.model.DownloadItem
import com.chantha.tubevault.domain.model.LibraryFilter
import com.chantha.tubevault.domain.model.LibrarySort
import com.chantha.tubevault.domain.model.MediaKind
import com.chantha.tubevault.domain.model.PlaybackItem
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val items: List<DownloadItem> = emptyList(),
    val query: String = "",
    val filter: LibraryFilter = LibraryFilter.ALL,
    val sort: LibrarySort = LibrarySort.NEWEST,
    val totalStorageBytes: Long = 0L
)

class LibraryViewModel(
    downloadRepository: DownloadRepository,
    private val mediaRepository: MediaRepository
) : ViewModel() {

    private val _query = MutableStateFlow("")
    private val _filter = MutableStateFlow(LibraryFilter.ALL)
    private val _sort = MutableStateFlow(LibrarySort.NEWEST)

    private val _messages = MutableSharedFlow<String>()
    val messages = _messages.asSharedFlow()

    val uiState: StateFlow<LibraryUiState> = combine(
        downloadRepository.observeCompleted(),
        downloadRepository.observeTotalCompletedBytes(),
        _query,
        _filter,
        _sort
    ) { items, totalBytes, query, filter, sort ->
        val filtered = items.filter { item ->
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.VIDEOS -> item.mediaKind == MediaKind.VIDEO
                LibraryFilter.AUDIO -> item.mediaKind == MediaKind.AUDIO
                LibraryFilter.FAVORITES -> item.isFavorite
            }
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.uploader.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }

        val sorted = when (sort) {
            LibrarySort.NEWEST -> filtered.sortedByDescending { it.completedAtMs ?: it.createdAtMs }
            LibrarySort.TITLE -> filtered.sortedBy { it.title.lowercase() }
            LibrarySort.SIZE -> filtered.sortedByDescending { it.totalBytes }
            LibrarySort.DURATION -> filtered.sortedByDescending { it.durationSeconds }
        }

        LibraryUiState(
            items = sorted,
            query = query,
            filter = filter,
            sort = sort,
            totalStorageBytes = totalBytes
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun onFilterChange(filter: LibraryFilter) {
        _filter.value = filter
    }

    fun onSortChange(sort: LibrarySort) {
        _sort.value = sort
    }

    fun toggleFavorite(item: DownloadItem) {
        viewModelScope.launch {
            mediaRepository.toggleFavorite(item.id, item.isFavorite)
        }
    }

    fun rename(item: DownloadItem, newTitle: String) {
        viewModelScope.launch {
            mediaRepository.rename(item.id, newTitle)
            _messages.emit("Renamed successfully")
        }
    }

    fun delete(item: DownloadItem, deleteFromStorage: Boolean) {
        viewModelScope.launch {
            mediaRepository.deleteItem(item, deleteFromStorage)
            _messages.emit(if (deleteFromStorage) "Deleted file and entry" else "Removed from library")
        }
    }

    fun importLocalFile(uri: Uri) {
        viewModelScope.launch {
            mediaRepository.importLocalUri(uri)
                .onSuccess { imported ->
                    _messages.emit("Imported \"${imported.title}\"")
                }
                .onFailure {
                    _messages.emit("Could not import selected file")
                }
        }
    }

    fun toPlaybackItem(item: DownloadItem): PlaybackItem? {
        val uri = item.contentUri ?: item.localPath?.let { "file://$it" } ?: return null
        return PlaybackItem(
            id = item.id,
            title = item.title,
            subtitle = item.uploader,
            uri = uri,
            thumbnailUrl = item.thumbnailUrl,
            isAudioOnly = item.mediaKind == MediaKind.AUDIO,
            isRemoteStream = false,
            initialPositionMs = item.lastPositionMs,
            downloadItemId = item.id
        )
    }

    class Factory(
        private val downloadRepository: DownloadRepository,
        private val mediaRepository: MediaRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(downloadRepository, mediaRepository) as T
        }
    }
}
