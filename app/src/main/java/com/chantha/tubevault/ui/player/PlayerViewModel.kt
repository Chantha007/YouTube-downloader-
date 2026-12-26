package com.chantha.tubevault.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.chantha.tubevault.data.local.SettingsDataStore
import com.chantha.tubevault.data.repository.MediaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val mediaRepository: MediaRepository,
    private val settingsDataStore: SettingsDataStore
) : ViewModel() {

    private val _sleepTimerMinutes = MutableStateFlow<Int?>(null)
    val sleepTimerMinutes: StateFlow<Int?> = _sleepTimerMinutes.asStateFlow()

    private val _defaultSpeed = MutableStateFlow(1.0f)
    val defaultSpeed: StateFlow<Float> = _defaultSpeed.asStateFlow()

    private val _rememberPosition = MutableStateFlow(true)
    val rememberPosition: StateFlow<Boolean> = _rememberPosition.asStateFlow()

    private var sleepJob: Job? = null

    init {
        viewModelScope.launch {
            val settings = settingsDataStore.settingsFlow.first()
            _defaultSpeed.value = settings.defaultPlaybackSpeed
            _rememberPosition.value = settings.rememberPlaybackPosition
        }
    }

    fun persistPosition(downloadItemId: String?, positionMs: Long) {
        if (downloadItemId.isNullOrBlank() || !_rememberPosition.value) return
        viewModelScope.launch {
            mediaRepository.savePlaybackPosition(downloadItemId, positionMs)
        }
    }

    fun setSleepTimer(minutes: Int?, onExpire: () -> Unit) {
        sleepJob?.cancel()
        _sleepTimerMinutes.value = minutes
        if (minutes != null && minutes > 0) {
            sleepJob = viewModelScope.launch {
                delay(minutes * 60_000L)
                _sleepTimerMinutes.value = null
                onExpire()
            }
        }
    }

    override fun onCleared() {
        sleepJob?.cancel()
        super.onCleared()
    }

    class Factory(
        private val mediaRepository: MediaRepository,
        private val settingsDataStore: SettingsDataStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PlayerViewModel(mediaRepository, settingsDataStore) as T
        }
    }
}
