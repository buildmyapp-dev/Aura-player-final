package com.example.player

import android.content.Context
import android.content.SharedPreferences
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

data class IntroAnalysisResult(
    val detectedVocalStartMs: Long,
    val confidence: Float,
    val method: String // "lyrics", "audio_analysis", "fallback"
) {
    val isConfidentSkip: Boolean
        get() = detectedVocalStartMs >= SmartIntroSkipEngine.MIN_INTRO_TRIGGER_MS &&
            confidence >= SmartIntroSkipEngine.MIN_CONFIDENCE_TO_SKIP
}

data class SmartIntroCacheEntry(
    val fingerprint: String,
    val detectedVocalStartMs: Long,
    val confidence: Float,
    val method: String,
    val analyzedAtMs: Long
)

/**
 * Persistent lightweight cache storing Smart Intro analysis metadata (file fingerprint,
 * confidence, method, timestamp) alongside Room's `introDetectedStartMs` column without
 * requiring any destructive Room schema migration.
 */
class SmartIntroCacheStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(trackId: String): SmartIntroCacheEntry? {
        val raw = prefs.getString(trackId, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            SmartIntroCacheEntry(
                fingerprint = obj.optString("fp", ""),
                detectedVocalStartMs = obj.optLong("start", -1L),
                confidence = obj.optDouble("conf", 0.0).toFloat().coerceIn(0f, 1f),
                method = obj.optString("method", "fallback"),
                analyzedAtMs = obj.optLong("at", 0L)
            )
        }.getOrNull()
    }

    fun put(trackId: String, fingerprint: String, result: IntroAnalysisResult) {
        val json = JSONObject().apply {
            put("fp", fingerprint)
            put("start", result.detectedVocalStartMs)
            put("conf", result.confidence.toDouble())
            put("method", result.method)
            put("at", System.currentTimeMillis())
        }
        prefs.edit().putString(trackId, json.toString()).apply()
    }

    fun remove(trackId: String) {
        prefs.edit().remove(trackId).apply()
    }

    fun isFreshForTrack(track: MediaItem): Boolean {
        val entry = get(track.id) ?: return false
        val expectedFp = SmartIntroSkipEngine.fileFingerprint(track.size, track.duration)
        return entry.fingerprint == expectedFp && entry.detectedVocalStartMs >= 0L
    }

    companion object {
        private const val PREFS_NAME = "aura_smart_intro_cache"
    }
}

/**
 * Intelligent Smart Song Intro Skip analyzer.
 *
 * Strategy (100% offline, zero extra dependencies, non-blocking):
 *  1. Checks embedded lyrics timestamps (LRC `[mm:ss.xx]` markers inside ID3/metadata or USLT).
 *  2. Decodes up to the first 45 seconds of PCM audio using Android `MediaExtractor` + `MediaCodec`,
 *     computing 100ms frame RMS energy, pause density, zero-crossing rate, ZCR variance, RMS flux,
 *     and harmonic periodicity (normalized lag autocorrelation) to distinguish silence,
 *     announcements, and sparse spoken intros from sustained singing/melodic music.
 *  3. Applies a strict confidence safeguard ([MIN_CONFIDENCE_TO_SKIP]); low-confidence detections
 *     safely fall back to 0ms (normal playback from beginning).
 *  4. Calculates Playback Start = max(0, Detected Vocal Start - 3000ms) with no fixed skip length.
 *  5. Re-analyzes automatically whenever the audio file's fingerprint (size/duration) changes.
 */
object SmartIntroSkipEngine {
    const val DEFAULT_LEAD_IN_MS = 3_000L
    const val MAX_ANALYSIS_WINDOW_MS = 45_000L
    const val MIN_INTRO_TRIGGER_MS = 4_000L
    const val MIN_CONFIDENCE_TO_SKIP = 0.65f
    private const val FRAME_MS = 100
    private const val MIN_SONG_DURATION_FOR_SKIP_MS = 25_000L
    private const val MAX_ALLOWED_SKIP_RATIO = 0.45f
    private const val AUTOCORR_MAX_SAMPLES = 480

    /**
     * Deterministic lightweight fingerprint used to detect when an audio file was replaced
     * or edited on disk so Smart Intro analysis is automatically refreshed.
     */
    fun fileFingerprint(sizeBytes: Long, durationSec: Long): String {
        return "${sizeBytes.coerceAtLeast(0L)}:${durationSec.coerceAtLeast(0L)}"
    }

