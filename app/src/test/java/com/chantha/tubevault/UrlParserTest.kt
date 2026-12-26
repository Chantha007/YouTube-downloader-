package com.chantha.tubevault

import com.chantha.tubevault.domain.util.UrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlParserTest {

    @Test
    fun extractFirstUrl_fromSharedText() {
        val shared = "Check this out! https://youtu.be/dQw4w9WgXcQ?si=abc123."
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=abc123", UrlParser.extractFirstUrl(shared))
    }

    @Test
    fun extractYouTubeVideoId_supportsAllCommonForms() {
        assertEquals("dQw4w9WgXcQ", UrlParser.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s"))
        assertEquals("dQw4w9WgXcQ", UrlParser.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", UrlParser.extractYouTubeVideoId("https://m.youtube.com/shorts/dQw4w9WgXcQ?feature=share"))
        assertEquals("dQw4w9WgXcQ", UrlParser.extractYouTubeVideoId("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", UrlParser.extractYouTubeVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", UrlParser.extractYouTubeVideoId("https://www.youtube.com/live/dQw4w9WgXcQ"))
    }

    @Test
    fun extractYouTubeVideoId_returnsNullForInvalidOrNonYouTube() {
        assertNull(UrlParser.extractYouTubeVideoId("https://vimeo.com/123456789"))
        assertNull(UrlParser.extractYouTubeVideoId("https://www.youtube.com/watch?v=short"))
        assertNull(UrlParser.extractYouTubeVideoId("not a url"))
    }

    @Test
    fun isValidHttpUrl_validatesProperly() {
        assertTrue(UrlParser.isValidHttpUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(UrlParser.isValidHttpUrl("http://example.com/video.mp4"))
        assertFalse(UrlParser.isValidHttpUrl("ftp://example.com/video.mp4"))
        assertFalse(UrlParser.isValidHttpUrl("hello world"))
        assertFalse(UrlParser.isValidHttpUrl(""))
    }

    @Test
    fun normalizeUrl_canonicalizesYouTubeLinks() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            UrlParser.normalizeUrl("Watch: https://youtu.be/dQw4w9WgXcQ?t=12")
        )
        assertEquals(
            "https://vimeo.com/22439234",
            UrlParser.normalizeUrl("https://vimeo.com/22439234")
        )
    }
}
