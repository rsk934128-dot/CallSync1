package com.example.recording

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale

data class AudioWebCompatResult(
  val file: File,
  val extension: String,
  val mimeType: String,
  val transcodedForWeb: Boolean,
)

/**
 * Ensures imported device recordings (which OEM dialers/recorders sometimes save as .amr, .awb, or
 * .3gp) are converted to browser-playable AAC (.m4a / audio/mp4) so HTML5 <audio> on the Website
 * Vault plays every file cleanly on Chrome, Edge, Android, and Safari.
 */
object AudioWebCompatConverter {
  private const val TAG = "AudioWebCompat"
  private const val CODEC_TIMEOUT_US = 10_000L
  private const val MAX_TRANSCODE_WALL_MS = 45_000L

  fun resolveWebMimeType(extension: String, rawMime: String): String {
    val ext = extension.trim().lowercase(Locale.US)
    return when (ext) {
      "mp3" -> "audio/mpeg"
      "m4a", "mp4" -> "audio/mp4"
      "aac" -> "audio/aac"
      "wav" -> "audio/wav"
      "ogg", "opus" -> "audio/ogg"
      "flac" -> "audio/flac"
      "amr" -> "audio/amr"
      "awb" -> "audio/amr-wb"
      "3gp", "3ga" -> "audio/3gpp"
      else -> rawMime.trim().takeIf { it.startsWith("audio/") } ?: "audio/mp4"
    }
  }

  fun needsBrowserTranscode(extension: String, rawMime: String): Boolean {
    val ext = extension.trim().lowercase(Locale.US)
    val mime = rawMime.trim().lowercase(Locale.US)
    return ext in setOf("amr", "awb", "3gp", "3ga", "qcp") ||
      mime.contains("amr") ||
      mime.contains("3gpp")
  }

  fun ensureBrowserPlayableFile(
    sourceFile: File,
    originalExtension: String,
    rawMime: String,
    transcodedOutputFile: File,
  ): AudioWebCompatResult {
    val cleanExt = originalExtension.trim().lowercase(Locale.US).ifBlank { "m4a" }
    val baseMime = resolveWebMimeType(cleanExt, rawMime)

    if (!needsBrowserTranscode(cleanExt, rawMime)) {
      return AudioWebCompatResult(
        file = sourceFile,
        extension = cleanExt,
        mimeType = baseMime,
        transcodedForWeb = false,
      )
    }

    val converted = transcodeAudioToM4a(sourceFile, transcodedOutputFile)
    if (converted && transcodedOutputFile.exists() && transcodedOutputFile.length() > 1024L) {
      sourceFile.delete()
      return AudioWebCompatResult(
        file = transcodedOutputFile,
        extension = "m4a",
        mimeType = "audio/mp4",
        transcodedForWeb = true,
      )
    }

    if (transcodedOutputFile.exists()) {
      transcodedOutputFile.delete()
    }
    return AudioWebCompatResult(
      file = sourceFile,
      extension = cleanExt,
      mimeType = baseMime,
      transcodedForWeb = false,
    )
  }

