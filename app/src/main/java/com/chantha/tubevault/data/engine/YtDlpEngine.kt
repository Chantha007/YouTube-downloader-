package com.chantha.tubevault.data.engine

import android.content.Context
import android.util.Log
import com.chantha.tubevault.domain.model.DownloadRequestConfig
import com.chantha.tubevault.domain.model.FormatOption
import com.chantha.tubevault.domain.model.MediaKind
import com.chantha.tubevault.domain.model.VideoMetadata
import com.chantha.tubevault.domain.model.YtDlpChannel
import com.chantha.tubevault.domain.util.FormatSelector
import com.chantha.tubevault.domain.util.UrlParser
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class EngineProgress(
    val percent: Float,
    val etaSeconds: Long?,
    val speedLabel: String?,
    val rawLine: String
)

/**
 * Thread-safe wrapper around youtubedl-android (yt-dlp + FFmpeg + optional Aria2c).
 * Handles initialization, automatic stale-engine updates, multi-client YouTube fallback,
 * format-safe extraction, download execution, and cancellation.
 * Note: Never attempts to bypass DRM, paywalls, or private authentication restrictions.
 */
class YtDlpEngine(private val context: Context) {

    private val initMutex = Mutex()
    private val updateMutex = Mutex()
    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var initialized = false

    @Volatile
    private var ffmpegReady = false

    @Volatile
    private var aria2cReady = false

    @Volatile
    private var autoUpdateAttemptedThisSession = false

    private val speedRegex = Regex("""at\s+([0-9.]+\s*[KMGTP]?i?B/s)""", RegexOption.IGNORE_CASE)

    suspend fun ensureInitialized(): Result<Unit> = withContext(Dispatchers.IO) {
        if (initialized) return@withContext Result.success(Unit)
        initMutex.withLock {
            if (initialized) return@withLock Result.success(Unit)
            runCatching {
                YoutubeDL.getInstance().init(context.applicationContext)
                initialized = true

                ffmpegReady = runCatching {
                    FFmpeg.getInstance().init(context.applicationContext)
                    true
                }.onFailure {
                    Log.w(TAG, "FFmpeg init failed; merging/audio conversion disabled", it)
                }.getOrDefault(false)

                aria2cReady = runCatching {
                    Aria2c.getInstance().init(context.applicationContext)
                    true
                }.onFailure {
                    Log.w(TAG, "Aria2c init failed; using standard downloader", it)
                }.getOrDefault(false)
            }
        }
    }