    /**
     * Returns true when a track should be analyzed (never analyzed yet, or file changed).
     */
    fun needsReanalysis(
        track: MediaItem,
        cachedFingerprint: String?
    ): Boolean {
        if (track.type != "audio") return false
        if (track.introSkipDisabled) return false
        if (track.introManualStartMs >= 0L) return false
        val expected = fileFingerprint(track.size, track.duration)
        if (track.introDetectedStartMs < 0L) return true
        return cachedFingerprint != null && cachedFingerprint != expected
    }

    /**
     * Authoritative Skip Intro priority resolver:
     *  1. Disabled for this song -> 0ms (always play full song).
     *  2. Permanent manual timestamp (`manualStartMs >= 0`) -> manualStartMs (when global auto is ON
     *     OR when [manualActiveWhenGlobalOff] is enabled). Never overwritten by automatic detection.
     *  3. Automatic detected timestamp -> max(0, detected - leadInMs) ONLY when global auto is ON,
     *     cached fingerprint is fresh, and confidence >= [MIN_CONFIDENCE_TO_SKIP].
     *  4. Safe fallback -> 0ms.
     */
    fun resolvePlaybackStartMs(
        detectedVocalStartMs: Long,
        manualStartMs: Long,
        disabledForSong: Boolean,
        durationMs: Long,
        globalAutoEnabled: Boolean,
        manualActiveWhenGlobalOff: Boolean = true,
        confidence: Float = 1.0f,
        isFresh: Boolean = true,
        leadInMs: Long = DEFAULT_LEAD_IN_MS
    ): Long {
        if (disabledForSong) return 0L
        val safeMax = if (durationMs > 0L) {
            (durationMs - 10_000L).coerceAtLeast(0L)
        } else {
            MAX_ANALYSIS_WINDOW_MS
        }

        if (manualStartMs >= 0L) {
            return if (globalAutoEnabled || manualActiveWhenGlobalOff) {
                manualStartMs.coerceIn(0L, safeMax)
            } else {
                0L
            }
        }

        if (!globalAutoEnabled || !isFresh) return 0L
        return computeEffectivePlaybackStartMs(
            detectedVocalStartMs = detectedVocalStartMs,
            manualStartMs = -1L,
            disabledForSong = false,
            durationMs = durationMs,
            leadInMs = leadInMs,
            confidence = confidence
        )
    }

    /**
     * Concise per-song skip mode badge label shown in menus and player badges.
     */
    fun skipModeLabel(
        track: MediaItem,
        globalAutoEnabled: Boolean,
        manualActiveWhenGlobalOff: Boolean = true
    ): String = when {
        track.introSkipDisabled -> "Off"
        track.introManualStartMs >= 0L -> if (globalAutoEnabled || manualActiveWhenGlobalOff) "Manual" else "Manual (Paused)"
        globalAutoEnabled && track.introDetectedStartMs >= MIN_INTRO_TRIGGER_MS -> "Automatic"
        else -> "Not configured"
    }

    /**
     * Human-readable detail line for the song dropdown menu ("Manual • 00:32", "Automatic • 00:15", etc.).
     */
    fun skipMenuDetailText(
        track: MediaItem,
        globalAutoEnabled: Boolean,
        manualActiveWhenGlobalOff: Boolean = true
    ): String = when {
        track.introSkipDisabled -> "Disabled (00:00)"
        track.introManualStartMs >= 0L -> {
            val state = if (globalAutoEnabled || manualActiveWhenGlobalOff) "Manual" else "Manual • Paused"
            "$state • ${formatMsShort(track.introManualStartMs)}"
        }
        globalAutoEnabled && track.introDetectedStartMs >= MIN_INTRO_TRIGGER_MS -> {
            val start = computeEffectivePlaybackStartMs(
                detectedVocalStartMs = track.introDetectedStartMs,
                manualStartMs = -1L,
                disabledForSong = false,
                durationMs = track.duration.coerceAtLeast(0L) * 1000L
            )
            "Automatic • ${formatMsShort(start)}"
        }
        else -> "Not configured"
    }

