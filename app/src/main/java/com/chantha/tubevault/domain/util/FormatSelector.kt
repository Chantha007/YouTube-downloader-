package com.chantha.tubevault.domain.util

import com.chantha.tubevault.domain.model.AudioFormat
import com.chantha.tubevault.domain.model.FormatOption
import com.chantha.tubevault.domain.model.VideoContainer
import com.chantha.tubevault.domain.model.VideoQualityPreset

/**
 * Builds deterministic yt-dlp format selector expressions and deduplicated UI format presets.
 */
object FormatSelector {

    /**
     * Generates a yt-dlp `-f` expression targeting the chosen video quality preset and container.
     * Falls back cleanly to a progressive stream (no DRM circumvention) if separate streams are unavailable.
     */
    fun buildVideoSelector(
        preset: VideoQualityPreset,
        container: VideoContainer = VideoContainer.MP4
    ): String {
        val heightFilter = preset.maxHeight?.let { "[height<=$it]" }.orEmpty()
        val extFilter = when (container) {
            VideoContainer.MP4 -> "[ext=mp4]"
            VideoContainer.WEBM -> "[ext=webm]"
            VideoContainer.MKV -> ""
        }
        return if (extFilter.isNotEmpty()) {
            "bv*$heightFilter$extFilter+ba[ext=m4a]/bv*$heightFilter+ba/b$heightFilter$extFilter/b$heightFilter/bv*+ba/b"
        } else {
            "bv*$heightFilter+ba/b$heightFilter/bv*+ba/b"
        }
    }

    /**
     * Generates a yt-dlp `-f` expression for audio extraction.
     */
    fun buildAudioSelector(format: AudioFormat): String {
        return when (format) {
            AudioFormat.M4A -> "ba[ext=m4a]/ba/b"
            AudioFormat.OPUS -> "ba[acodec*=opus]/ba/b"
            AudioFormat.MP3 -> "ba/b"
        }
    }

    /**
     * Generates a selector for an explicit format chosen by the user.
     * If the format is video-only, it pairs it with best available audio.
     */
    fun buildExplicitFormatSelector(option: FormatOption): String {
        return when {
            option.isPreset -> option.formatId
            option.isAudioOnly -> option.formatId
            option.hasBothStreams -> option.formatId
            else -> "${option.formatId}+ba[ext=m4a]/${option.formatId}+ba/${option.formatId}"
        }
    }

    /**
     * Builds smart quality preset cards filtered by what resolutions the video actually offers.
     */
    fun buildVideoPresets(
        rawFormats: List<FormatOption>,
        container: VideoContainer
    ): List<FormatOption> {
        val maxAvailableHeight = rawFormats
            .filter { !it.isAudioOnly }
            .mapNotNull { it.height }
            .maxOrNull()

        return VideoQualityPreset.entries
            .filter { preset ->
                preset == VideoQualityPreset.BEST ||
                    maxAvailableHeight == null ||
                    (preset.maxHeight != null && preset.maxHeight <= maxAvailableHeight)
            }
            .map { preset ->
                val approxBytes = preset.maxHeight?.let { targetHeight ->
                    val videoSize = rawFormats
                        .filter { !it.isAudioOnly && it.height == targetHeight }
                        .mapNotNull { it.fileSizeBytes }
                        .maxOrNull()
                    val bestAudioSize = rawFormats
                        .filter { it.isAudioOnly }
                        .mapNotNull { it.fileSizeBytes }
                        .maxOrNull() ?: 0L
                    videoSize?.let { it + if (rawFormats.any { f -> f.height == targetHeight && f.hasBothStreams }) 0L else bestAudioSize }
                }
                FormatOption(
                    formatId = buildVideoSelector(preset, container),
                    label = preset.label,
                    ext = container.ext,
                    resolution = preset.maxHeight?.let { "${it}p" } ?: "Auto",
                    height = preset.maxHeight,
                    fps = null,
                    vcodec = null,
                    acodec = null,
                    audioBitrateKbps = null,
                    fileSizeBytes = approxBytes,
                    isAudioOnly = false,
                    isPreset = true,
                    hasBothStreams = true
                )
            }
    }

    /**
     * Picks the best progressive or direct stream URL suitable for instant ExoPlayer playback.
     */
    fun pickBestStreamUrl(rawFormats: List<FormatOption>, fallbackUrl: String?): String? {
        val progressive = rawFormats
            .filter { it.hasBothStreams && !it.directUrl.isNullOrBlank() }
            .sortedByDescending { it.height ?: 0 }
            .firstOrNull()
            ?.directUrl

        return progressive
            ?: rawFormats.firstOrNull { !it.isAudioOnly && !it.directUrl.isNullOrBlank() }?.directUrl
            ?: fallbackUrl
    }
}