    /**
     * Silently updates yt-dlp in the background when the bundled binary is stale or the
     * periodic cooldown has elapsed.
     */
    suspend fun autoUpdateIfStale(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (ensureInitialized().isFailure) return@withContext false
        updateMutex.withLock {
            val now = System.currentTimeMillis()
            val lastCheck = prefs.getLong(KEY_LAST_AUTO_UPDATE_MS, 0L)
            val version = runCatching { YoutubeDL.getInstance().version(context.applicationContext) }.getOrNull().orEmpty()
            val looksBundledOrOld = version.isBlank() || version.startsWith("2024.") || version.startsWith("2025.")
            val cooldownElapsed = now - lastCheck >= AUTO_UPDATE_COOLDOWN_MS

            if (!force && !looksBundledOrOld && !cooldownElapsed) {
                return@withLock false
            }
            if (force && autoUpdateAttemptedThisSession && !cooldownElapsed) {
                return@withLock false
            }

            autoUpdateAttemptedThisSession = true
            prefs.edit().putLong(KEY_LAST_AUTO_UPDATE_MS, now).apply()

            // Try STABLE first; if a forced recovery runs on an already-current STABLE build,
            // leave channel choice to the user in Settings.
            runCatching {
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    context.applicationContext,
                    YoutubeDL.UpdateChannel.STABLE
                )
                val updated = status == YoutubeDL.UpdateStatus.DONE
                Log.i(TAG, "yt-dlp auto-update finished: status=$status")
                updated
            }.onFailure {
                Log.w(TAG, "yt-dlp auto-update failed", it)
            }.getOrDefault(false)
        }
    }

    /**
     * Fetches metadata and available non-DRM formats for the provided URL.
     * Uses `--ignore-no-formats-error`, a multi-client fallback chain for YouTube,
     * and an automatic one-time yt-dlp update retry if no playable formats are returned.
     */
    suspend fun fetchMetadata(rawUrl: String): Result<VideoMetadata> = withContext(Dispatchers.IO) {
        val initResult = ensureInitialized()
        if (initResult.isFailure) {
            return@withContext Result.failure(initResult.exceptionOrNull() ?: IllegalStateException("Engine init failed"))
        }

        val normalizedUrl = UrlParser.normalizeUrl(rawUrl)
        if (!UrlParser.isValidHttpUrl(normalizedUrl)) {
            return@withContext Result.failure(IllegalArgumentException("Please enter a valid HTTP or HTTPS video URL."))
        }

        val firstAttempt = fetchMetadataAcrossClients(normalizedUrl)
        if (firstAttempt.metadata != null && firstAttempt.metadata.formats.isNotEmpty()) {
            return@withContext Result.success(firstAttempt.metadata)
        }

        // If extraction failed or yielded zero playable formats, update yt-dlp once and retry.
        val shouldRetryAfterUpdate = UrlParser.isYouTubeUrl(normalizedUrl) &&
            (firstAttempt.sawFormatError || firstAttempt.metadata?.formats.isNullOrEmpty()) &&
            !isNonRecoverableError(firstAttempt.lastError)

        if (shouldRetryAfterUpdate) {
            val updated = autoUpdateIfStale(force = true)
            if (updated) {
                val secondAttempt = fetchMetadataAcrossClients(normalizedUrl)
                if (secondAttempt.metadata != null && secondAttempt.metadata.formats.isNotEmpty()) {
                    return@withContext Result.success(secondAttempt.metadata)
                }
                val fallbackMeta = secondAttempt.metadata ?: firstAttempt.metadata
                if (fallbackMeta != null) {
                    return@withContext Result.failure(noFormatsAvailableError(fallbackMeta.title))
                }
                return@withContext Result.failure(
                    humanizeError(secondAttempt.lastError ?: firstAttempt.lastError ?: IllegalStateException("Failed to fetch video info"))
                )
            }
        }

        firstAttempt.metadata?.let { meta ->
            return@withContext Result.failure(noFormatsAvailableError(meta.title))
        }

        Result.failure(humanizeError(firstAttempt.lastError ?: IllegalStateException("Failed to fetch video info")))
    }

    private data class MetadataAttempt(
        val metadata: VideoMetadata? = null,
        val lastError: Throwable? = null,
        val sawFormatError: Boolean = false
    )

    private fun fetchMetadataAcrossClients(normalizedUrl: String): MetadataAttempt {
        val isYt = UrlParser.isYouTubeUrl(normalizedUrl)
        val strategies: List<String?> = if (isYt) YOUTUBE_CLIENT_STRATEGIES else listOf(null)
        var metadataOnlyFallback: VideoMetadata? = null
        var lastError: Throwable? = null
        var sawFormatError = false

        for (client in strategies) {
            try {
                val request = YoutubeDLRequest(normalizedUrl).apply {
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--ignore-no-formats-error")
                    addOption("--skip-download")
                    addOption("--socket-timeout", "20")
                    if (client != null) {
                        addOption("--extractor-args", "youtube:player_client=$client")
                    }
                }
                val info = YoutubeDL.getInstance().getInfo(request)
                val mapped = mapVideoInfo(info, normalizedUrl)
                if (mapped.formats.isNotEmpty()) {
                    return MetadataAttempt(metadata = mapped)
                }
                // Keep metadata (title, thumbnail, duration) in case all clients lack formats
                metadataOnlyFallback = metadataOnlyFallback ?: mapped
                sawFormatError = true
                Log.w(TAG, "Client=${client ?: "default"} returned metadata without playable formats")
            } catch (t: Throwable) {
                Log.w(TAG, "Metadata fetch failed with client=${client ?: "default"}", t)
                if (isFormatUnavailableError(t)) sawFormatError = true
                lastError = t
                if (isNonRecoverableError(t)) break
            }
        }

        return MetadataAttempt(
            metadata = metadataOnlyFallback,
            lastError = lastError,
            sawFormatError = sawFormatError
        )
    }

    /**
     * Downloads media into [outputDir] using the specified [config] and emits live progress updates.
     * Falls back across YouTube player clients and relaxed format selectors when needed.
     */
    suspend fun executeDownload(
        processId: String,
        sourceUrl: String,
        outputDir: File,
        config: DownloadRequestConfig,
        useAria2c: Boolean,
        onProgress: (EngineProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val initResult = ensureInitialized()
        if (initResult.isFailure) {
            return@withContext Result.failure(initResult.exceptionOrNull() ?: IllegalStateException("Engine init failed"))
        }

        outputDir.mkdirs()

        val firstAttempt = executeDownloadAcrossStrategies(processId, sourceUrl, outputDir, config, useAria2c, onProgress)
        if (firstAttempt.isSuccess) return@withContext firstAttempt

        val err = firstAttempt.exceptionOrNull()
        if (isCancellationError(err) || isNonRecoverableError(err)) {
            return@withContext firstAttempt
        }

        if (UrlParser.isYouTubeUrl(sourceUrl) && isFormatUnavailableError(err)) {
            val updated = autoUpdateIfStale(force = true)
            if (updated) {
                val secondAttempt = executeDownloadAcrossStrategies(processId, sourceUrl, outputDir, config, useAria2c, onProgress)
                if (secondAttempt.isSuccess) return@withContext secondAttempt
                return@withContext Result.failure(humanizeError(secondAttempt.exceptionOrNull() ?: err!!))
            }
        }

        Result.failure(humanizeError(err ?: IllegalStateException("Download failed")))
    }

    private fun executeDownloadAcrossStrategies(
        processId: String,
        sourceUrl: String,
        outputDir: File,
        config: DownloadRequestConfig,
        useAria2c: Boolean,
        onProgress: (EngineProgress) -> Unit
    ): Result<File> {
        val outputTemplate = File(outputDir, "%(id)s.%(ext)s").absolutePath
        val isYt = UrlParser.isYouTubeUrl(sourceUrl)
        val strategies: List<String?> = if (isYt) YOUTUBE_CLIENT_STRATEGIES else listOf(null)
        val selectorFallbacks: List<String?> = buildDownloadSelectorFallbacks(config)
        var lastError: Throwable? = null

        for (client in strategies) {
            for (selector in selectorFallbacks) {
                try {
                    val request = YoutubeDLRequest(sourceUrl).apply {
                        addOption("--no-playlist")
                        addOption("--no-mtime")
                        addOption("--no-part")
                        addOption("--newline")
                        addOption("--retries", "3")
                        addOption("--fragment-retries", "3")
                        addOption("--socket-timeout", "25")
                        addOption("-o", outputTemplate)

                        if (client != null) {
                            addOption("--extractor-args", "youtube:player_client=$client")
                        }

                        if (config.mediaKind == MediaKind.AUDIO) {
                            if (selector != null) addOption("-f", selector)
                            if (ffmpegReady) {
                                addOption("-x")
                                addOption("--audio-format", config.containerExt)
                                addOption("--audio-quality", "0")
                            }
                        } else {
                            if (selector != null) addOption("-f", selector)
                            if (ffmpegReady && selector != "18/b" && selector != "b") {
                                addOption("--merge-output-format", config.containerExt)
                            }
                        }

                        if (config.embedMetadata && ffmpegReady) {
                            addOption("--add-metadata")
                        }
                        if (config.embedThumbnail && ffmpegReady) {
                            addOption("--embed-thumbnail")
                        }
                        if (config.embedSubtitles && ffmpegReady && config.mediaKind == MediaKind.VIDEO) {
                            addOption("--write-subs")
                            addOption("--write-auto-subs")
                            addOption("--sub-langs", "${config.subtitleLang}.*")
                            addOption("--embed-subs")
                        }
                        if (useAria2c && aria2cReady) {
                            addOption("--downloader", "libaria2c.so")
                            addOption("--external-downloader-args", "aria2c:'--max-connection-per-server=8 --split=8 --min-split-size=1M'")
                        }
                    }

                    YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                        val safePercent = progress.coerceIn(0f, 100f)
                        val speed = speedRegex.find(line)?.groupValues?.getOrNull(1)
                        onProgress(
                            EngineProgress(
                                percent = safePercent,
                                etaSeconds = etaInSeconds.takeIf { it >= 0 },
                                speedLabel = speed,
                                rawLine = line
                            )
                        )
                    }

                    val resultFile = findLargestMediaFile(outputDir)
                        ?: error("Download finished, but no media file was produced.")
                    return Result.success(resultFile)
                } catch (t: Throwable) {
                    if (isCancellationError(t) || isNonRecoverableError(t)) {
                        return Result.failure(t)
                    }
                    Log.w(TAG, "Download failed (client=${client ?: "default"}, selector=${selector ?: "auto"})", t)
                    lastError = t
                    // Only try alternate selectors on this same client when the format itself wasn't available
                    if (!isFormatUnavailableError(t)) break
                }
            }
        }

        return Result.failure(lastError ?: IllegalStateException("Download failed"))
    }

    private fun buildDownloadSelectorFallbacks(config: DownloadRequestConfig): List<String?> {
        return if (config.mediaKind == MediaKind.AUDIO) {
            listOf(config.formatSelector, "ba/b", null).distinct()
        } else if (ffmpegReady) {
            listOf(config.formatSelector, "bv*+ba/b", "18/b", null).distinct()
        } else {
            listOf("b[ext=mp4]/b", "18/b", null).distinct()
        }
    }

    fun cancel(processId: String): Boolean {
        return runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }.getOrDefault(false)
    }

    suspend fun getVersion(): String = withContext(Dispatchers.IO) {
        if (ensureInitialized().isFailure) return@withContext "Unavailable"
        runCatching {
            YoutubeDL.getInstance().version(context.applicationContext) ?: "Bundled"
        }.getOrDefault("Bundled")
    }

    suspend fun updateEngine(channel: YtDlpChannel): Result<String> = withContext(Dispatchers.IO) {
        val initResult = ensureInitialized()
        if (initResult.isFailure) {
            return@withContext Result.failure(initResult.exceptionOrNull() ?: IllegalStateException("Init failed"))
        }
        updateMutex.withLock {
            runCatching {
                val ytChannel = when (channel) {
                    YtDlpChannel.STABLE -> YoutubeDL.UpdateChannel.STABLE
                    YtDlpChannel.NIGHTLY -> YoutubeDL.UpdateChannel.NIGHTLY
                }
                val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, ytChannel)
                prefs.edit().putLong(KEY_LAST_AUTO_UPDATE_MS, System.currentTimeMillis()).apply()
                val version = YoutubeDL.getInstance().version(context.applicationContext) ?: "Latest"
                when (status) {
                    YoutubeDL.UpdateStatus.DONE -> "Updated to $version"
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Already up to date ($version)"
                    else -> "Version: $version"
                }
            }
        }
    }

    fun isFfmpegReady(): Boolean = ffmpegReady

    private fun mapVideoInfo(info: VideoInfo, normalizedUrl: String): VideoMetadata {
        val rawFormats = info.formats.orEmpty()
            .filter { format -> isPlayableNonDrmFormat(format) }
            .map { format -> mapFormat(format) }
            .distinctBy { it.formatId }

        val bestStream = FormatSelector.pickBestStreamUrl(rawFormats, info.url)

        return VideoMetadata(
            id = info.id ?: UrlParser.extractYouTubeVideoId(normalizedUrl) ?: System.currentTimeMillis().toString(),
            sourceUrl = info.webpageUrl ?: normalizedUrl,
            title = info.title?.ifBlank { null } ?: "Untitled Video",
            uploader = info.uploader?.ifBlank { null } ?: info.extractorKey ?: "Unknown Creator",
            thumbnailUrl = info.thumbnail,
            durationSeconds = info.duration.toLong().coerceAtLeast(0L),
            viewCount = info.viewCount?.toLongOrNull(),
            uploadDate = info.uploadDate,
            description = info.description,
            isLive = false,
            formats = rawFormats,
            directStreamUrl = bestStream,
            extractor = info.extractorKey
        )
    }

    private fun isPlayableNonDrmFormat(format: VideoFormat): Boolean {
        val id = format.formatId.orEmpty()
        val ext = format.ext.orEmpty().lowercase()
        val note = format.formatNote.orEmpty()
        if (id.isBlank() || ext == "mhtml") return false
        if (note.contains("storyboard", ignoreCase = true)) return false
        if (format.vcodec == "none" && format.acodec == "none") return false
        return !format.url.isNullOrBlank() || !format.manifestUrl.isNullOrBlank()
    }

    private fun mapFormat(format: VideoFormat): FormatOption {
        val vcodec = format.vcodec?.takeUnless { it == "none" || it.isBlank() }
        val acodec = format.acodec?.takeUnless { it == "none" || it.isBlank() }
        val isAudioOnly = vcodec == null && acodec != null
        val hasBoth = vcodec != null && acodec != null
        val height = format.height.takeIf { it > 0 }
        val fps = format.fps.takeIf { it > 0 }
        val abr = format.abr.takeIf { it > 0 }
        val sizeBytes = format.fileSize.takeIf { it > 0L } ?: format.fileSizeApproximate.takeIf { it > 0L }
        val ext = format.ext?.lowercase()?.ifBlank { "mp4" } ?: "mp4"

        val label = when {
            isAudioOnly && abr != null -> "$ext · ${abr} kbps"
            isAudioOnly -> "$ext · Audio"
            height != null && fps != null && fps > 30 -> "${height}p${fps} · $ext"
            height != null -> "${height}p · $ext"
            else -> "${format.format ?: format.formatId} · $ext"
        }

        return FormatOption(
            formatId = format.formatId.orEmpty(),
            label = label,
            ext = ext,
            resolution = height?.let { "${it}p" } ?: if (isAudioOnly) "Audio" else null,
            height = height,
            fps = fps,
            vcodec = vcodec,
            acodec = acodec,
            audioBitrateKbps = abr,
            fileSizeBytes = sizeBytes,
            isAudioOnly = isAudioOnly,
            isPreset = false,
            hasBothStreams = hasBoth,
            directUrl = format.url?.takeIf { it.isNotBlank() } ?: format.manifestUrl?.takeIf { it.isNotBlank() }
        )
    }

    private fun findLargestMediaFile(dir: File): File? {
        val mediaExts = setOf("mp4", "mkv", "webm", "m4a", "mp3", "opus", "ogg", "aac", "mov", "flv")
        return dir.listFiles()
            ?.filter { it.isFile && it.length() > 0L && it.extension.lowercase() in mediaExts }
            ?.maxByOrNull { it.length() }
            ?: dir.listFiles()?.filter { it.isFile && it.length() > 0L }?.maxByOrNull { it.length() }
    }

    private fun isFormatUnavailableError(error: Throwable?): Boolean {
        val msg = error?.message.orEmpty()
        return msg.contains("Requested format is not available", ignoreCase = true) ||
            msg.contains("no video formats", ignoreCase = true) ||
            msg.contains("Only images are available", ignoreCase = true) ||
            msg.contains("SABR", ignoreCase = true)
    }

    private fun isCancellationError(error: Throwable?): Boolean {
        val msg = error?.message.orEmpty()
        return msg.contains("cancel", ignoreCase = true) ||
            msg.contains("destroyed", ignoreCase = true)
    }

    private fun isNonRecoverableError(error: Throwable?): Boolean {
        val msg = error?.message.orEmpty()
        return msg.contains("Private video", ignoreCase = true) ||
            msg.contains("Video unavailable", ignoreCase = true) ||
            msg.contains("DRM", ignoreCase = true) ||
            msg.contains("Sign in to confirm", ignoreCase = true) ||
            msg.contains("Unable to resolve host", ignoreCase = true) ||
            msg.contains("Network is unreachable", ignoreCase = true)
    }

    private fun noFormatsAvailableError(title: String): Throwable {
        return IllegalStateException(
            "Found \"$title\", but YouTube returned no downloadable formats. Tap \"Update & Retry\" or switch yt-dlp to Nightly in Settings."
        )
    }

    private fun humanizeError(error: Throwable): Throwable {
        val raw = error.message.orEmpty()
        val friendly = when {
            raw.contains("DRM", ignoreCase = true) ->
                "This video is DRM-protected and cannot be downloaded."
            raw.contains("Private video", ignoreCase = true) ->
                "This video is private and unavailable."
            raw.contains("Sign in to confirm", ignoreCase = true) ->
                "The source requires sign-in or verification for this video."
            raw.contains("Video unavailable", ignoreCase = true) ->
                "This video is unavailable or has been removed."
            raw.contains("Requested format is not available", ignoreCase = true) ->
                "YouTube returned no compatible format for this video. Tap \"Update & Retry\" or switch yt-dlp to Nightly in Settings."
            raw.contains("Unable to resolve host", ignoreCase = true) ||
                raw.contains("Network is unreachable", ignoreCase = true) ->
                "No internet connection. Please check your network and try again."
            else -> raw.lineSequence().lastOrNull { it.isNotBlank() }?.take(200) ?: "Operation failed."
        }
        return IllegalStateException(friendly, error)
    }

    companion object {
        private const val TAG = "YtDlpEngine"
        private const val PREFS_NAME = "tubevault_engine_prefs"
        private const val KEY_LAST_AUTO_UPDATE_MS = "last_auto_update_ms"
        private const val AUTO_UPDATE_COOLDOWN_MS = 12L * 60L * 60L * 1000L

        private val YOUTUBE_CLIENT_STRATEGIES: List<String?> = listOf(
            null,
            "android_vr",
            "android",
            "web_embedded",
            "tv",
            "ios",
            "mweb",
            "web"
        )
    }
}
