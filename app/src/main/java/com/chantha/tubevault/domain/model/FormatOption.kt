package com.chantha.tubevault.domain.model

/**
 * Represents a selectable video or audio format option presented to the user.
 */
data class FormatOption(
    val formatId: String,
    val label: String,
    val ext: String,
    val resolution: String?,
    val height: Int?,
    val fps: Int?,
    val vcodec: String?,
    val acodec: String?,
    val audioBitrateKbps: Int?,
    val fileSizeBytes: Long?,
    val isAudioOnly: Boolean,
    val isPreset: Boolean = false,
    val hasBothStreams: Boolean = false,
    val directUrl: String? = null
)

enum class MediaKind {
    VIDEO,
    AUDIO
}

enum class AudioFormat(val ext: String, val label: String) {
    MP3("mp3", "MP3"),
    M4A("m4a", "M4A"),
    OPUS("opus", "OPUS")
}

enum class VideoContainer(val ext: String, val label: String) {
    MP4("mp4", "MP4"),
    MKV("mkv", "MKV"),
    WEBM("webm", "WEBM")
}

enum class VideoQualityPreset(
    val maxHeight: Int?,
    val label: String,
    val subtitle: String
) {
    BEST(null, "Best", "Highest available quality"),
    UHD_4K(2160, "2160p 4K", "Ultra HD"),
    QHD_2K(1440, "1440p 2K", "Quad HD"),
    FHD_1080(1080, "1080p", "Full HD · Recommended"),
    HD_720(720, "720p", "HD · Balanced size"),
    SD_480(480, "480p", "SD · Data saver"),
    SD_360(360, "360p", "Compact · Fast download")
}

/**
 * Immutable user choice passed when enqueueing a download job.
 */
data class DownloadRequestConfig(
    val formatSelector: String,
    val formatLabel: String,
    val mediaKind: MediaKind,
    val containerExt: String,
    val embedThumbnail: Boolean,
    val embedMetadata: Boolean,
    val embedSubtitles: Boolean,
    val subtitleLang: String = "en"
)
