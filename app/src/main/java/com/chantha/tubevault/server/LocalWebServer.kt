package com.chantha.tubevault.server

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.chantha.tubevault.data.local.SettingsDataStore
import com.chantha.tubevault.data.repository.DownloadRepository
import com.chantha.tubevault.data.repository.MediaRepository
import com.chantha.tubevault.domain.model.AudioFormat
import com.chantha.tubevault.domain.model.DownloadItem
import com.chantha.tubevault.domain.model.DownloadRequestConfig
import com.chantha.tubevault.domain.model.MediaKind
import com.chantha.tubevault.domain.model.VideoContainer
import com.chantha.tubevault.domain.model.VideoMetadata
import com.chantha.tubevault.domain.model.VideoQualityPreset
import com.chantha.tubevault.domain.util.FormatSelector
import com.chantha.tubevault.domain.util.FormatUtils
import com.chantha.tubevault.domain.util.UrlParser
import com.chantha.tubevault.service.DownloadForegroundService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight embedded HTTP/1.1 server allowing any desktop or mobile browser on the same
 * Wi-Fi/hotspot network to fetch videos, monitor the download queue, stream saved media
 * with HTTP Range (206 Partial Content) seeking, and download files straight to a PC.
 *
 * Security notes:
 * - Zero raw filesystem paths are accepted from HTTP clients; media is referenced solely by Room UUID.
 * - Optional 6-digit PIN auth issues random HttpOnly SameSite=Lax session cookies.
 */
