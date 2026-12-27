package com.chantha.tubevault.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.chantha.tubevault.domain.model.AppSettings
import com.chantha.tubevault.domain.model.AudioFormat
import com.chantha.tubevault.domain.model.ThemeMode
import com.chantha.tubevault.domain.model.VideoContainer
import com.chantha.tubevault.domain.model.VideoQualityPreset
import com.chantha.tubevault.domain.model.YtDlpChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tubevault_settings"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val DEFAULT_VIDEO_CONTAINER = stringPreferencesKey("default_video_container")
        val DEFAULT_AUDIO_FORMAT = stringPreferencesKey("default_audio_format")
        val EMBED_THUMBNAIL = booleanPreferencesKey("embed_thumbnail")
        val EMBED_METADATA = booleanPreferencesKey("embed_metadata")
        val EMBED_SUBTITLES = booleanPreferencesKey("embed_subtitles")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val USE_ARIA2C = booleanPreferencesKey("use_aria2c")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val REMEMBER_POSITION = booleanPreferencesKey("remember_playback_position")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val DEFAULT_SPEED = floatPreferencesKey("default_playback_speed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val YTDLP_CHANNEL = stringPreferencesKey("ytdlp_channel")
        val YTDLP_VERSION = stringPreferencesKey("ytdlp_version")
        val WEB_ACCESS_PORT = intPreferencesKey("web_access_port")
        val WEB_ACCESS_REQUIRE_PIN = booleanPreferencesKey("web_access_require_pin")
        val WEB_ACCESS_PIN = stringPreferencesKey("web_access_pin")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            defaultQuality = prefs[Keys.DEFAULT_QUALITY]
                ?.let { runCatching { VideoQualityPreset.valueOf(it) }.getOrNull() }
                ?: VideoQualityPreset.FHD_1080,
            defaultVideoContainer = prefs[Keys.DEFAULT_VIDEO_CONTAINER]
                ?.let { runCatching { VideoContainer.valueOf(it) }.getOrNull() }
                ?: VideoContainer.MP4,
            defaultAudioFormat = prefs[Keys.DEFAULT_AUDIO_FORMAT]
                ?.let { runCatching { AudioFormat.valueOf(it) }.getOrNull() }
                ?: AudioFormat.M4A,
            embedThumbnail = prefs[Keys.EMBED_THUMBNAIL] ?: true,
            embedMetadata = prefs[Keys.EMBED_METADATA] ?: true,
            embedSubtitles = prefs[Keys.EMBED_SUBTITLES] ?: false,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            useAria2c = prefs[Keys.USE_ARIA2C] ?: false,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 2).coerceIn(1, 3),
            rememberPlaybackPosition = prefs[Keys.REMEMBER_POSITION] ?: true,
            autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            defaultPlaybackSpeed = (prefs[Keys.DEFAULT_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            ytDlpChannel = prefs[Keys.YTDLP_CHANNEL]
                ?.let { runCatching { YtDlpChannel.valueOf(it) }.getOrNull() }
                ?: YtDlpChannel.STABLE,
            ytDlpVersion = prefs[Keys.YTDLP_VERSION] ?: "Bundled",
            webAccessPort = (prefs[Keys.WEB_ACCESS_PORT] ?: 8080).coerceIn(1024, 65535),
            webAccessRequirePin = prefs[Keys.WEB_ACCESS_REQUIRE_PIN] ?: true,
            webAccessPin = prefs[Keys.WEB_ACCESS_PIN] ?: ""
        )
    }

    suspend fun updateDefaultQuality(preset: VideoQualityPreset) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_QUALITY] = preset.name }
    }

    suspend fun updateDefaultVideoContainer(container: VideoContainer) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_VIDEO_CONTAINER] = container.name }
    }

    suspend fun updateDefaultAudioFormat(format: AudioFormat) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_AUDIO_FORMAT] = format.name }
    }

    suspend fun updateEmbedThumbnail(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.EMBED_THUMBNAIL] = enabled }
    }

    suspend fun updateEmbedMetadata(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.EMBED_METADATA] = enabled }
    }

    suspend fun updateEmbedSubtitles(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.EMBED_SUBTITLES] = enabled }
    }

    suspend fun updateWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun updateUseAria2c(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.USE_ARIA2C] = enabled }
    }

    suspend fun updateMaxConcurrentDownloads(count: Int) {
        context.settingsDataStore.edit { it[Keys.MAX_CONCURRENT] = count.coerceIn(1, 3) }
    }

    suspend fun updateRememberPlaybackPosition(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.REMEMBER_POSITION] = enabled }
    }

    suspend fun updateAutoPlayNext(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun updateDefaultPlaybackSpeed(speed: Float) {
        context.settingsDataStore.edit { it[Keys.DEFAULT_SPEED] = speed.coerceIn(0.5f, 2.0f) }
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateDynamicColor(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun updateYtDlpChannel(channel: YtDlpChannel) {
        context.settingsDataStore.edit { it[Keys.YTDLP_CHANNEL] = channel.name }
    }

    suspend fun updateYtDlpVersion(version: String) {
        context.settingsDataStore.edit { it[Keys.YTDLP_VERSION] = version }
    }

    suspend fun updateWebAccessPort(port: Int) {
        context.settingsDataStore.edit { it[Keys.WEB_ACCESS_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun updateWebAccessRequirePin(required: Boolean) {
        context.settingsDataStore.edit { it[Keys.WEB_ACCESS_REQUIRE_PIN] = required }
    }

    suspend fun updateWebAccessPin(pin: String) {
        context.settingsDataStore.edit { it[Keys.WEB_ACCESS_PIN] = pin.trim() }
    }

    suspend fun regenerateWebAccessPin(): String {
        val random = java.security.SecureRandom()
        val pin = (100_000 + random.nextInt(900_000)).toString()
        context.settingsDataStore.edit { it[Keys.WEB_ACCESS_PIN] = pin }
        return pin
    }
}
