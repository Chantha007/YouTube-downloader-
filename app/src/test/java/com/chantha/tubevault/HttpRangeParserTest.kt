package com.chantha.tubevault

import com.chantha.tubevault.server.HttpRangeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpRangeParserTest {

    @Test
    fun parse_openEndedRange() {
        val range = HttpRangeParser.parse("bytes=100-", 1000L)
        assertEquals(100L, range?.start)
        assertEquals(999L, range?.end)
        assertEquals(900L, range?.contentLength)
        assertEquals("bytes 100-999/1000", range?.toContentRangeHeader(1000L))
    }

    @Test
    fun parse_closedRangeAndClampsEnd() {
        val exact = HttpRangeParser.parse("bytes=0-499", 1000L)
        assertEquals(0L, exact?.start)
        assertEquals(499L, exact?.end)
        assertEquals(500L, exact?.contentLength)

        val clamped = HttpRangeParser.parse("bytes=500-9999", 1000L)
        assertEquals(500L, clamped?.start)
        assertEquals(999L, clamped?.end)
    }

    @Test
    fun parse_suffixRange() {
        val range = HttpRangeParser.parse("bytes=-250", 1000L)
        assertEquals(750L, range?.start)
        assertEquals(999L, range?.end)
        assertEquals(250L, range?.contentLength)
    }

    @Test
    fun parse_invalidOrUnsatisfiableReturnsNull() {
        assertNull(HttpRangeParser.parse(null, 1000L))
        assertNull(HttpRangeParser.parse("items=0-10", 1000L))
        assertNull(HttpRangeParser.parse("bytes=1000-", 1000L))
        assertNull(HttpRangeParser.parse("bytes=500-100", 1000L))
        assertNull(HttpRangeParser.parse("bytes=-0", 1000L))
        assertNull(HttpRangeParser.parse("bytes=0-10", 0L))
    }
}
