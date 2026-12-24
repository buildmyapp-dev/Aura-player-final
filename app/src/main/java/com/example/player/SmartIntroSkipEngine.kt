package com.example.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

data class IntroAnalysisResult(
    val detectedVocalStartMs: Long,
    val confidence: Float,
    val method: String // "lyrics", "audio_analysis", "fallback"
)

/**
 * Intelligent Smart Song Intro Skip analyzer.
 *
 * Strategy (100% offline, zero extra dependencies, non-blocking):
 *  1. Checks embedded lyrics timestamps (LRC `[mm:ss.xx]` markers inside ID3/metadata or USLT).
 *  2. Decodes up to the first 45 seconds of PCM audio using Android `MediaExtractor` + `MediaCodec`,
 *     computing 100ms frame RMS energy, pause density, and zero-crossing stability to distinguish
 *     silence and sparse spoken intros from sustained melodic/vocal entry.
 *  3. Calculates Playback Start = max(0, Detected Vocal Start - 3000ms).
 *  4. Safely falls back to 0ms whenever confidence is low or decoding is unavailable.
 */
object SmartIntroSkipEngine {
    const val DEFAULT_LEAD_IN_MS = 3_000L
    const val MAX_ANALYSIS_WINDOW_MS = 45_000L
    private const val FRAME_MS = 100
    private const val MIN_SONG_DURATION_FOR_SKIP_MS = 25_000L
    private const val MIN_INTRO_TRIGGER_MS = 4_000L
    private const val MAX_ALLOWED_SKIP_RATIO = 0.45f

    /**
     * Pure deterministic calculation of the effective playback start position in milliseconds.
     * - Never returns a negative value.
     * - Respects per-song disable toggle and manual override.
     * - Subtracts [leadInMs] (3000ms by default) from the automatically detected vocal start.
     */
    fun computeEffectivePlaybackStartMs(
        detectedVocalStartMs: Long,
        manualStartMs: Long,
        disabledForSong: Boolean,
        durationMs: Long,
        leadInMs: Long = DEFAULT_LEAD_IN_MS
    ): Long {
        if (disabledForSong) return 0L
        val safeMax = if (durationMs > 0L) {
            (durationMs - 10_000L).coerceAtLeast(0L)
        } else {
            MAX_ANALYSIS_WINDOW_MS
        }

        if (manualStartMs >= 0L) {
            return manualStartMs.coerceIn(0L, safeMax)
        }

        if (detectedVocalStartMs < MIN_INTRO_TRIGGER_MS) {
            return 0L
        }
        if (durationMs in 1L until MIN_SONG_DURATION_FOR_SKIP_MS) {
            return 0L
        }

        val computed = (detectedVocalStartMs - leadInMs).coerceAtLeast(0L)
        val capByRatio = if (durationMs > 0L) {
            (durationMs * MAX_ALLOWED_SKIP_RATIO).toLong().coerceAtMost(safeMax)
        } else {
            safeMax
        }
        return computed.coerceIn(0L, capByRatio.coerceAtLeast(0L))
    }

    /**
     * Parses the earliest sung lyric timestamp from LRC-formatted embedded lyrics text.
     * Returns null when no reliable timestamped lyrics are present.
     */
    fun parseFirstLyricTimestampMs(lyricsText: String?): Long? {
        if (lyricsText.isNullOrBlank()) return null
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
        var earliest: Long? = null
        for (match in regex.findAll(lyricsText)) {
            val lineEnd = lyricsText.indexOf('\n', match.range.last).let { if (it < 0) lyricsText.length else it }
            val lineText = lyricsText.substring(match.range.last + 1, lineEnd).trim()
            // Ignore empty/header marker lines like [00:00.00] or [00:02.00] Music
            if (lineText.isEmpty() || lineText.equals("intro", ignoreCase = true) ||
                lineText.equals("music", ignoreCase = true) || lineText.equals("instrumental", ignoreCase = true)
            ) {
                continue
            }
            val mins = match.groupValues[1].toLongOrNull() ?: continue
            val secs = match.groupValues[2].toLongOrNull() ?: continue
            if (secs >= 60L) continue
            val fracRaw = match.groupValues[3]
            val fracMs = when (fracRaw.length) {
                1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                3 -> fracRaw.toLongOrNull() ?: 0L
                else -> 0L
            }
            val totalMs = mins * 60_000L + secs * 1_000L + fracMs
            if (totalMs in 1L..MAX_ANALYSIS_WINDOW_MS) {
                if (earliest == null || totalMs < earliest) {
                    earliest = totalMs
                }
            }
        }
        return earliest
    }

