package com.example.recording

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.LruCache
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class WaveformData(
  val amplitudes: List<Float>,
  val isDecodedFromAudio: Boolean,
)

/**
 * Extracts a normalized PCM amplitude envelope directly from a local recorded audio file using
 * Android's built-in MediaExtractor + MediaCodec. Results are cached in memory per file version.
 */
object AudioWaveformExtractor {
  const val DEFAULT_BAR_COUNT = 56
  private const val MAX_SEQUENTIAL_DURATION_US = 180L * 1_000_000L // 3 minutes
  private const val CODEC_TIMEOUT_US = 8_000L
  private const val MIN_BAR_AMPLITUDE = 0.10f
  private const val MAX_BAR_AMPLITUDE = 1.0f

  private val cache = LruCache<String, WaveformData>(32)

  private fun cacheKey(recordingId: String, file: File, barCount: Int): String =
    "$recordingId|${file.absolutePath}|${file.length()}|${file.lastModified()}|$barCount"

  suspend fun extract(
    recordingId: String,
    file: File,
    barCount: Int = DEFAULT_BAR_COUNT,
  ): WaveformData =
    withContext(Dispatchers.IO) {
      val safeBars = barCount.coerceIn(16, 128)
      if (!file.exists() || file.length() <= 0L) {
        return@withContext WaveformData(
          amplitudes = buildDeterministicFallback(recordingId, 0L, safeBars),
          isDecodedFromAudio = false,
        )
      }

      val key = cacheKey(recordingId, file, safeBars)
      synchronized(cache) { cache.get(key) }?.let { return@withContext it }

      val decoded =
        try {
          decodePeaksFromFile(file, safeBars)
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          null
        }

      val result =
        if (decoded != null && decoded.isNotEmpty()) {
          WaveformData(amplitudes = decoded, isDecodedFromAudio = true)
        } else {
          WaveformData(
            amplitudes = buildDeterministicFallback(recordingId, file.length(), safeBars),
            isDecodedFromAudio = false,
          )
        }

      synchronized(cache) { cache.put(key, result) }
      result
    }

  private suspend fun decodePeaksFromFile(file: File, barCount: Int): List<Float>? {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
      extractor.setDataSource(file.absolutePath)
      val audioTrackIndex = findAudioTrackIndex(extractor)
      if (audioTrackIndex < 0) return null

      extractor.selectTrack(audioTrackIndex)
      val format = extractor.getTrackFormat(audioTrackIndex)
      val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
      val durationUs =
        if (format.containsKey(MediaFormat.KEY_DURATION)) {
          format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
        } else {
          0L
        }
      val channelCount =
        if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
          format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        } else {
          1
        }

      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(format, null, null, 0)
      codec.start()

      val rawBuckets =
        if (durationUs > MAX_SEQUENTIAL_DURATION_US) {
          decodeSampledWindows(extractor, codec, durationUs, barCount, channelCount)
        } else {
          decodeSequential(extractor, codec, durationUs, barCount, channelCount)
        }

