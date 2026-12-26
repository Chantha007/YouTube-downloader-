package com.chantha.tubevault

import com.chantha.tubevault.domain.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FormatUtilsTest {

    @Test
    fun formatDuration_formatsMinutesAndHours() {
        assertEquals("0:00", FormatUtils.formatDuration(0))
        assertEquals("1:05", FormatUtils.formatDuration(65))
        assertEquals("1:01:05", FormatUtils.formatDuration(3665))
    }

    @Test
    fun formatFileSize_formatsUnits() {
        assertEquals("Unknown size", FormatUtils.formatFileSize(null))
        assertEquals("512 B", FormatUtils.formatFileSize(512))
        assertEquals("2 KB", FormatUtils.formatFileSize(2048))
        assertEquals("5.0 MB", FormatUtils.formatFileSize(5L * 1024 * 1024))
        assertEquals("1.50 GB", FormatUtils.formatFileSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun formatViewCount_formatsCompactNumbers() {
        assertEquals("", FormatUtils.formatViewCount(null))
        assertEquals("420 views", FormatUtils.formatViewCount(420))
        assertEquals("12.3K views", FormatUtils.formatViewCount(12_300))
        assertEquals("4.5M views", FormatUtils.formatViewCount(4_500_000))
        assertEquals("1.2B views", FormatUtils.formatViewCount(1_200_000_000))
    }

    @Test
    fun sanitizeFileName_removesIllegalCharsAndTrims() {
        assertEquals("My_ Video_ Test", FormatUtils.sanitizeFileName("My: Video? Test..."))
        assertEquals("tubevault_media", FormatUtils.sanitizeFileName("   ///   "))
    }

    @Test
    fun parseUploadDate_validAndInvalid() {
        assertEquals("2026-12-26", FormatUtils.parseUploadDate("20261226"))
        assertNull(FormatUtils.parseUploadDate("2026"))
        assertNull(FormatUtils.parseUploadDate(null))
    }

    @Test
    fun mimeTypeForExtension_mapsCommonTypes() {
        assertEquals("video/mp4", FormatUtils.mimeTypeForExtension("mp4"))
        assertEquals("video/webm", FormatUtils.mimeTypeForExtension("WEBM"))
        assertEquals("audio/mpeg", FormatUtils.mimeTypeForExtension("mp3"))
        assertEquals("audio/mp4", FormatUtils.mimeTypeForExtension("m4a"))
    }
}