  private fun transcodeAudioToM4a(inputFile: File, outputFile: File): Boolean {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    var encoder: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false

    return try {
      extractor.setDataSource(inputFile.absolutePath)
      var audioTrackIndex = -1
      var inputFormat: MediaFormat? = null
      for (i in 0 until extractor.trackCount) {
        val fmt = extractor.getTrackFormat(i)
        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
        if (mime.startsWith("audio/")) {
          audioTrackIndex = i
          inputFormat = fmt
          break
        }
      }
      if (audioTrackIndex < 0 || inputFormat == null) return false

      extractor.selectTrack(audioTrackIndex)
      val inputMime = inputFormat.getString(MediaFormat.KEY_MIME).orEmpty()
      if (inputMime.isBlank()) return false

      val rawSampleRate =
        if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
          inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else {
          16_000
        }
      val rawChannels =
        if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
          inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } else {
          1
        }
      val channelCount = rawChannels.coerceIn(1, 2)
      val sampleRate = rawSampleRate.coerceIn(8_000, 48_000)
      val targetBitRate =
        when {
          channelCount > 1 -> 48_000
          sampleRate <= 16_000 -> 24_000
          else -> 32_000
        }

      decoder = MediaCodec.createDecoderByType(inputMime)
      decoder.configure(inputFormat, null, null, 0)
      decoder.start()

      val encodeFormat =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
          setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
          setInteger(MediaFormat.KEY_BIT_RATE, targetBitRate)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65_536)
          if (channelCount == 1) {
            setInteger(MediaFormat.KEY_CHANNEL_MASK, AudioFormat.CHANNEL_IN_MONO)
          }
        }

      encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
      encoder.configure(encodeFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()

      outputFile.parentFile?.mkdirs()
      if (outputFile.exists()) outputFile.delete()
      muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

      val decInfo = MediaCodec.BufferInfo()
      val encInfo = MediaCodec.BufferInfo()
      var extractorDone = false
      var decoderDone = false
      var encoderInputDone = false
      var encoderDone = false
      var muxAudioTrack = -1
      var lastEncoderPtsUs = 0L

      val pcmQueue = ArrayDeque<Pair<ByteArray, Long>>()
      var queuedBytes = 0
      val startMs = System.currentTimeMillis()

      while (!encoderDone) {
        if (System.currentTimeMillis() - startMs > MAX_TRANSCODE_WALL_MS) {
          Log.w(TAG, "Audio transcode timed out for ${inputFile.name}")
          return false
        }

        // Feed extractor -> decoder
        if (!extractorDone) {
          val inIdx = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
          if (inIdx >= 0) {
            val inBuf = decoder.getInputBuffer(inIdx)
            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
            if (sampleSize < 0) {
              decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              extractorDone = true
            } else {
              val pts = extractor.sampleTime.coerceAtLeast(0L)
              decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
              extractor.advance()
            }
          }
        }

        // Drain decoder -> pcmQueue
        if (!decoderDone) {
          val outIdx = decoder.dequeueOutputBuffer(decInfo, CODEC_TIMEOUT_US)
          if (outIdx >= 0) {
            val outBuf = decoder.getOutputBuffer(outIdx)
            if (outBuf != null && decInfo.size > 0 &&
              (decInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
            ) {
              outBuf.position(decInfo.offset)
              outBuf.limit(decInfo.offset + decInfo.size)
              val pcmBytes = ByteArray(decInfo.size)
              outBuf.get(pcmBytes)
              pcmQueue.addLast(pcmBytes to decInfo.presentationTimeUs.coerceAtLeast(0L))
              queuedBytes += pcmBytes.size
            }
            decoder.releaseOutputBuffer(outIdx, false)
            if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              decoderDone = true
            }
          }
        }

        // Feed pcmQueue -> encoder
        while (!encoderInputDone && (pcmQueue.isNotEmpty() || decoderDone)) {
          val encInIdx = encoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
          if (encInIdx < 0) break
          val encBuf = encoder.getInputBuffer(encInIdx) ?: break
          encBuf.clear()

          if (pcmQueue.isNotEmpty()) {
            val (pcm, pts) = pcmQueue.first()
            if (pcm.size <= encBuf.remaining()) {
              pcmQueue.removeFirst()
              queuedBytes -= pcm.size
              encBuf.put(pcm)
              encoder.queueInputBuffer(encInIdx, 0, pcm.size, pts, 0)
            } else {
              val chunkLen = encBuf.remaining()
              encBuf.put(pcm, 0, chunkLen)
              val remainder = pcm.copyOfRange(chunkLen, pcm.size)
              pcmQueue.removeFirst()
              pcmQueue.addFirst(remainder to pts)
              queuedBytes -= chunkLen
              encoder.queueInputBuffer(encInIdx, 0, chunkLen, pts, 0)
            }
          } else if (decoderDone && queuedBytes <= 0) {
            encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            encoderInputDone = true
          }
        }

        // Drain encoder -> muxer
        while (true) {
          val encOutIdx = encoder.dequeueOutputBuffer(encInfo, CODEC_TIMEOUT_US)
          if (encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            if (!muxerStarted) {
              muxAudioTrack = muxer.addTrack(encoder.outputFormat)
              muxer.start()
              muxerStarted = true
            }
          } else if (encOutIdx >= 0) {
            val encodedBuf: ByteBuffer? = encoder.getOutputBuffer(encOutIdx)
            val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
            if (encodedBuf != null && !isConfig && encInfo.size > 0 && muxerStarted && muxAudioTrack >= 0) {
              encodedBuf.position(encInfo.offset)
              encodedBuf.limit(encInfo.offset + encInfo.size)
              if (encInfo.presentationTimeUs < lastEncoderPtsUs) {
                encInfo.presentationTimeUs = lastEncoderPtsUs
              }
              lastEncoderPtsUs = encInfo.presentationTimeUs
              muxer.writeSampleData(muxAudioTrack, encodedBuf, encInfo)
            }
            encoder.releaseOutputBuffer(encOutIdx, false)
            if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              encoderDone = true
              break
            }
          } else {
            break
          }
        }
      }

      muxerStarted
    } catch (e: Exception) {
      Log.w(TAG, "Audio transcode fallback for ${inputFile.name}: ${e.message}")
      false
    } finally {
      try {
        extractor.release()
      } catch (_: Exception) {}
      try {
        decoder?.stop()
        decoder?.release()
      } catch (_: Exception) {}
      try {
        encoder?.stop()
        encoder?.release()
      } catch (_: Exception) {}
      try {
        if (muxerStarted) muxer?.stop()
        muxer?.release()
      } catch (_: Exception) {}
    }
  }
}