class LocalWebServer(
    private val context: Context,
    private val downloadRepository: DownloadRepository,
    private val mediaRepository: MediaRepository,
    private val settingsDataStore: SettingsDataStore,
    val port: Int
) {

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null

    private val validSessions: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val secureRandom = SecureRandom()

    private val webHtmlBytes: ByteArray by lazy {
        context.assets.open("web/index.html").use { it.readBytes() }
    }

    val isRunning: Boolean
        get() = running.get()

    @Throws(IOException::class)
    fun start() {
        if (running.getAndSet(true)) return
        val socket = ServerSocket(port, 32, InetAddress.getByName("0.0.0.0")).apply {
            reuseAddress = true
        }
        serverSocket = socket
        val pool = Executors.newFixedThreadPool(12)
        workerPool = pool

        acceptThread = Thread({
            while (running.get()) {
                try {
                    val client = socket.accept()
                    client.soTimeout = 30_000
                    pool.execute { handleClient(client) }
                } catch (e: SocketException) {
                    if (running.get()) Log.w(TAG, "Accept socket error", e)
                } catch (t: Throwable) {
                    if (running.get()) Log.w(TAG, "Unexpected accept error", t)
                }
            }
        }, "TubeVault-WebAccept-$port").apply {
            isDaemon = true
            start()
        }
        Log.i(TAG, "TubeVault local web server started on port $port")
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        workerPool?.shutdownNow()
        workerPool = null
        acceptThread?.interrupt()
        acceptThread = null
        validSessions.clear()
        Log.i(TAG, "TubeVault local web server stopped")
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            try {
                val input = BufferedInputStream(sock.getInputStream(), 16 * 1024)
                val output = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) {
                    sendJsonError(output, 400, "Bad Request", "Malformed HTTP request line")
                    return
                }

                val method = parts[0].uppercase(Locale.US)
                val rawTarget = parts[1]
                val path = rawTarget.substringBefore('?')
                val query = parseQuery(rawTarget.substringAfter('?', missingDelimiterValue = ""))

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase(Locale.US)
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
                val bodyBytes = if (contentLength > 0 && (method == "POST" || method == "PUT" || method == "PATCH")) {
                    readExactBytes(input, contentLength)
                } else {
                    ByteArray(0)
                }

                routeRequest(method, path, query, headers, bodyBytes, output)
                output.flush()
            } catch (t: Throwable) {
                Log.d(TAG, "Client connection ended: ${t.message}")
            }
        }
    }

    private fun routeRequest(
        method: String,
        path: String,
        query: Map<String, String>,
        headers: Map<String, String>,
        bodyBytes: ByteArray,
        output: OutputStream
    ) {
        // Public routes
        if (method == "GET" && (path == "/" || path == "/index.html")) {
            sendBytes(output, 200, "OK", "text/html; charset=utf-8", webHtmlBytes)
            return
        }

        val settings = runBlocking { settingsDataStore.settingsFlow.first() }
        val authRequired = settings.webAccessRequirePin && settings.webAccessPin.isNotBlank()
        val isAuthenticated = !authRequired || isSessionValid(headers)

        if (method == "GET" && path == "/api/health") {
            val json = JSONObject()
                .put("ok", true)
                .put("app", "TubeVault")
                .put("authRequired", authRequired)
                .put("authenticated", isAuthenticated)
                .put("port", port)
                .put("ytDlpVersion", settings.ytDlpVersion)
            sendJson(output, 200, "OK", json)
            return
        }

        if (method == "POST" && path == "/api/auth") {
            val body = parseJson(bodyBytes)
            val submittedPin = body?.optString("pin", "").orEmpty().trim()
            if (!authRequired || constantTimeEquals(submittedPin, settings.webAccessPin)) {
                val token = generateSessionToken()
                validSessions.add(token)
                val extraHeaders = listOf("Set-Cookie: $SESSION_COOKIE=$token; Path=/; HttpOnly; SameSite=Lax")
                sendJson(output, 200, "OK", JSONObject().put("authenticated", true), extraHeaders)
            } else {
                sendJsonError(output, 401, "Unauthorized", "Incorrect PIN. Check the TubeVault app on your phone.")
            }
            return
        }

        if (method == "POST" && path == "/api/logout") {
            extractSessionCookie(headers)?.let { validSessions.remove(it) }
            val extraHeaders = listOf("Set-Cookie: $SESSION_COOKIE=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax")
            sendJson(output, 200, "OK", JSONObject().put("ok", true), extraHeaders)
            return
        }

        if (method == "GET" && path == "/favicon.ico") {
            sendBytes(output, 204, "No Content", "image/x-icon", ByteArray(0))
            return
        }

        // Everything else requires PIN session when PIN protection is enabled
        if (!isAuthenticated) {
            sendJsonError(output, 401, "Unauthorized", "PIN authentication required")
            return
        }

        when {
            method == "POST" && path == "/api/fetch" -> handleFetch(bodyBytes, output)
            method == "POST" && path == "/api/downloads" -> handleEnqueueDownload(bodyBytes, output)
            method == "GET" && path == "/api/queue" -> handleGetQueue(output)
            method == "GET" && path == "/api/library" -> handleGetLibrary(output)
            method == "POST" && path.startsWith("/api/queue/") && path.endsWith("/cancel") -> {
                val id = path.removePrefix("/api/queue/").removeSuffix("/cancel")
                handleQueueCancel(id, output)
            }
            method == "POST" && path.startsWith("/api/queue/") && path.endsWith("/retry") -> {
                val id = path.removePrefix("/api/queue/").removeSuffix("/retry")
                handleQueueRetry(id, output)
            }
            method == "DELETE" && path.startsWith("/api/queue/") -> {
                val id = path.removePrefix("/api/queue/")
                handleQueueDelete(id, output)
            }
            method == "POST" && path.startsWith("/api/library/") && path.endsWith("/favorite") -> {
                val id = path.removePrefix("/api/library/").removeSuffix("/favorite")
                handleToggleFavorite(id, output)
            }
            method == "DELETE" && path.startsWith("/api/library/") -> {
                val id = path.removePrefix("/api/library/")
                val deleteFile = query["deleteFile"]?.equals("true", ignoreCase = true) == true
                handleLibraryDelete(id, deleteFile, output)
            }
            (method == "GET" || method == "HEAD") && path.startsWith("/api/media/") && path.endsWith("/stream") -> {
                val id = path.removePrefix("/api/media/").removeSuffix("/stream")
                handleServeMedia(id, asAttachment = false, headOnly = method == "HEAD", headers = headers, output = output)
            }
            (method == "GET" || method == "HEAD") && path.startsWith("/api/media/") && path.endsWith("/download") -> {
                val id = path.removePrefix("/api/media/").removeSuffix("/download")
                handleServeMedia(id, asAttachment = true, headOnly = method == "HEAD", headers = headers, output = output)
            }
            else -> sendJsonError(output, 404, "Not Found", "Unknown endpoint: $path")
        }
    }

    private fun handleFetch(bodyBytes: ByteArray, output: OutputStream) {
        val body = parseJson(bodyBytes)
        val rawUrl = body?.optString("url", "").orEmpty().trim()
        if (!UrlParser.isValidHttpUrl(UrlParser.extractFirstUrl(rawUrl) ?: rawUrl)) {
            sendJsonError(output, 400, "Bad Request", "Please enter a valid YouTube or HTTP/HTTPS video URL.")
            return
        }

        val result = runBlocking { downloadRepository.fetchMetadata(rawUrl) }
        result.onSuccess { meta ->
            sendJson(output, 200, "OK", videoMetadataToJson(meta))
        }.onFailure { err ->
            sendJsonError(output, 422, "Unprocessable Entity", err.message ?: "Failed to fetch video info")
        }
    }

    private fun handleEnqueueDownload(bodyBytes: ByteArray, output: OutputStream) {
        val body = parseJson(bodyBytes)
        if (body == null) {
            sendJsonError(output, 400, "Bad Request", "Invalid JSON payload")
            return
        }

        val sourceUrl = UrlParser.normalizeUrl(body.optString("url", ""))
        if (!UrlParser.isValidHttpUrl(sourceUrl)) {
            sendJsonError(output, 400, "Bad Request", "Invalid video URL")
            return
        }

        val mediaKind = if (body.optString("mediaKind", "VIDEO").equals("AUDIO", ignoreCase = true)) {
            MediaKind.AUDIO
        } else {
            MediaKind.VIDEO
        }

        val metadata = VideoMetadata(
            id = body.optString("videoId").ifBlank {
                UrlParser.extractYouTubeVideoId(sourceUrl) ?: System.currentTimeMillis().toString()
            },
            sourceUrl = sourceUrl,
            title = body.optString("title").ifBlank { "Untitled Video" },
            uploader = body.optString("uploader").ifBlank { "Unknown Creator" },
            thumbnailUrl = body.optString("thumbnailUrl").ifBlank { null },
            durationSeconds = body.optLong("durationSeconds", 0L).coerceAtLeast(0L),
            viewCount = null,
            uploadDate = null,
            description = null
        )

        val config = if (mediaKind == MediaKind.AUDIO) {
            val audioFmt = AudioFormat.entries.firstOrNull {
                it.ext.equals(body.optString("containerExt", "m4a"), ignoreCase = true)
            } ?: AudioFormat.M4A
            DownloadRequestConfig(
                formatSelector = FormatSelector.buildAudioSelector(audioFmt),
                formatLabel = "${audioFmt.label} Audio",
                mediaKind = MediaKind.AUDIO,
                containerExt = audioFmt.ext,
                embedThumbnail = body.optBoolean("embedThumbnail", true),
                embedMetadata = body.optBoolean("embedMetadata", true),
                embedSubtitles = false
            )
        } else {
            val container = VideoContainer.entries.firstOrNull {
                it.ext.equals(body.optString("containerExt", "mp4"), ignoreCase = true)
            } ?: VideoContainer.MP4
            val qualityName = body.optString("quality", "FHD_1080")
            val preset = VideoQualityPreset.entries.firstOrNull {
                it.name.equals(qualityName, ignoreCase = true) ||
                    it.label.equals(qualityName, ignoreCase = true)
            } ?: VideoQualityPreset.FHD_1080
            DownloadRequestConfig(
                formatSelector = FormatSelector.buildVideoSelector(preset, container),
                formatLabel = "${preset.label} · ${container.label}",
                mediaKind = MediaKind.VIDEO,
                containerExt = container.ext,
                embedThumbnail = body.optBoolean("embedThumbnail", true),
                embedMetadata = body.optBoolean("embedMetadata", true),
                embedSubtitles = body.optBoolean("embedSubtitles", false)
            )
        }

        val item = runBlocking { downloadRepository.enqueueDownload(metadata, config) }
        DownloadForegroundService.startQueue(context.applicationContext)
        sendJson(output, 201, "Created", downloadItemToJson(item))
    }

    private fun handleGetQueue(output: OutputStream) {
        val items = runBlocking { downloadRepository.observeQueue().first() }
        val arr = JSONArray()
        items.forEach { arr.put(downloadItemToJson(it)) }
        sendJson(output, 200, "OK", JSONObject().put("items", arr))
    }

    private fun handleGetLibrary(output: OutputStream) {
        val items = runBlocking { downloadRepository.observeCompleted().first() }
        val totalBytes = items.sumOf { it.totalBytes.coerceAtLeast(0L) }
        val arr = JSONArray()
        items.forEach { arr.put(downloadItemToJson(it)) }
        sendJson(
            output,
            200,
            "OK",
            JSONObject()
                .put("totalStorageBytes", totalBytes)
                .put("items", arr)
        )
    }

    private fun handleQueueCancel(id: String, output: OutputStream) {
        if (id.isBlank()) {
            sendJsonError(output, 400, "Bad Request", "Missing download id")
            return
        }
        DownloadForegroundService.cancelDownload(context.applicationContext, id)
        runBlocking { downloadRepository.markCancelled(id) }
        sendJson(output, 200, "OK", JSONObject().put("ok", true))
    }

    private fun handleQueueRetry(id: String, output: OutputStream) {
        if (id.isBlank()) {
            sendJsonError(output, 400, "Bad Request", "Missing download id")
            return
        }
        runBlocking { downloadRepository.retry(id) }
        DownloadForegroundService.startQueue(context.applicationContext)
        sendJson(output, 200, "OK", JSONObject().put("ok", true))
    }

    private fun handleQueueDelete(id: String, output: OutputStream) {
        if (id.isBlank()) {
            sendJsonError(output, 400, "Bad Request", "Missing download id")
            return
        }
        DownloadForegroundService.cancelDownload(context.applicationContext, id)
        runBlocking { downloadRepository.deleteQueueItem(id) }
        sendJson(output, 200, "OK", JSONObject().put("ok", true))
    }

    private fun handleToggleFavorite(id: String, output: OutputStream) {
        val item = runBlocking { downloadRepository.getById(id) }
        if (item == null) {
            sendJsonError(output, 404, "Not Found", "Media item not found")
            return
        }
        runBlocking { mediaRepository.toggleFavorite(item.id, item.isFavorite) }
        sendJson(output, 200, "OK", JSONObject().put("isFavorite", !item.isFavorite))
    }

    private fun handleLibraryDelete(id: String, deleteFile: Boolean, output: OutputStream) {
        val item = runBlocking { downloadRepository.getById(id) }
        if (item == null) {
            sendJsonError(output, 404, "Not Found", "Media item not found")
            return
        }
        runBlocking { mediaRepository.deleteItem(item, deleteFromStorage = deleteFile) }
        sendJson(output, 200, "OK", JSONObject().put("ok", true))
    }

    private fun handleServeMedia(
        id: String,
        asAttachment: Boolean,
        headOnly: Boolean,
        headers: Map<String, String>,
        output: OutputStream
    ) {
        val item = runBlocking { downloadRepository.getById(id) }
        if (item == null) {
            sendJsonError(output, 404, "Not Found", "Media item not found")
            return
        }

        val mimeType = FormatUtils.mimeTypeForExtension(item.containerExt)
        val safeName = "${FormatUtils.sanitizeFileName(item.title)}.${item.containerExt.ifBlank { "mp4" }}"
        val encodedName = URLEncoder.encode(safeName, "UTF-8").replace("+", "%20")

        val pfd = openMediaDescriptor(item)
        if (pfd == null) {
            sendJsonError(output, 404, "Not Found", "Media file is no longer available on device storage")
            return
        }

        pfd.use { descriptor ->
            val totalSize = descriptor.statSize.takeIf { it > 0L } ?: item.totalBytes
            if (totalSize <= 0L) {
                sendJsonError(output, 500, "Internal Server Error", "Unable to determine media file size")
                return
            }

            val rangeHeader = headers["range"]
            val parsedRange = if (!rangeHeader.isNullOrBlank()) HttpRangeParser.parse(rangeHeader, totalSize) else null
            if (!rangeHeader.isNullOrBlank() && parsedRange == null) {
                val resp = buildString {
                    append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                    append("Content-Range: bytes */$totalSize\r\n")
                    append("Content-Length: 0\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(resp.toByteArray(Charsets.US_ASCII))
                return
            }

            val start = parsedRange?.start ?: 0L
            val length = parsedRange?.contentLength ?: totalSize
            val statusLine = if (parsedRange != null) "206 Partial Content" else "200 OK"

            val respHeaders = buildString {
                append("HTTP/1.1 $statusLine\r\n")
                append("Content-Type: $mimeType\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $length\r\n")
                if (parsedRange != null) {
                    append("Content-Range: ${parsedRange.toContentRangeHeader(totalSize)}\r\n")
                }
                if (asAttachment) {
                    append("Content-Disposition: attachment; filename=\"${safeName.replace("\"", "_")}\"; filename*=UTF-8''$encodedName\r\n")
                } else {
                    append("Content-Disposition: inline; filename=\"${safeName.replace("\"", "_")}\"\r\n")
                }
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(respHeaders.toByteArray(Charsets.UTF_8))

            if (headOnly) return

            FileInputStream(descriptor.fileDescriptor).use { fis ->
                if (start > 0L) {
                    fis.channel.position(start)
                }
                val buffer = ByteArray(64 * 1024)
                var remaining = length
                while (remaining > 0L) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = fis.read(buffer, 0, toRead)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    remaining -= read
                }
            }
        }
    }

    private fun openMediaDescriptor(item: DownloadItem): ParcelFileDescriptor? {
        if (!item.contentUri.isNullOrBlank()) {
            val uri = runCatching { Uri.parse(item.contentUri) }.getOrNull()
            if (uri != null) {
                val pfd = runCatching {
                    when (uri.scheme) {
                        "content" -> context.contentResolver.openFileDescriptor(uri, "r")
                        "file" -> uri.path?.let { File(it) }?.takeIf { it.exists() }
                            ?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
                        else -> null
                    }
                }.getOrNull()
                if (pfd != null) return pfd
            }
        }
        if (!item.localPath.isNullOrBlank()) {
            val file = File(item.localPath)
            if (file.exists()) {
                return runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                }.getOrNull()
            }
        }
        return null
    }

    private fun videoMetadataToJson(meta: VideoMetadata): JSONObject {
        val presetsArr = JSONArray()
        val presets = FormatSelector.buildVideoPresets(meta.formats, VideoContainer.MP4)
        presets.forEach { preset ->
            val enumName = VideoQualityPreset.entries.firstOrNull { it.label == preset.label }?.name ?: "BEST"
            presetsArr.put(
                JSONObject()
                    .put("key", enumName)
                    .put("label", preset.label)
                    .put("sizeLabel", preset.fileSizeBytes?.let { FormatUtils.formatFileSize(it) } ?: "Auto size")
            )
        }

        return JSONObject()
            .put("id", meta.id)
            .put("sourceUrl", meta.sourceUrl)
            .put("title", meta.title)
            .put("uploader", meta.uploader)
            .put("thumbnailUrl", meta.thumbnailUrl ?: JSONObject.NULL)
            .put("durationSeconds", meta.durationSeconds)
            .put("durationLabel", FormatUtils.formatDuration(meta.durationSeconds))
            .put("viewCountLabel", FormatUtils.formatViewCount(meta.viewCount))
            .put("uploadDate", FormatUtils.parseUploadDate(meta.uploadDate) ?: JSONObject.NULL)
            .put("qualityPresets", presetsArr)
    }

    private fun downloadItemToJson(item: DownloadItem): JSONObject {
        return JSONObject()
            .put("id", item.id)
            .put("sourceUrl", item.sourceUrl)
            .put("videoId", item.videoId)
            .put("title", item.title)
            .put("uploader", item.uploader)
            .put("thumbnailUrl", item.thumbnailUrl ?: JSONObject.NULL)
            .put("durationSeconds", item.durationSeconds)
            .put("durationLabel", FormatUtils.formatDuration(item.durationSeconds))
            .put("mediaKind", item.mediaKind.name)
            .put("formatLabel", item.formatLabel)
            .put("containerExt", item.containerExt)
            .put("status", item.status.name)
            .put("progressPercent", item.progressPercent.toDouble())
            .put("totalBytes", item.totalBytes)
            .put("sizeLabel", FormatUtils.formatFileSize(item.totalBytes))
            .put("speedLabel", item.speedLabel ?: JSONObject.NULL)
            .put("etaLabel", FormatUtils.formatEta(item.etaSeconds))
            .put("errorMessage", item.errorMessage ?: JSONObject.NULL)
            .put("isFavorite", item.isFavorite)
            .put("streamUrl", "/api/media/${item.id}/stream")
            .put("downloadUrl", "/api/media/${item.id}/download")
    }

    private fun isSessionValid(headers: Map<String, String>): Boolean {
        val cookieToken = extractSessionCookie(headers)
        return cookieToken != null && validSessions.contains(cookieToken)
    }

    private fun extractSessionCookie(headers: Map<String, String>): String? {
        val cookieHeader = headers["cookie"] ?: return null
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$SESSION_COOKIE=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(Charsets.UTF_8),
            b.toByteArray(Charsets.UTF_8)
        )
    }

    private fun parseJson(bytes: ByteArray): JSONObject? {
        if (bytes.isEmpty()) return null
        return runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull()
    }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else {
                    val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                    val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                    k to v
                }
            }
            .toMap()
    }

    private fun readAsciiLine(input: InputStream): String? {
        val out = ByteArrayOutputStream(128)
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (out.size() == 0) null else out.toString("US-ASCII")
            }
            if (b == '\n'.code) {
                val str = out.toString("US-ASCII")
                return if (prev == '\r'.code && str.endsWith('\r')) str.dropLast(1) else str
            }
            if (out.size() > 16 * 1024) throw IOException("Header line too long")
            out.write(b)
            prev = b
        }
    }

    private fun readExactBytes(input: InputStream, length: Int): ByteArray {
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == length) buffer else buffer.copyOf(offset)
    }

    private fun sendJson(
        output: OutputStream,
        status: Int,
        reason: String,
        json: JSONObject,
        extraHeaders: List<String> = emptyList()
    ) {
        sendBytes(output, status, reason, "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8), extraHeaders)
    }

    private fun sendJsonError(output: OutputStream, status: Int, reason: String, message: String) {
        sendJson(output, status, reason, JSONObject().put("error", message))
    }

    private fun sendBytes(
        output: OutputStream,
        status: Int,
        reason: String,
        contentType: String,
        bytes: ByteArray,
        extraHeaders: List<String> = emptyList()
    ) {
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            extraHeaders.forEach { append("$it\r\n") }
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.UTF_8))
        if (bytes.isNotEmpty()) {
            output.write(bytes)
        }
    }

    companion object {
        private const val TAG = "LocalWebServer"
        private const val SESSION_COOKIE = "tv_session"
        private const val MAX_BODY_BYTES = 1024 * 1024
    }
}
