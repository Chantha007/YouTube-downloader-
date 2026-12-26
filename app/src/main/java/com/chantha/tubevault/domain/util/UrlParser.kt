package com.chantha.tubevault.domain.util

import java.net.URI

/**
 * Pure Kotlin parser for validating, extracting, and normalizing YouTube and generic media URLs.
 */
object UrlParser {

    private val URL_REGEX = Regex("""https?://[^\s<>"{}|\\^`\[\]]+""", RegexOption.IGNORE_CASE)
    private val YOUTUBE_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val YOUTUBE_PATH_ID_REGEX = Regex("""^/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})(?:/|$)""")

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com",
        "youtu.be"
    )

    /**
     * Extracts the first valid HTTP/HTTPS URL from arbitrary shared text (e.g., ACTION_SEND intents).
     */
    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = URL_REGEX.find(rawText.trim()) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', ';', '"', '\'')
    }

    /**
     * Returns true when the string is a valid HTTP or HTTPS URL with a non-empty host.
     */
    fun isValidHttpUrl(url: String?): Boolean {
        val candidate = url?.trim().orEmpty()
        if (candidate.isEmpty()) return false
        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase()
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Checks whether the given URL belongs to a YouTube domain.
     */
    fun isYouTubeUrl(url: String?): Boolean {
        if (!isValidHttpUrl(url)) return false
        return try {
            val host = URI(url!!.trim()).host?.lowercase().orEmpty()
            host in YOUTUBE_HOSTS || host.endsWith(".youtube.com")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Extracts an 11-character YouTube video ID from standard watch, short, shorts, live, or embed URLs.
     */
    fun extractYouTubeVideoId(url: String?): String? {
        if (!isYouTubeUrl(url)) return null
        return try {
            val uri = URI(url!!.trim())
            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path.orEmpty()

            if (host == "youtu.be") {
                val segment = path.trimStart('/').substringBefore('/')
                return segment.takeIf { YOUTUBE_ID_REGEX.matches(it) }
            }

            // Check query parameter v=
            val queryParams = parseQueryParams(uri.rawQuery)
            queryParams["v"]?.takeIf { YOUTUBE_ID_REGEX.matches(it) }?.let { return it }

            // Check /shorts/<id>, /embed/<id>, /live/<id>, /v/<id>
            val pathMatch = YOUTUBE_PATH_ID_REGEX.find(path)
            pathMatch?.groupValues?.getOrNull(1)?.takeIf { YOUTUBE_ID_REGEX.matches(it) }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Normalizes YouTube links to a canonical watch URL while leaving other valid HTTP URLs intact.
     */
    fun normalizeUrl(rawInput: String): String {
        val extracted = extractFirstUrl(rawInput) ?: rawInput.trim()
        val ytId = extractYouTubeVideoId(extracted)
        return if (ytId != null) {
            "https://www.youtube.com/watch?v=$ytId"
        } else {
            extracted
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        return rawQuery.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else pair.substring(0, idx) to pair.substring(idx + 1)
            }
            .toMap()
    }
}