      return normalizeBuckets(rawBuckets, barCount)
    } finally {
      try {
        codec?.stop()
      } catch (_: Exception) {}
      try {
        codec?.release()
      } catch (_: Exception) {}
      try {
        extractor.release()
      } catch (_: Exception) {}
    }
  }

  private fun findAudioTrackIndex(extractor: MediaExtractor): Int {
    for (i in 0 until extractor.trackCount) {
      val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
      if (mime.startsWith("audio/")) return i
    }
    return -1
  }

  private suspend fun decodeSequential(
    extractor: MediaExtractor,
    codec: MediaCodec,
    durationUs: Long,
    barCount: Int,
    channelCount: Int,
  ): FloatArray {
    val sums = DoubleArray(barCount)
    val counts = IntArray(barCount)
    val bufferInfo = MediaCodec.BufferInfo()
    var inputDone = false
    var outputDone = false
    var maxSeenUs = 0L

    // Also maintain a rolling fallback list in case duration metadata is missing (0).
    val fallbackSamples = if (durationUs <= 0L) ArrayList<Float>(1024) else null

    while (!outputDone) {
      kotlinx.coroutines.currentCoroutineContext().ensureActive()

      if (!inputDone) {
        val inIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
        if (inIndex >= 0) {
          val inBuffer = codec.getInputBuffer(inIndex)
          if (inBuffer != null) {
            inBuffer.clear()
            val sampleSize = extractor.readSampleData(inBuffer, 0)
            if (sampleSize < 0) {
              codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              inputDone = true
            } else {
              val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
              maxSeenUs = max(maxSeenUs, ptsUs)
              codec.queueInputBuffer(inIndex, 0, sampleSize, ptsUs, 0)
              extractor.advance()
            }
          }
        }
      }

      val outIndex = codec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
      if (outIndex >= 0) {
        val outBuffer = codec.getOutputBuffer(outIndex)
        if (outBuffer != null && bufferInfo.size > 0) {
          val rms = computeChunkRms(outBuffer, bufferInfo.offset, bufferInfo.size, channelCount)
          if (durationUs > 0L) {
            val bucketIdx =
              ((bufferInfo.presentationTimeUs.toDouble() / durationUs.toDouble()) * barCount)
                .toInt()
                .coerceIn(0, barCount - 1)
            sums[bucketIdx] += rms.toDouble()
            counts[bucketIdx] += 1
          } else {
            fallbackSamples?.add(rms)
          }
        }
        codec.releaseOutputBuffer(outIndex, false)
        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
          outputDone = true
        }
      } else if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone) {
        // Avoid spinning forever on decoders that omit EOS flag.
        if (bufferInfo.size == 0 && extractor.sampleTime < 0L) break
      }
    }

    val result = FloatArray(barCount)
    if (durationUs > 0L) {
      for (i in 0 until barCount) {
        result[i] = if (counts[i] > 0) (sums[i] / counts[i]).toFloat() else 0f
      }
    } else if (!fallbackSamples.isNullOrEmpty()) {
      val n = fallbackSamples.size
      for (i in 0 until barCount) {
        val start = (i * n) / barCount
        val end = (((i + 1) * n) / barCount).coerceAtLeast(start + 1).coerceAtMost(n)
        var sum = 0f
        var cnt = 0
        for (j in start until end) {
          sum += fallbackSamples[j]
          cnt += 1
        }
        result[i] = if (cnt > 0) sum / cnt else 0f
      }
    }
    return result
  }

  private suspend fun decodeSampledWindows(
    extractor: MediaExtractor,
    codec: MediaCodec,
    durationUs: Long,
    barCount: Int,
    channelCount: Int,
  ): FloatArray {
    val result = FloatArray(barCount)
    val bufferInfo = MediaCodec.BufferInfo()
    val maxFramesPerBucket = 4

    for (i in 0 until barCount) {
      kotlinx.coroutines.currentCoroutineContext().ensureActive()
      val targetUs = ((i + 0.5) / barCount.toDouble() * durationUs.toDouble()).toLong()
      try {
        codec.flush()
      } catch (_: Exception) {}
      extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

      var framesQueued = 0
      var framesDecoded = 0
      var attempts = 0
      var sum = 0.0

      while (framesDecoded < maxFramesPerBucket && attempts < 16) {
        attempts += 1
        if (framesQueued < maxFramesPerBucket) {
          val inIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
          if (inIndex >= 0) {
            val inBuffer = codec.getInputBuffer(inIndex)
            if (inBuffer != null) {
              inBuffer.clear()
              val sampleSize = extractor.readSampleData(inBuffer, 0)
              if (sampleSize >= 0) {
                val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                codec.queueInputBuffer(inIndex, 0, sampleSize, ptsUs, 0)
                extractor.advance()
                framesQueued += 1
              } else {
                framesQueued = maxFramesPerBucket
              }
            }
          }
        }

        val outIndex = codec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
        if (outIndex >= 0) {
          val outBuffer = codec.getOutputBuffer(outIndex)
          if (outBuffer != null && bufferInfo.size > 0) {
            sum += computeChunkRms(outBuffer, bufferInfo.offset, bufferInfo.size, channelCount)
            framesDecoded += 1
          }
          codec.releaseOutputBuffer(outIndex, false)
        }
      }

      result[i] = if (framesDecoded > 0) (sum / framesDecoded).toFloat() else 0f
    }

    return result
  }

  private fun computeChunkRms(
    buffer: java.nio.ByteBuffer,
    offset: Int,
    size: Int,
    channelCount: Int,
  ): Float {
    val safeSize = size.coerceAtMost(buffer.limit() - offset)
    if (safeSize < 2) return 0f
    val duplicate = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    duplicate.position(offset)
    val shortCount = safeSize / 2
    val step = channelCount.coerceAtLeast(1) * 4 // subsample lightly for speed
    var sumSquares = 0.0
    var sampled = 0
    var idx = 0
    while (idx < shortCount) {
      val sample = duplicate.getShort(offset + idx * 2).toDouble() / 32768.0
      sumSquares += sample * sample
      sampled += 1
      idx += step
    }
    return if (sampled > 0) sqrt(sumSquares / sampled).toFloat() else 0f
  }

  private fun normalizeBuckets(raw: FloatArray, barCount: Int): List<Float>? {
    if (raw.isEmpty()) return null
    val nonZero = raw.filter { it > 0.0005f }.sorted()
    if (nonZero.isEmpty()) return null

    // Use 95th percentile as reference ceiling so single loud pops don't flatten speech.
    val p95Index = ((nonZero.size - 1) * 0.95f).toInt().coerceIn(0, nonZero.lastIndex)
    val ceiling = max(nonZero[p95Index], 0.01f)

    // Light neighbor interpolation so sparse buckets never show abrupt dead gaps.
    val filled = FloatArray(barCount)
    for (i in 0 until barCount) {
      val value = raw.getOrElse(i) { 0f }
      filled[i] =
        if (value > 0f) value
        else {
          val prev = if (i > 0) raw[i - 1] else 0f
          val next = if (i < barCount - 1) raw[i + 1] else 0f
          (prev + next) * 0.35f
        }
    }

    return filled.map { v ->
      val ratio = (v / ceiling).coerceIn(0f, 1f)
      // Gentle perceptual curve so quiet speech remains visually legible.
      val shaped = sqrt(ratio)
      (MIN_BAR_AMPLITUDE + shaped * (MAX_BAR_AMPLITUDE - MIN_BAR_AMPLITUDE))
        .coerceIn(MIN_BAR_AMPLITUDE, MAX_BAR_AMPLITUDE)
    }
  }

  private fun buildDeterministicFallback(
    recordingId: String,
    fileLength: Long,
    barCount: Int,
  ): List<Float> {
    val seed = abs(recordingId.hashCode() * 31 + (fileLength and 0xFFFF).toInt())
    return List(barCount) { idx ->
      val t = idx.toDouble()
      val wave1 = abs(sin((t + seed) * 0.42))
      val wave2 = abs(sin((t * 0.19) + (seed * 0.07)))
      val envelope = 0.45 + 0.55 * sin((idx.toDouble() / (barCount - 1).coerceAtLeast(1)) * Math.PI)
      val raw = (wave1 * 0.55 + wave2 * 0.45) * envelope
      (MIN_BAR_AMPLITUDE + raw.toFloat() * 0.72f).coerceIn(MIN_BAR_AMPLITUDE, 0.92f)
    }
  }
}