    /**
     * Analyzes 100ms audio energy & zero-crossing frames to detect where sustained song vocals/music
     * begin after initial silence or sparse spoken introductions.
     * Pure JVM function for straightforward unit testing.
     */
    fun detectVocalStartFromFrames(
        frameRms: FloatArray,
        frameZcr: FloatArray,
        frameDurationMs: Int = FRAME_MS
    ): IntroAnalysisResult {
        if (frameRms.size < 25) {
            return IntroAnalysisResult(0L, 0f, "fallback")
        }

        val sorted = frameRms.sortedArray()
        val medianRms = sorted[sorted.size / 2].coerceAtLeast(0.005f)
        val p85Rms = sorted[(sorted.size * 85) / 100].coerceAtLeast(medianRms)
        if (p85Rms < 0.02f) {
            return IntroAnalysisResult(0L, 0f, "fallback")
        }

        val silenceThreshold = (p85Rms * 0.16f).coerceAtLeast(0.008f)
        val vocalSustainedThreshold = (p85Rms * 0.42f).coerceAtLeast(0.025f)
        val sustainedWindowFrames = 14 // 1.4 seconds of sustained musical/vocal energy

        // Find first sustained musical/vocal segment skipping silence & erratic/paused speech intros
        for (i in 0..(frameRms.size - sustainedWindowFrames)) {
            var activeCount = 0
            var strongCount = 0
            var zcrSum = 0f
            var rmsSum = 0f
            var rmsVarSum = 0f

            for (j in 0 until sustainedWindowFrames) {
                val r = frameRms[i + j]
                val z = if (i + j < frameZcr.size) frameZcr[i + j] else 0.1f
                if (r >= silenceThreshold) activeCount++
                if (r >= vocalSustainedThreshold) strongCount++
                rmsSum += r
                zcrSum += z
            }

            val avgRms = rmsSum / sustainedWindowFrames
            val avgZcr = zcrSum / sustainedWindowFrames
            for (j in 0 until sustainedWindowFrames) {
                val diff = frameRms[i + j] - avgRms
                rmsVarSum += diff * diff
            }
            val stdDev = sqrt((rmsVarSum / sustainedWindowFrames).toDouble()).toFloat()
            val stability = if (avgRms > 0.001f) 1f - (stdDev / (avgRms * 1.6f)).coerceIn(0f, 1f) else 0f
            val density = activeCount.toFloat() / sustainedWindowFrames
            val strongDensity = strongCount.toFloat() / sustainedWindowFrames

            // Real song vocals/music exhibit high density, sustained RMS, and moderate ZCR
            val looksSustainedSong = density >= 0.85f &&
                strongDensity >= 0.65f &&
                avgZcr in 0.02f..0.48f &&
                stability >= 0.25f

            if (looksSustainedSong) {
                val startMs = (i * frameDurationMs).toLong()
                // Ignore trivial openings shorter than 4s — no skip needed
                if (startMs < MIN_INTRO_TRIGGER_MS) {
                    return IntroAnalysisResult(0L, 0.9f, "audio_analysis")
                }
                val confidence = (0.5f + 0.3f * stability + 0.2f * strongDensity).coerceIn(0f, 1f)
                return IntroAnalysisResult(startMs, confidence, "audio_analysis")
            }
        }

        return IntroAnalysisResult(0L, 0f, "fallback")
    }

    /**
     * Runs non-blocking intro analysis for a local audio track.
     * Safe to invoke from a background coroutine; never throws.
     */
    suspend fun analyzeTrack(context: Context, track: MediaItem): IntroAnalysisResult =
        withContext(Dispatchers.IO) {
            if (track.duration in 1L..24L) {
                return@withContext IntroAnalysisResult(0L, 1f, "fallback")
            }
            val uri = runCatching { Uri.parse(track.uri) }.getOrNull()
                ?: return@withContext IntroAnalysisResult(0L, 0f, "fallback")

            // 1. Try embedded timestamped lyrics first
            val lyricStart = tryExtractEmbeddedLyricStartMs(context, uri)
            if (lyricStart != null) {
                return@withContext IntroAnalysisResult(lyricStart, 0.95f, "lyrics")
            }

            // 2. Decode opening PCM audio frames via MediaExtractor + MediaCodec
            tryAnalyzeAudioOpening(context, uri)
        }

