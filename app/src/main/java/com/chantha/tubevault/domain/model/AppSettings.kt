package com.chantha.tubevault.domain.model

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

enum class YtDlpChannel(val label: String) {
    STABLE("Stable"),
    NIGHTLY("Nightly")
}

/**
 * Persisted application settings loaded via DataStore.
 */
data class AppSettings(
    val defaultQuality: VideoQualityPreset = VideoQualityPreset.FHD_1080,
    val defaultVideoContainer: VideoContainer = VideoContainer.MP4,
    val defaultAudioFormat: AudioFormat = AudioFormat.M4A,
    val embedThumbnail: Boolean = true,
    val embedMetadata: Boolean = true,
    val embedSubtitles: Boolean = false,
    val wifiOnly: Boolean = false,
    val useAria2c: Boolean = false,
    val maxConcurrentDownloads: Int = 2,
    val rememberPlaybackPosition: Boolean = true,
    val autoPlayNext: Boolean = true,
    val defaultPlaybackSpeed: Float = 1.0f,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val ytDlpChannel: YtDlpChannel = YtDlpChannel.STABLE,
    val ytDlpVersion: String = "Bundled",
    val webAccessPort: Int = 8080,
    val webAccessRequirePin: Boolean = true,
    val webAccessPin: String = ""
)
