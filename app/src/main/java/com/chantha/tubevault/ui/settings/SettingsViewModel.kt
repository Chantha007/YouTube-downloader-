package com.chantha.tubevault.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chantha.tubevault.data.engine.YtDlpEngine
import com.chantha.tubevault.data.local.SettingsDataStore
import com.chantha.tubevault.data.repository.MediaRepository
import com.chantha.tubevault.domain.model.AppSettings
import com.chantha.tubevault.domain.model.AudioFormat
import com.chantha.tubevault.domain.model.ThemeMode
import com.chantha.tubevault.domain.model.VideoContainer
import com.chantha.tubevault.domain.model.VideoQualityPreset
import com.chantha.tubevault.domain.model.YtDlpChannel
import com.chantha.tubevault.domain.util.FormatUtils
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsDataStore: SettingsDataStore,
    private val ytDlpEngine: YtDlpEngine,
    private val mediaRepository: MediaRepository
) : ViewModel() {

    val settings: StateFlow<AppSettings> =
        settingsDataStore.settingsFlow
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            val version = ytDlpEngine.getVersion()
            if (version.isNotBlank() && version != "Unavailable") {
                settingsDataStore.updateYtDlpVersion(version)
            }
        }
    }

    fun setDefaultQuality(preset: VideoQualityPreset) = viewModelScope.launch {
        settingsDataStore.updateDefaultQuality(preset)
    }

    fun setDefaultVideoContainer(container: VideoContainer) = viewModelScope.launch {
        settingsDataStore.updateDefaultVideoContainer(container)
    }

    fun setDefaultAudioFormat(format: AudioFormat) = viewModelScope.launch {
        settingsDataStore.updateDefaultAudioFormat(format)
    }

    fun setEmbedThumbnail(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateEmbedThumbnail(enabled)
    }

    fun setEmbedMetadata(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateEmbedMetadata(enabled)
    }

    fun setEmbedSubtitles(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateEmbedSubtitles(enabled)
    }

    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateWifiOnly(enabled)
    }

    fun setUseAria2c(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateUseAria2c(enabled)
    }

    fun setMaxConcurrentDownloads(count: Int) = viewModelScope.launch {
        settingsDataStore.updateMaxConcurrentDownloads(count)
    }

    fun setRememberPlaybackPosition(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateRememberPlaybackPosition(enabled)
    }

    fun setAutoPlayNext(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateAutoPlayNext(enabled)
    }

    fun setDefaultPlaybackSpeed(speed: Float) = viewModelScope.launch {
        settingsDataStore.updateDefaultPlaybackSpeed(speed)
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch {
        settingsDataStore.updateThemeMode(mode)
    }

    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch {
        settingsDataStore.updateDynamicColor(enabled)
    }

    fun setYtDlpChannel(channel: YtDlpChannel) = viewModelScope.launch {
        settingsDataStore.updateYtDlpChannel(channel)
    }

    fun setWebAccessPort(port: Int) = viewModelScope.launch {
        settingsDataStore.updateWebAccessPort(port)
    }

    fun setWebAccessRequirePin(required: Boolean) = viewModelScope.launch {
        settingsDataStore.updateWebAccessRequirePin(required)
    }

    fun regenerateWebAccessPin() = viewModelScope.launch {
        val pin = settingsDataStore.regenerateWebAccessPin()
        _messages.emit("New Web Access PIN: $pin")
    }

    fun updateYtDlp() {
        if (_isUpdatingEngine.value) return
        _isUpdatingEngine.value = true
        viewModelScope.launch {
            val channel = settings.value.ytDlpChannel
            ytDlpEngine.updateEngine(channel)
                .onSuccess { msg ->
                    val newVersion = ytDlpEngine.getVersion()
                    settingsDataStore.updateYtDlpVersion(newVersion)
                    _messages.emit(msg)
                }
                .onFailure { err ->
                    _messages.emit(err.message ?: "Update failed")
                }
            _isUpdatingEngine.value = false
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val freed = mediaRepository.clearCache()
            _messages.emit("Cleared ${FormatUtils.formatFileSize(freed)} of temp files")
        }
    }

    class Factory(
        private val settingsDataStore: SettingsDataStore,
        private val ytDlpEngine: YtDlpEngine,
        private val mediaRepository: MediaRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(settingsDataStore, ytDlpEngine, mediaRepository) as T
        }
    }
}