    private fun tryExtractEmbeddedLyricStartMs(context: Context, uri: Uri): Long? {
        return try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val lyricsKey = 1000 // METADATA_KEY_LYRICS not publicly constant on all SDKs; skip safely
                val titleMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val parsed = if (titleMeta != null && titleMeta.contains('[')) {
                    parseFirstLyricTimestampMs(titleMeta)
                } else null
                if (parsed != null) return parsed
                // Scan a small bounded prefix/suffix for ID3 USLT/LRC markers if file stream is seekable
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val headerBytes = ByteArray(128 * 1024)
                    val read = input.read(headerBytes)
                    if (read > 0) {
                        val latin = String(headerBytes, 0, read, Charsets.ISO_8859_1)
                        val lrcIdx = latin.indexOf("[00:")
                        if (lrcIdx >= 0) {
                            val snippet = latin.substring(lrcIdx, (lrcIdx + 2048).coerceAtMost(latin.length))
                            return parseFirstLyricTimestampMs(snippet)
                        }
                    }
                }
                null
            } finally {
                runCatching { retriever.release() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun tryAnalyzeAudioOpening(context: Context, uri: Uri): IntroAnalysisResult {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var selectedFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    selectedFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || selectedFormat == null) {
                return IntroAnalysisResult(0L, 0f, "fallback")
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = selectedFormat.getString(MediaFormat.KEY_MIME) ?: return IntroAnalysisResult(0L, 0f, "fallback")
            val sampleRate = if (selectedFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                selectedFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            } else 44_100
            val channels = if (selectedFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                selectedFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(selectedFormat, null, null, 0)
            codec.start()

            val maxFrames = (MAX_ANALYSIS_WINDOW_MS / FRAME_MS).toInt()
            val samplesPerFrame = (sampleRate * FRAME_MS) / 1000
            val frameRms = ArrayList<Float>(maxFrames)
            val frameZcr = ArrayList<Float>(maxFrames)

            var accumSq = 0.0
            var accumSamples = 0
            var accumZeroCrossings = 0
            var prevSample = 0f

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val maxTimeUs = MAX_ANALYSIS_WINDOW_MS * 1000L

            while (!outputDone && frameRms.size < maxFrames) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (size < 0 || sampleTimeUs > maxTimeUs) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                if (outIdx >= 0) {
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size >= 2) {
                        outBuf.order(ByteOrder.LITTLE_ENDIAN)
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        val shortBuf = outBuf.asShortBuffer()
                        var idx = 0
                        while (idx < shortBuf.remaining() && frameRms.size < maxFrames) {
                            // Downmix frame sample across channels
                            var mono = 0f
                            var ch = 0
                            while (ch < channels && idx + ch < shortBuf.remaining()) {
                                mono += shortBuf.get(idx + ch) / 32768f
                                ch++
                            }
                            if (ch > 0) mono /= ch
                            idx += channels

                            accumSq += (mono * mono).toDouble()
                            if ((prevSample >= 0f && mono < 0f) || (prevSample < 0f && mono >= 0f)) {
                                accumZeroCrossings++
                            }
                            prevSample = mono
                            accumSamples++

                            if (accumSamples >= samplesPerFrame) {
                                val rms = sqrt(accumSq / accumSamples).toFloat()
                                val zcr = accumZeroCrossings.toFloat() / accumSamples
                                frameRms.add(rms)
                                frameZcr.add(zcr)
                                accumSq = 0.0
                                accumSamples = 0
                                accumZeroCrossings = 0
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
                    break
                }
            }

            if (frameRms.isEmpty()) {
                return IntroAnalysisResult(0L, 0f, "fallback")
            }
            return detectVocalStartFromFrames(
                frameRms = frameRms.toFloatArray(),
                frameZcr = frameZcr.toFloatArray(),
                frameDurationMs = FRAME_MS
            )
        } catch (e: Exception) {
            Log.d("SmartIntroSkip", "Audio analysis fallback for ${uri.lastPathSegment}: ${e.message}")
            return IntroAnalysisResult(0L, 0f, "fallback")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun formatMsShort(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
