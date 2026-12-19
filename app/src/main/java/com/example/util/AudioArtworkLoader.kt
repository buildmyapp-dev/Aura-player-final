package com.example.util

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Memory-safe, disk-cached, concurrency-throttled album artwork loader supporting
 * MP3, M4A, AAC, FLAC, OGG, WAV, OPUS, and WMA audio files.
 *
 * Extraction pipeline:
 *  1. Byte-budgeted in-memory LRU cache (keyed by URI + size bucket).
 *  2. Persistent disk cache under cacheDir/album_art/ (instant across app restarts).
 *  3. MediaMetadataRetriever embeddedPicture (safe bounds decoding, oversized guard).
 *  4. Android 10+ ContentResolver.loadThumbnail fallback.
 *  5. MediaStore ALBUM_ID albumart URI fallback.
 */
object AudioArtworkLoader {
    private const val MAX_RAW_BYTES = 16 * 1024 * 1024 // 16 MB safety limit
    private const val MAX_MISSING_CACHE_SIZE = 512
    private const val DISK_CACHE_DIR = "album_art"

    private val memoryCacheBytes: Int = run {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        (maxKb / 12).coerceIn(4 * 1024, 24 * 1024)
    }

    private val memoryCache: LruCache<String, Bitmap> by lazy {
        object : LruCache<String, Bitmap>(memoryCacheBytes) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return (value.byteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    private val missingKeys = LinkedHashSet<String>()
    private val extractionSemaphore = Semaphore(4)

    fun bucketSizeFor(targetSizePx: Int): Int {
        return when {
            targetSizePx <= 160 -> 144
            targetSizePx <= 280 -> 256
            else -> 512
        }
    }

    private fun cacheKey(uriString: String, bucketPx: Int): String = "$uriString@$bucketPx"

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        val digits = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = digits[v ushr 4]
            hex[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hex)
    }

    /**
     * Fast non-blocking memory cache lookup so Compose list items display cached covers
     * on frame 1 with zero flicker during scrolling.
     */
    fun peekCachedAlbumArt(uriString: String, targetSizePx: Int = 256): Bitmap? {
        if (uriString.isBlank()) return null
        val bucket = bucketSizeFor(targetSizePx)
        synchronized(memoryCache) {
            return memoryCache.get(cacheKey(uriString, bucket))
                ?: if (bucket < 512) memoryCache.get(cacheKey(uriString, 512)) else null
        }
    }

    /**
     * Returns true if this URI was previously confirmed to have no embedded/system album art.
     */
    fun isKnownMissing(uriString: String): Boolean {
        if (uriString.isBlank()) return true
        synchronized(missingKeys) {
            return uriString in missingKeys
        }
    }

    fun clearMissingEntry(uriString: String) {
        synchronized(missingKeys) {
            missingKeys.remove(uriString)
        }
    }

    suspend fun loadAlbumArt(context: Context, uriString: String, targetSizePx: Int = 256): Bitmap? {
        if (uriString.isBlank()) return null
        val bucket = bucketSizeFor(targetSizePx)
        val key = cacheKey(uriString, bucket)

        synchronized(memoryCache) {
            memoryCache.get(key)?.let { return it }
            if (bucket <= 256) {
                memoryCache.get(cacheKey(uriString, 512))?.let { return it }
            }
        }
        synchronized(missingKeys) {
            if (uriString in missingKeys) return null
        }

        val appContext = context.applicationContext
        val diskFile = File(File(appContext.cacheDir, DISK_CACHE_DIR), "${sha256(key)}.jpg")

        val decoded = withContext(Dispatchers.IO) {
            // Fast path: disk cache hit (never blocks on MediaMetadataRetriever)
            if (diskFile.isFile && diskFile.length() > 0L) {
                try {
                    val bytes = diskFile.readBytes()
                    val bmp = decodeSampledBitmap(bytes, bucket, bucket)
                    if (bmp != null) return@withContext bmp
                    diskFile.delete()
                } catch (_: Exception) {
                    runCatching { diskFile.delete() }
                }
            }

            extractionSemaphore.withPermit {
                // Re-check memory cache after acquiring semaphore in case another coroutine just loaded it
                synchronized(memoryCache) {
                    memoryCache.get(key)?.let { return@withPermit it }
                }
                val extracted = extractArtworkFromAudio(appContext, uriString, bucket)
                if (extracted != null) {
                    saveBitmapToDiskCache(diskFile, extracted)
                }
                extracted
            }
        }

        if (decoded != null) {
            synchronized(memoryCache) {
                memoryCache.put(key, decoded)
            }
            synchronized(missingKeys) {
                missingKeys.remove(uriString)
            }
        } else {
            synchronized(missingKeys) {
                if (missingKeys.size >= MAX_MISSING_CACHE_SIZE) {
                    val first = missingKeys.firstOrNull()
                    if (first != null) missingKeys.remove(first)
                }
                missingKeys.add(uriString)
            }
        }
        return decoded
    }

    private fun extractArtworkFromAudio(context: Context, uriString: String, targetSizePx: Int): Bitmap? {
        val uri = try {
            Uri.parse(uriString)
        } catch (_: Exception) {
            return null
        }

        // Stage 1: MediaMetadataRetriever embedded picture (MP3, M4A, AAC, FLAC, OGG, WAV, etc.)
        //          and video frame thumbnail when playing a video as audio.
        val likelyVideo = isLikelyVideoUri(context, uri, uriString)
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            if (uri.scheme == "content" || uri.scheme == "file") {
                retriever.setDataSource(context, uri)
            } else {
                retriever.setDataSource(uriString)
            }
            if (!likelyVideo) {
                val bytes = retriever.embeddedPicture
                if (bytes != null && bytes.isNotEmpty() && bytes.size <= MAX_RAW_BYTES) {
                    decodeSampledBitmap(bytes, targetSizePx, targetSizePx)?.let { return it }
                }
            } else {
                val embedded = retriever.embeddedPicture
                if (embedded != null && embedded.isNotEmpty() && embedded.size <= MAX_RAW_BYTES) {
                    decodeSampledBitmap(embedded, targetSizePx, targetSizePx)?.let { return it }
                }
                val frame = extractScaledVideoFrame(retriever, targetSizePx)
                if (frame != null) return frame
            }
        } catch (_: Exception) {
            // Fall through to Stage 2/3
        } finally {
            runCatching { retriever?.release() }
        }

        // Stage 2: Android 10+ ContentResolver.loadThumbnail fallback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
            try {
                val thumb = context.contentResolver.loadThumbnail(
                    uri,
                    Size(targetSizePx, targetSizePx),
                    null
                )
                if (thumb != null) return thumb
            } catch (_: Exception) {
                // Fall through to Stage 3
            }
        }

