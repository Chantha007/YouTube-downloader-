package com.chantha.tubevault.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chantha.tubevault.data.local.SearchHistoryEntity
import com.chantha.tubevault.data.local.SettingsDataStore
import com.chantha.tubevault.data.repository.DownloadRepository
import com.chantha.tubevault.domain.model.AppSettings
import com.chantha.tubevault.domain.model.DownloadRequestConfig
import com.chantha.tubevault.domain.model.PlaybackItem
import com.chantha.tubevault.domain.model.VideoMetadata
import com.chantha.tubevault.domain.util.UrlParser
import com.chantha.tubevault.service.DownloadForegroundService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val urlInput: String = "",
    val isFetching: Boolean = false,
    val isUpdatingEngine: Boolean = false,
    val fetchedMetadata: VideoMetadata? = null,
    val showFormatSheet: Boolean = false,
    val errorMessage: String? = null
)

sealed interface HomeEvent {
    data class ShowMessage(val message: String) : HomeEvent
    data class OpenPlayer(val item: PlaybackItem) : HomeEvent
    data object OpenQueue : HomeEvent
}

class HomeViewModel(
    private val appContext: Context,
    private val downloadRepository: DownloadRepository,
    private val settingsDataStore: SettingsDataStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<HomeEvent>()
    val events = _events.asSharedFlow()

    val recentHistory: StateFlow<List<SearchHistoryEntity>> =
        downloadRepository.observeRecentHistory()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<AppSettings> =
        settingsDataStore.settingsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun setWebAccessPort(port: Int) = viewModelScope.launch {
        settingsDataStore.updateWebAccessPort(port)
    }

    fun setWebAccessRequirePin(required: Boolean) = viewModelScope.launch {
        settingsDataStore.updateWebAccessRequirePin(required)
    }

    fun regenerateWebAccessPin() = viewModelScope.launch {
        val pin = settingsDataStore.regenerateWebAccessPin()
        _events.emit(HomeEvent.ShowMessage("New Web Access PIN: $pin"))
    }

    fun onUrlChange(value: String) {
        _uiState.update { it.copy(urlInput = value, errorMessage = null) }
    }

    fun clearInput() {
        _uiState.update { it.copy(urlInput = "", errorMessage = null) }
    }

    fun handleIncomingUrl(rawText: String) {
        val extracted = UrlParser.extractFirstUrl(rawText) ?: return
        _uiState.update { it.copy(urlInput = extracted, errorMessage = null) }
        fetchVideoInfo(extracted)
    }

    fun fetchVideoInfo(overrideUrl: String? = null) {
        val candidate = (overrideUrl ?: _uiState.value.urlInput).trim()
        val extracted = UrlParser.extractFirstUrl(candidate) ?: candidate
        if (!UrlParser.isValidHttpUrl(extracted)) {
            _uiState.update { it.copy(errorMessage = "Please enter a valid YouTube or HTTP/HTTPS video link.") }
            return
        }

        val normalized = UrlParser.normalizeUrl(extracted)
        _uiState.update {
            it.copy(
                urlInput = normalized,
                isFetching = true,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            downloadRepository.fetchMetadata(normalized)
                .onSuccess { meta ->
                    _uiState.update {
                        it.copy(
                            isFetching = false,
                            fetchedMetadata = meta,
                            showFormatSheet = false,
                            errorMessage = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isFetching = false,
                            errorMessage = error.message ?: "Could not load video details."
                        )
                    }
                }
        }
    }

    fun updateEngineAndRetry() {
        val currentUrl = _uiState.value.urlInput.trim()
        if (_uiState.value.isUpdatingEngine || _uiState.value.isFetching) return
        _uiState.update { it.copy(isUpdatingEngine = true, errorMessage = null) }
        viewModelScope.launch {
            downloadRepository.updateYtDlpEngine()
                .onSuccess { msg ->
                    _events.emit(HomeEvent.ShowMessage(msg))
                    _uiState.update { it.copy(isUpdatingEngine = false) }
                    if (currentUrl.isNotBlank()) {
                        fetchVideoInfo(currentUrl)
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isUpdatingEngine = false,
                            errorMessage = err.message ?: "Failed to update yt-dlp engine."
                        )
                    }
                }
        }
    }

    fun openFormatSheet() {
        if (_uiState.value.fetchedMetadata != null) {
            _uiState.update { it.copy(showFormatSheet = true) }
        }
    }

    fun dismissFormatSheet() {
        _uiState.update { it.copy(showFormatSheet = false) }
    }

    fun enqueueDownload(config: DownloadRequestConfig) {
        val metadata = _uiState.value.fetchedMetadata ?: return
        _uiState.update { it.copy(showFormatSheet = false) }

        viewModelScope.launch {
            downloadRepository.enqueueDownload(metadata, config)
            DownloadForegroundService.startQueue(appContext)
            _events.emit(HomeEvent.ShowMessage("Added \"${metadata.title}\" to queue"))
        }
    }

    fun streamNow() {
        val metadata = _uiState.value.fetchedMetadata ?: return
        val streamUrl = metadata.directStreamUrl
        if (streamUrl.isNullOrBlank()) {
            viewModelScope.launch {
                _events.emit(HomeEvent.ShowMessage("No direct stream URL available. Download to play offline."))
            }
            return
        }
        viewModelScope.launch {
            _events.emit(
                HomeEvent.OpenPlayer(
                    PlaybackItem(
                        id = metadata.id,
                        title = metadata.title,
                        subtitle = metadata.uploader,
                        uri = streamUrl,
                        thumbnailUrl = metadata.thumbnailUrl,
                        isAudioOnly = false,
                        isRemoteStream = true,
                        initialPositionMs = 0L,
                        downloadItemId = null
                    )
                )
            )
        }
    }

    fun removeHistoryItem(url: String) {
        viewModelScope.launch {
            downloadRepository.deleteHistory(url)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            downloadRepository.clearHistory()
        }
    }

    class Factory(
        private val appContext: Context,
        private val downloadRepository: DownloadRepository,
        private val settingsDataStore: SettingsDataStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(appContext, downloadRepository, settingsDataStore) as T
        }
    }
}
