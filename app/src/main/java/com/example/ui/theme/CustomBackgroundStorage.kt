package com.example.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Scaling modes for a user-uploaded custom photo background.
 */
enum class CustomBgScaleMode(val label: String) {
    FILL("Fill"),
    FIT("Fit"),
    CENTER("Center");

    companion object {
        fun fromStored(raw: String?): CustomBgScaleMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FILL
    }
}

/**
 * Persists a user-selected background image into app-private storage (`filesDir/custom_bg/`)
 * so Android Photo Picker temporary URI grants never expire across app restarts.
 * Requires zero broad storage permissions.
 */
object CustomBackgroundStorage {
    private const val DIR_NAME = "custom_bg"
    private const val FILE_NAME = "custom_background.jpg"
    private const val TEMP_FILE_NAME = "custom_background.tmp"
    private const val MAX_DIMENSION_PX = 1920
    private const val JPEG_QUALITY = 88

    const val MIN_DIM_OPACITY = 0f
    const val MAX_DIM_OPACITY = 0.85f
    const val DEFAULT_DIM_OPACITY = 0.55f

    const val MIN_IMAGE_OPACITY = 0.15f
    const val MAX_IMAGE_OPACITY = 1.0f
    const val DEFAULT_IMAGE_OPACITY = 1.0f

    const val MIN_BLUR_RADIUS_DP = 0f
    const val MAX_BLUR_RADIUS_DP = 24f
    const val DEFAULT_BLUR_RADIUS_DP = 0f

    fun clampDimOpacity(value: Float): Float =
        if (value.isNaN()) DEFAULT_DIM_OPACITY else value.coerceIn(MIN_DIM_OPACITY, MAX_DIM_OPACITY)

    fun clampImageOpacity(value: Float): Float =
        if (value.isNaN()) DEFAULT_IMAGE_OPACITY else value.coerceIn(MIN_IMAGE_OPACITY, MAX_IMAGE_OPACITY)

    fun clampBlurRadiusDp(value: Float): Float =
        if (value.isNaN()) DEFAULT_BLUR_RADIUS_DP else value.coerceIn(MIN_BLUR_RADIUS_DP, MAX_BLUR_RADIUS_DP)

    fun clampOffset(value: Float): Float =
        if (value.isNaN()) 0.5f else value.coerceIn(0f, 1f)

    fun computeInSampleSize(srcWidth: Int, srcHeight: Int, maxDim: Int = MAX_DIMENSION_PX): Int {
        if (srcWidth <= 0 || srcHeight <= 0 || maxDim <= 0) return 1
        var sample = 1
        val largest = max(srcWidth, srcHeight)
        while (largest / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    /**
     * Copies, EXIF-rotates, and safely downsamples the picked gallery URI into private app storage.
     * Returns the saved absolute file path on success, or null on failure.
     */
    fun savePickedImage(context: Context, uri: Uri): String? {
        return try {
            val resolver = context.contentResolver
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return null
            }

            val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            var bitmap = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            // Respect EXIF orientation on API 24+
            val rotationDegrees = readExifRotation(context, uri)
            if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (rotated !== bitmap) {
                    bitmap.recycle()
                    bitmap = rotated
                }
            }

            // Cap final largest edge strictly to MAX_DIMENSION_PX to keep memory footprint lean
            val largest = max(bitmap.width, bitmap.height)
            if (largest > MAX_DIMENSION_PX) {
                val scale = MAX_DIMENSION_PX.toFloat() / largest.toFloat()
                val newW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
                val newH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
                if (scaled !== bitmap) {
                    bitmap.recycle()
                    bitmap = scaled
                }
            }

            val targetDir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            val tempFile = File(targetDir, TEMP_FILE_NAME)
            val finalFile = File(targetDir, FILE_NAME)

            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.flush()
            }
            bitmap.recycle()

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            // Append nothing to path; callers track a revision counter to refresh UI safely
            finalFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun readExifRotation(context: Context, uri: Uri): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return 0f
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) {
            0f
        }
    }

    fun loadBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun hasValidFile(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val file = File(path)
        return file.exists() && file.isFile && file.length() > 0L
    }

    fun removeCustomBackground(context: Context, path: String?) {
        runCatching {
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.exists()) f.delete()
            }
            val dir = File(context.filesDir, DIR_NAME)
            if (dir.exists()) {
                dir.listFiles()?.forEach { runCatching { it.delete() } }
            }
        }
    }
}
