package com.chantha.tubevault.data.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.chantha.tubevault.domain.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

data class PublishedMedia(
    val displayName: String,
    val contentUri: Uri,
    val localPath: String?,
    val sizeBytes: Long,
    val extension: String
)

/**
 * Publishes staged media files safely into the device's public Downloads/TubeVault directory.
 * Uses MediaStore with IS_PENDING atomic commits on Android 10+ (Scoped Storage), and direct
 * public directory move + MediaScannerConnection on Android 7–9.
 */
class MediaStorePublisher(private val context: Context) {

    companion object {
        const val RELATIVE_FOLDER = "TubeVault"
    }

    suspend fun publish(
        sourceFile: File,
        desiredBaseTitle: String
    ): Result<PublishedMedia> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFile.exists() && sourceFile.length() > 0L) {
                "Downloaded file is missing or empty"
            }

            val ext = sourceFile.extension.lowercase().ifBlank { "mp4" }
            val safeBase = FormatUtils.sanitizeFileName(desiredBaseTitle)
            val fileName = "$safeBase.$ext"
            val mimeType = FormatUtils.mimeTypeForExtension(ext)
            val sizeBytes = sourceFile.length()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                publishViaMediaStore(sourceFile, fileName, mimeType, ext, sizeBytes)
            } else {
                publishLegacy(sourceFile, safeBase, ext, sizeBytes)
            }
        }
    }

    private fun publishViaMediaStore(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        ext: String,
        sizeBytes: Long
    ): PublishedMedia {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$RELATIVE_FOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val targetUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create MediaStore entry for $fileName")

        try {
            resolver.openOutputStream(targetUri, "w")?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error("Unable to open MediaStore output stream")

            val finalizeValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(targetUri, finalizeValues, null, null)

            return PublishedMedia(
                displayName = fileName,
                contentUri = targetUri,
                localPath = null,
                sizeBytes = sizeBytes,
                extension = ext
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(targetUri, null, null) }
            throw t
        }
    }

    @Suppress("DEPRECATION")
    private fun publishLegacy(
        sourceFile: File,
        safeBase: String,
        ext: String,
        sizeBytes: Long
    ): PublishedMedia {
        val publicDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            RELATIVE_FOLDER
        )
        if (!publicDir.exists() && !publicDir.mkdirs()) {
            error("Unable to create public Downloads/$RELATIVE_FOLDER directory")
        }

        var target = File(publicDir, "$safeBase.$ext")
        var counter = 1
        while (target.exists()) {
            target = File(publicDir, "$safeBase ($counter).$ext")
            counter++
        }

        if (!sourceFile.renameTo(target)) {
            sourceFile.copyTo(target, overwrite = true)
            sourceFile.delete()
        }

        MediaScannerConnection.scanFile(
            context,
            arrayOf(target.absolutePath),
            arrayOf(FormatUtils.mimeTypeForExtension(ext)),
            null
        )

        return PublishedMedia(
            displayName = target.name,
            contentUri = Uri.fromFile(target),
            localPath = target.absolutePath,
            sizeBytes = sizeBytes,
            extension = ext
        )
    }

    suspend fun deleteMedia(contentUri: String?, localPath: String?): Boolean =
        withContext(Dispatchers.IO) {
            var deleted = false
            if (!contentUri.isNullOrBlank()) {
                val uri = runCatching { Uri.parse(contentUri) }.getOrNull()
                if (uri != null && uri.scheme == "content") {
                    deleted = runCatching {
                        context.contentResolver.delete(uri, null, null) > 0
                    }.getOrDefault(false)
                }
            }
            if (!localPath.isNullOrBlank()) {
                val file = File(localPath)
                if (file.exists()) {
                    deleted = file.delete() || deleted
                }
            }
            deleted
        }

    fun stagingRootDir(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "work").apply { mkdirs() }
    }

    suspend fun clearStagingCache(): Long = withContext(Dispatchers.IO) {
        val work = stagingRootDir()
        var freed = 0L
        work.walkBottomUp().forEach { file ->
            if (file != work) {
                freed += if (file.isFile) file.length() else 0L
                runCatching { file.delete() }
            }
        }
        freed
    }
}