    /**
     * Pure deterministic calculation of the effective playback start position in milliseconds.
     * - Never returns a negative value.
     * - Respects per-song disable toggle and optional manual override.
     * - Subtracts [leadInMs] (3000ms by default) from the automatically detected vocal start.
     * - Falls back safely to 0ms when confidence is below [MIN_CONFIDENCE_TO_SKIP].
     */
    fun computeEffectivePlaybackStartMs(
        detectedVocalStartMs: Long,
        manualStartMs: Long,
        disabledForSong: Boolean,
        durationMs: Long,
        leadInMs: Long = DEFAULT_LEAD_IN_MS,
        confidence: Float = 1.0f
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

        if (confidence < MIN_CONFIDENCE_TO_SKIP) {
            return 0L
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
            if (lineText.isEmpty() || lineText.equals("intro", ignoreCase = true) ||
                lineText.equals("music", ignoreCase = true) || lineText.equals("instrumental", ignoreCase = true) ||
                lineText.startsWith("presented by", ignoreCase = true) ||
                lineText.startsWith("subscribe", ignoreCase = true)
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
     * Backwards-compatible energy + zero-crossing frame detector.
     * Pure JVM function for straightforward unit testing.
     */
    fun detectVocalStartFromFrames(
        frameRms: FloatArray,
        frameZcr: FloatArray,
        frameDurationMs: Int = FRAME_MS
    ): IntroAnalysisResult {
        return detectVocalStartFromRichFrames(
            frameRms = frameRms,
            frameZcr = frameZcr,
            framePeriodicity = null,
            frameDurationMs = frameDurationMs
        )
    }

    /**
     * Multi-feature acoustic detector combining:
     *  - RMS energy & pause/active density (filters silence & spaced announcements)
     *  - Zero-crossing rate & ZCR variance (filters erratic unvoiced speech/plosives)
     *  - Harmonic periodicity / tonal stability (distinguishes singing & melody from speech/noise)
     *  - Strict confidence threshold ([MIN_CONFIDENCE_TO_SKIP]) to protect real song openings
     *
     * Pure JVM function for thorough offline unit testing.
     */
    fun detectVocalStartFromRichFrames(
        frameRms: FloatArray,
        frameZcr: FloatArray,
        framePeriodicity: FloatArray?,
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
        val hasPeriodicity = framePeriodicity != null && framePeriodicity.size >= frameRms.size

        for (i in 0..(frameRms.size - sustainedWindowFrames)) {
            var activeCount = 0
            var strongCount = 0
            var rmsSum = 0f
            var zcrSum = 0f
            var periodSum = 0f
            var fluxSum = 0f
            var lowDipCount = 0

            for (j in 0 until sustainedWindowFrames) {
                val idx = i + j
                val r = frameRms[idx]
                val z = if (idx < frameZcr.size) frameZcr[idx] else 0.1f
                if (r >= silenceThreshold) activeCount++ else lowDipCount++
                if (r >= vocalSustainedThreshold) strongCount++
                rmsSum += r
                zcrSum += z
                if (hasPeriodicity) {
                    periodSum += framePeriodicity!![idx].coerceIn(0f, 1f)
                }
                if (j > 0) {
                    fluxSum += abs(r - frameRms[idx - 1])
                }
            }

            val avgRms = rmsSum / sustainedWindowFrames
            val avgZcr = zcrSum / sustainedWindowFrames
            val avgPeriodicity = if (hasPeriodicity) periodSum / sustainedWindowFrames else 0.5f
            val avgFlux = fluxSum / (sustainedWindowFrames - 1).coerceAtLeast(1)

            var rmsVarSum = 0f
            var zcrVarSum = 0f
            for (j in 0 until sustainedWindowFrames) {
                val idx = i + j
                val diffR = frameRms[idx] - avgRms
                rmsVarSum += diffR * diffR
                val z = if (idx < frameZcr.size) frameZcr[idx] else 0.1f
                val diffZ = z - avgZcr
                zcrVarSum += diffZ * diffZ
            }

            val stdDevR = sqrt((rmsVarSum / sustainedWindowFrames).toDouble()).toFloat()
            val stdDevZ = sqrt((zcrVarSum / sustainedWindowFrames).toDouble()).toFloat()
            val stability = if (avgRms > 0.001f) {
                1f - (stdDevR / (avgRms * 1.6f)).coerceIn(0f, 1f)
            } else 0f
            val zcrStability = 1f - (stdDevZ / 0.18f).coerceIn(0f, 1f)
            val normalizedFlux = if (avgRms > 0.001f) (avgFlux / avgRms).coerceIn(0f, 2f) else 2f
            val fluxSmoothness = (1f - normalizedFlux * 0.45f).coerceIn(0f, 1f)
            val density = activeCount.toFloat() / sustainedWindowFrames
            val strongDensity = strongCount.toFloat() / sustainedWindowFrames

            // Reject choppy speech/announcements: too many silence dips, noisy high ZCR variance,
            // or weak tonal periodicity when real PCM periodicity was measured.
            val looksTonalEnough = !hasPeriodicity || avgPeriodicity >= 0.30f
            val looksSustainedSong = density >= 0.85f &&
                lowDipCount <= 2 &&
                strongDensity >= 0.65f &&
                avgZcr in 0.02f..0.48f &&
                stability >= 0.25f &&
                zcrStability >= 0.22f &&
                looksTonalEnough

            if (looksSustainedSong) {
                val startMs = (i * frameDurationMs).toLong()
                // Ignore trivial openings shorter than 4s — no skip needed
                if (startMs < MIN_INTRO_TRIGGER_MS) {
                    return IntroAnalysisResult(0L, 0.92f, "audio_analysis")
                }

                val confidence = if (hasPeriodicity) {
                    (0.32f * stability +
                        0.26f * avgPeriodicity +
                        0.22f * strongDensity +
                        0.10f * zcrStability +
                        0.10f * fluxSmoothness).coerceIn(0f, 1f)
                } else {
                    (0.45f * stability +
                        0.30f * strongDensity +
                        0.15f * zcrStability +
                        0.10f * fluxSmoothness).coerceIn(0f, 1f)
                }

                return if (confidence >= MIN_CONFIDENCE_TO_SKIP) {
                    IntroAnalysisResult(startMs, confidence, "audio_analysis")
                } else {
                    // Low confidence safeguard: play safely from 00:00 instead of risking cutting music
                    IntroAnalysisResult(0L, confidence, "fallback")
                }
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
                val titleMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val parsed = if (titleMeta != null && titleMeta.contains('[')) {
                    parseFirstLyricTimestampMs(titleMeta)
                } else null
                if (parsed != null) return parsed

                // Scan bounded prefix for ID3 USLT/LRC markers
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

    /**
     * Lightweight normalized autocorrelation peak estimator on a downsampled mono frame.
     * Harmonic singing & melodic instruments yield high periodicity (0.45..0.95), whereas
     * noise, unvoiced consonants, and erratic speech yield lower values (0.05..0.35).
     */
    private fun estimateHarmonicPeriodicity(samples: FloatArray, count: Int, effectiveSampleRate: Int): Float {
        if (count < 80) return 0f
        var energy = 0.0
        for (i in 0 until count) {
            energy += (samples[i] * samples[i]).toDouble()
        }
        if (energy < 1e-4) return 0f

        // Human voice & musical fundamentals roughly 75 Hz – 650 Hz
        val minLag = (effectiveSampleRate / 650).coerceAtLeast(4)
        val maxLag = (effectiveSampleRate / 75).coerceAtMost(count / 2)
        if (maxLag <= minLag) return 0f

        var bestCorr = 0.0
        var lag = minLag
        while (lag <= maxLag) {
            var num = 0.0
            var denA = 0.0
            var denB = 0.0
            val upper = count - lag
            var n = 0
            while (n < upper) {
                val a = samples[n].toDouble()
                val b = samples[n + lag].toDouble()
                num += a * b
                denA += a * a
                denB += b * b
                n += 2 // stride-2 for fast mobile CPU performance
            }
            val denom = sqrt(denA * denB)
            if (denom > 1e-6) {
                val corr = num / denom
                if (corr > bestCorr) bestCorr = corr
            }
            lag += 2
        }
        return bestCorr.toFloat().coerceIn(0f, 1f)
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
            val decimation = (samplesPerFrame / AUTOCORR_MAX_SAMPLES).coerceAtLeast(1)
            val effectiveRate = (sampleRate / decimation).coerceAtLeast(1_000)
            val periodBuffer = FloatArray((samplesPerFrame / decimation) + 4)

            val frameRms = ArrayList<Float>(maxFrames)
            val frameZcr = ArrayList<Float>(maxFrames)
            val framePeriodicity = ArrayList<Float>(maxFrames)

            var accumSq = 0.0
            var accumSamples = 0
            var accumZeroCrossings = 0
            var periodCount = 0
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
                            if (accumSamples % decimation == 0 && periodCount < periodBuffer.size) {
                                periodBuffer[periodCount++] = mono
                            }
                            prevSample = mono
                            accumSamples++

                            if (accumSamples >= samplesPerFrame) {
                                val rms = sqrt(accumSq / accumSamples).toFloat()
                                val zcr = accumZeroCrossings.toFloat() / accumSamples
                                val periodicity = estimateHarmonicPeriodicity(periodBuffer, periodCount, effectiveRate)
                                frameRms.add(rms)
                                frameZcr.add(zcr)
                                framePeriodicity.add(periodicity)
                                accumSq = 0.0
                                accumSamples = 0
                                accumZeroCrossings = 0
                                periodCount = 0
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
            return detectVocalStartFromRichFrames(
                frameRms = frameRms.toFloatArray(),
                frameZcr = frameZcr.toFloatArray(),
                framePeriodicity = framePeriodicity.toFloatArray(),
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
