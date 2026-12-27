package com.chantha.tubevault

import com.chantha.tubevault.domain.model.AudioFormat
import com.chantha.tubevault.domain.model.FormatOption
import com.chantha.tubevault.domain.model.VideoContainer
import com.chantha.tubevault.domain.model.VideoQualityPreset
import com.chantha.tubevault.domain.util.FormatSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatSelectorTest {

    @Test
    fun buildVideoSelector_respectsResolutionAndContainer() {
        val mp4Selector = FormatSelector.buildVideoSelector(VideoQualityPreset.FHD_1080, VideoContainer.MP4)
        assertTrue(mp4Selector.contains("[height<=1080]"))
        assertTrue(mp4Selector.contains("[ext=mp4]"))
        assertTrue(mp4Selector.endsWith("/bv*+ba/b"))

        val mkvSelector = FormatSelector.buildVideoSelector(VideoQualityPreset.HD_720, VideoContainer.MKV)
        assertTrue(mkvSelector.contains("[height<=720]"))
        assertTrue(!mkvSelector.contains("[ext=mkv]"))
        assertTrue(mkvSelector.endsWith("/bv*+ba/b"))
    }

    @Test
    fun buildAudioSelector_matchesRequestedCodec() {
        assertTrue(FormatSelector.buildAudioSelector(AudioFormat.M4A).contains("m4a"))
        assertTrue(FormatSelector.buildAudioSelector(AudioFormat.OPUS).contains("opus"))
        assertEquals("ba/b", FormatSelector.buildAudioSelector(AudioFormat.MP3))
    }

    @Test
    fun buildVideoPresets_filtersOutUnavailableHighResolutions() {
        val formats = listOf(
            FormatOption(
                formatId = "136",
                label = "720p · mp4",
                ext = "mp4",
                resolution = "720p",
                height = 720,
                fps = 30,
                vcodec = "avc1",
                acodec = null,
                audioBitrateKbps = null,
                fileSizeBytes = 20_000_000L,
                isAudioOnly = false,
                hasBothStreams = false
            ),
            FormatOption(
                formatId = "140",
                label = "m4a · 128 kbps",
                ext = "m4a",
                resolution = "Audio",
                height = null,
                fps = null,
                vcodec = null,
                acodec = "mp4a",
                audioBitrateKbps = 128,
                fileSizeBytes = 3_000_000L,
                isAudioOnly = true
            )
        )

        val presets = FormatSelector.buildVideoPresets(formats, VideoContainer.MP4)
        assertTrue(presets.any { it.label == "720p" })
        assertTrue(presets.any { it.label == "Best" })
        assertTrue(presets.none { it.label == "2160p 4K" })
        assertEquals(23_000_000L, presets.first { it.label == "720p" }.fileSizeBytes)
    }

    @Test
    fun pickBestStreamUrl_prefersHighestProgressiveStream() {
        val formats = listOf(
            FormatOption("18", "360p", "mp4", "360p", 360, 30, "avc1", "mp4a", 96, null, false, hasBothStreams = true, directUrl = "https://example.com/360.mp4"),
            FormatOption("22", "720p", "mp4", "720p", 720, 30, "avc1", "mp4a", 128, null, false, hasBothStreams = true, directUrl = "https://example.com/720.mp4"),
            FormatOption("137", "1080p", "mp4", "1080p", 1080, 30, "avc1", null, null, null, false, hasBothStreams = false, directUrl = "https://example.com/1080-video-only.mp4")
        )
        assertEquals("https://example.com/720.mp4", FormatSelector.pickBestStreamUrl(formats, "https://example.com/fallback"))
    }
}
