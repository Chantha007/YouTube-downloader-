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
 * Handles initialization, metadata extraction, progressive downloads, cancellation, and updates.
 * Note: Never attempts to bypass DRM, paywalls, or private authentication restrictions.
 */
class YtDlpEngine(private val context: Context) {

    private val initMutex = Mutex()

    @Volatile
    private var initialized = false

    @Volatile
    private var ffmpegReady = false

    @Volatile
    private var aria2cReady = false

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
     * Fetches metadata and available non-DRM formats for the provided URL.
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

        val isYt = UrlParser.isYouTubeUrl(normalizedUrl)
        val strategies: List<String?> = if (isYt) listOf(null, "android", "web") else listOf(null)
        var lastError: Throwable? = null

        for (client in strategies) {
            try {
                val request = YoutubeDLRequest(normalizedUrl).apply {
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    addOption("--socket-timeout", "20")
                    if (client != null) {
                        addOption("--extractor-args", "youtube:player_client=$client")
                    }
                }
                val info = YoutubeDL.getInstance().getInfo(request)
                return@withContext Result.success(mapVideoInfo(info, normalizedUrl))
            } catch (t: Throwable) {
                Log.w(TAG, "Metadata fetch failed with client=${client ?: "default"}", t)
                lastError = t
            }
        }

        Result.failure(humanizeError(lastError ?: IllegalStateException("Failed to fetch video info")))
    }

    /**
     * Downloads media into [outputDir] using the specified [config] and emits live progress updates.
     * Returns the resulting output file inside [outputDir].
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
        val outputTemplate = File(outputDir, "%(id)s.%(ext)s").absolutePath
        val isYt = UrlParser.isYouTubeUrl(sourceUrl)
        val strategies: List<String?> = if (isYt) listOf(null, "android", "web") else listOf(null)
        var lastError: Throwable? = null

        for (client in strategies) {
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

                    // Fall back safely to progressive MP4 if FFmpeg failed to initialize
                    if (config.mediaKind == MediaKind.AUDIO) {
                        addOption("-f", config.formatSelector)
                        if (ffmpegReady) {
                            addOption("-x")
                            addOption("--audio-format", config.containerExt)
                            addOption("--audio-quality", "0")
                        }
                    } else {
                        if (ffmpegReady) {
                            addOption("-f", config.formatSelector)
                            addOption("--merge-output-format", config.containerExt)
                        } else {
                            addOption("-f", "b[ext=mp4]/b")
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
                return@withContext Result.success(resultFile)
            } catch (t: Throwable) {
                if (t.message?.contains("cancel", ignoreCase = true) == true ||
                    t.message?.contains("destroyed", ignoreCase = true) == true
                ) {
                    return@withContext Result.failure(t)
                }
                Log.w(TAG, "Download failed with client=${client ?: "default"}", t)
                lastError = t
            }
        }

        Result.failure(humanizeError(lastError ?: IllegalStateException("Download failed")))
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
        runCatching {
            val ytChannel = when (channel) {
                YtDlpChannel.STABLE -> YoutubeDL.UpdateChannel.STABLE
                YtDlpChannel.NIGHTLY -> YoutubeDL.UpdateChannel.NIGHTLY
            }
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, ytChannel)
            val version = YoutubeDL.getInstance().version(context.applicationContext) ?: "Latest"
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> "Updated to $version"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Already up to date ($version)"
                else -> "Version: $version"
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
        if (id.isBlank() || ext == "mhtml") return false
        return true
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
            directUrl = format.url
        )
    }

    private fun findLargestMediaFile(dir: File): File? {
        val mediaExts = setOf("mp4", "mkv", "webm", "m4a", "mp3", "opus", "ogg", "aac", "mov", "flv")
        return dir.listFiles()
            ?.filter { it.isFile && it.length() > 0L && it.extension.lowercase() in mediaExts }
            ?.maxByOrNull { it.length() }
            ?: dir.listFiles()?.filter { it.isFile && it.length() > 0L }?.maxByOrNull { it.length() }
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
            raw.contains("Unable to resolve host", ignoreCase = true) ||
                raw.contains("Network is unreachable", ignoreCase = true) ->
                "No internet connection. Please check your network and try again."
            else -> raw.lineSequence().lastOrNull { it.isNotBlank() }?.take(180) ?: "Operation failed."
        }
        return IllegalStateException(friendly, error)
    }

    companion object {
        private const val TAG = "YtDlpEngine"
    }
}