        // Stage 3: MediaStore ALBUM_ID albumart URI fallback
        if (uri.scheme == "content") {
            try {
                val albumId = queryAlbumId(context, uri)
                if (albumId != null && albumId > 0L) {
                    val albumArtUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId
                    )
                    context.contentResolver.openInputStream(albumArtUri)?.use { input ->
                        val bytes = input.readBytes()
                        if (bytes.isNotEmpty() && bytes.size <= MAX_RAW_BYTES) {
                            decodeSampledBitmap(bytes, targetSizePx, targetSizePx)?.let { return it }
                        }
                    }
                }
            } catch (_: Exception) {
                // No album art available
            }
        }

        return null
    }

    fun isLikelyVideoUriString(uriString: String): Boolean {
        val lower = uriString.lowercase()
        if (lower.contains("/video/")) return true
        val path = lower.substringBefore('?').substringBefore('#')
        return path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".webm") ||
            path.endsWith(".mov") || path.endsWith(".3gp") || path.endsWith(".avi") || path.endsWith(".m4v")
    }

    private fun isLikelyVideoUri(context: Context, uri: Uri, uriString: String): Boolean {
        if (isLikelyVideoUriString(uriString)) return true
        if (uri.scheme == "content") {
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
            if (mime != null && mime.startsWith("video/", ignoreCase = true)) return true
        }
        return false
    }

    private fun extractScaledVideoFrame(retriever: MediaMetadataRetriever, targetSizePx: Int): Bitmap? {
        return try {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetSizePx * 2,
                    targetSizePx * 2
                ) ?: retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetSizePx * 2,
                    targetSizePx * 2
                )
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            } ?: return null

            val maxDim = maxOf(raw.width, raw.height)
            if (maxDim > targetSizePx * 2 && targetSizePx > 0) {
                val scale = (targetSizePx * 2).toFloat() / maxDim.toFloat()
                val scaledW = (raw.width * scale).toInt().coerceAtLeast(1)
                val scaledH = (raw.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun queryAlbumId(context: Context, audioUri: Uri): Long? {
        val projection = arrayOf(MediaStore.Audio.Media.ALBUM_ID)
        return try {
            context.contentResolver.query(audioUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                    if (col != -1) cursor.getLong(col) else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveBitmapToDiskCache(file: File, bitmap: Bitmap) {
        try {
            val dir = file.parentFile ?: return
            if (!dir.exists()) dir.mkdirs()
            val temp = File(dir, "${file.name}.tmp")
            FileOutputStream(temp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (temp.isFile && temp.length() > 0L) {
                temp.renameTo(file)
            } else {
                temp.delete()
            }
        } catch (_: Exception) {
            // Disk cache failure must never break playback or UI
        }
    }

    private fun decodeSampledBitmap(data: ByteArray, reqWidth: Int, reqHeight: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var inSampleSize = 1
            while ((bounds.outHeight / inSampleSize) > reqHeight * 2 ||
                (bounds.outWidth / inSampleSize) > reqWidth * 2
            ) {
                inSampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val raw = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: return null
            // Further cap absurdly tall/wide covers so GPU textures stay tiny and crisp
            val maxDim = maxOf(raw.width, raw.height)
            if (maxDim > reqWidth * 2 && reqWidth > 0) {
                val scale = (reqWidth * 2).toFloat() / maxDim.toFloat()
                val scaledW = (raw.width * scale).toInt().coerceAtLeast(1)
                val scaledH = (raw.height * scale).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(raw, scaledW, scaledH, true)
                if (scaled !== raw) raw.recycle()
                scaled
            } else {
                raw
            }
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }
}
