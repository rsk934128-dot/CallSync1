package com.example.recording

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.tanh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared recording engine that captures call audio via AudioRecord + Adaptive Voice AGC +
 * AAC MediaCodec/MediaMuxer (with automatic MediaRecorder fallback), holds a partial WakeLock
 * while active, probes non-silenced AudioSources across delayed OS muting windows, enforces
 * Speaker Assist across Telecom route resets, and persists reliably on a detached IO scope.
 */
class CallRecordingEngine(
  rawContext: Context,
  private val onSessionFinished: () -> Unit = {},
) {
  private val context = rawContext.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val prefsStore by lazy { LocalPrefsStore(context) }
  private val callbackExecutor = Executors.newSingleThreadExecutor()

  private var prepJob: Job? = null
  private var captureJob: Job? = null
  private var speakerReinforceJob: Job? = null
  private var mediaRecorder: MediaRecorder? = null
  private var activeWakeLock: PowerManager.WakeLock? = null

  private val sessionCounter = AtomicLong(0L)
  private val persistingSessionToken = AtomicLong(-1L)

  @Volatile private var destroyRequested: Boolean = false
  @Volatile private var currentSessionToken: Long = 0L
  @Volatile private var keepCapturing: Boolean = false
  @Volatile private var sessionActive: Boolean = false
  @Volatile private var outputFile: File? = null
  @Volatile private var displayFileName: String = "call_recording.m4a"
  @Volatile private var startTimeMs: Long = 0L
  @Volatile private var activePhoneNumber: String = "ফোন কল"
  @Volatile private var activeContactName: String = ""
  @Volatile private var activeDirection: CallDirection = CallDirection.MANUAL
  @Volatile private var peakAmplitude: Int = 0
  @Volatile private var latestFrameAmplitude: Int = 0
  @Volatile private var audioSourceUsedLabel: String = "CAMCORDER"
  @Volatile private var anySourceSilencedByOs: Boolean = false
  @Volatile private var speakerEnabledByRecorder: Boolean = false
  @Volatile private var previousSpeakerState: Boolean = false

  val isActiveOrPending: Boolean
    get() = sessionActive

  fun startSession(
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ) {
    if (sessionActive) return

    val hasMic =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasMic) {
      RecorderStateHolder.onStopped("মাইক্রোফোন অনুমতি দেওয়া হয়নি")
      onSessionFinished()
      return
    }

    val token = sessionCounter.incrementAndGet()
    currentSessionToken = token
    sessionActive = true
    activePhoneNumber = phoneNumber
    activeContactName = contactName
    activeDirection = direction
    peakAmplitude = 0
    latestFrameAmplitude = 0
    anySourceSilencedByOs = false

    // Acquire WakeLock immediately so CPU doesn't sleep during call-connect delay or screen-off.
    acquireWakeLock()

    prepJob?.cancel()
    prepJob =
      scope.launch(Dispatchers.Main) {
        if (direction != CallDirection.MANUAL) {
          // Brief settle delay to let AudioManager switch mode without clipping the first greeting.
          delay(150L)
        }
        if (!sessionActive || currentSessionToken != token || !isActive) return@launch
        beginCapture(token, phoneNumber, contactName, direction)
      }
  }

  private fun acquireWakeLock() {
    try {
      val existing = activeWakeLock
      if (existing != null && existing.isHeld) return
      val pm = context.getSystemService(PowerManager::class.java) ?: return
      val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG).apply {
        setReferenceCounted(false)
        acquire(MAX_WAKELOCK_MS)
      }
      activeWakeLock = wl
    } catch (e: Exception) {
      Log.w(TAG, "Unable to acquire recording WakeLock: ${e.message}")
    }
  }

  private fun releaseWakeLockSafely(wl: PowerManager.WakeLock?) {
    if (wl == null) return
    try {
      if (wl.isHeld) wl.release()
    } catch (_: Exception) {}
  }

  private fun detachWakeLock(): PowerManager.WakeLock? {
    val wl = activeWakeLock
    activeWakeLock = null
    return wl
  }

  private fun beginCapture(
    token: Long,
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ) {
    val (file, publicName) = HiddenVaultStorage.createHiddenRecordingFile(context)
    outputFile = file
    displayFileName = publicName
    startTimeMs = System.currentTimeMillis()
    keepCapturing = true

    if (direction != CallDirection.MANUAL && prefsStore.autoSpeakerDuringCall) {
      applySpeakerAssistIfPossible(enable = true)
      // Re-apply after Telecom InCallUI finishes setting initial earpiece audio route
      speakerReinforceJob?.cancel()
      speakerReinforceJob =
        scope.launch(Dispatchers.Main) {
          delay(1_100L)
          if (sessionActive && keepCapturing && currentSessionToken == token && prefsStore.autoSpeakerDuringCall) {
            applySpeakerAssistIfPossible(enable = true)
          }
          delay(1_500L)
          if (sessionActive && keepCapturing && currentSessionToken == token && prefsStore.autoSpeakerDuringCall) {
            applySpeakerAssistIfPossible(enable = true)
          }
        }
    }

    RecorderStateHolder.onStarted(phoneNumber, contactName, direction)

    captureJob?.cancel()
    captureJob =
      scope.launch(Dispatchers.IO) {
        val pcmOk = runAudioRecordCaptureWithProbing(file, direction)
        if (!pcmOk && keepCapturing && sessionActive && currentSessionToken == token) {
          Log.w(TAG, "AudioRecord pipeline unavailable or silent; falling back to MediaRecorder")
          safeDelete(file)
          runMediaRecorderFallback(file, direction)
        }
      }
  }

  private fun buildCandidateSources(direction: CallDirection): List<Pair<String, Int>> =
    if (direction == CallDirection.MANUAL) {
      listOf(
        "MIC" to MediaRecorder.AudioSource.MIC,
        "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
        "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
      )
    } else {
      buildList {
        // CAMCORDER disables telephony AEC so loudspeaker voices are captured clearly
        add("CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER)
        add("VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION)
        add("MIC" to MediaRecorder.AudioSource.MIC)
        // OEM / Accessibility-enabled devices sometimes allow direct VOICE_CALL uplink+downlink
        add("VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          add("UNPROCESSED" to MediaRecorder.AudioSource.UNPROCESSED)
        }
        add("DEFAULT" to MediaRecorder.AudioSource.DEFAULT)
      }
    }

  private suspend fun runAudioRecordCaptureWithProbing(
    targetFile: File,
    direction: CallDirection,
  ): Boolean {
    val quality = prefsStore.audioQuality
    val sampleRate =
      if (direction == CallDirection.MANUAL) quality.sampleRate else 16_000
    val bitRate =
      if (direction == CallDirection.MANUAL) {
        quality.bitRate
      } else {
        if (quality == com.example.model.AudioQuality.HIGH) 32_000 else 24_000
      }

    val candidates = buildCandidateSources(direction)
    var anyCompletedEmpty = false
    for ((index, candidate) in candidates.withIndex()) {
      if (!keepCapturing) return true
      val (label, audioSource) = candidate
      val hasMoreCandidates = index < candidates.lastIndex

      safeDelete(targetFile)
      val outcome =
        recordWithAudioRecordAndAac(
          targetFile = targetFile,
          audioSource = audioSource,
          sourceLabel = label,
          sampleRate = sampleRate,
          bitRate = bitRate,
          abortIfSilencedEarly = hasMoreCandidates,
        )

      when (outcome) {
        CaptureAttemptOutcome.COMPLETED_WITH_AUDIO -> {
          audioSourceUsedLabel = label
          return true
        }
        CaptureAttemptOutcome.COMPLETED_EMPTY -> {
          audioSourceUsedLabel = label
          anyCompletedEmpty = true
          // If call is still active, try next audio source or fall through to MediaRecorder.
          if (keepCapturing && hasMoreCandidates) {
            Log.w(TAG, "Source $label finished empty while call active; trying next source")
            safeDelete(targetFile)
            continue
          }
          // Even on the final AudioRecord source, if call is still ongoing and empty, fall back to MediaRecorder.
          if (keepCapturing) {
            Log.w(TAG, "Final AudioRecord source $label returned empty while call active; trying MediaRecorder fallback")
            return false
          }
          return true
        }
        CaptureAttemptOutcome.SILENCED_SWAP_NEXT -> {
          Log.w(TAG, "Source $label silenced during call; swapping to next source")
          safeDelete(targetFile)
          continue
        }
        CaptureAttemptOutcome.INIT_FAILED -> {
          safeDelete(targetFile)
          continue
        }
      }
    }
    if (anyCompletedEmpty && !keepCapturing) return true
    return false
  }

  private enum class CaptureAttemptOutcome {
    COMPLETED_WITH_AUDIO,
    COMPLETED_EMPTY,
    SILENCED_SWAP_NEXT,
    INIT_FAILED,
  }

  @SuppressLint("MissingPermission")
  private suspend fun recordWithAudioRecordAndAac(
    targetFile: File,
    audioSource: Int,
    sourceLabel: String,
    sampleRate: Int,
    bitRate: Int,
    abortIfSilencedEarly: Boolean,
  ): CaptureAttemptOutcome {
    val minBufBytes =
      AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    if (minBufBytes <= 0) return CaptureAttemptOutcome.INIT_FAILED

    // Larger buffer reduces risk of AudioRecord overruns when CPU throttles or screen locks
    val bufferBytes = maxOf(minBufBytes * 4, 8192)
    val recorder =
      try {
        AudioRecord(
          audioSource,
          sampleRate,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          bufferBytes,
        )
      } catch (e: SecurityException) {
        Log.w(TAG, "SecurityException opening AudioRecord($sourceLabel): ${e.message}")
        return CaptureAttemptOutcome.INIT_FAILED
      } catch (e: Exception) {
        Log.w(TAG, "Failed creating AudioRecord($sourceLabel): ${e.message}")
        return CaptureAttemptOutcome.INIT_FAILED
      }

    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
      try {
        recorder.release()
      } catch (_: Exception) {}
      return CaptureAttemptOutcome.INIT_FAILED
    }

    val silencedByOs = AtomicBoolean(false)
    val recordingCallback =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        object : AudioManager.AudioRecordingCallback() {
          override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            if (configs != null) {
              val mySession = recorder.audioSessionId
              val silenced =
                configs.any { cfg ->
                  cfg.clientAudioSessionId == mySession && cfg.isClientSilenced
                }
              if (silenced) {
                anySourceSilencedByOs = true
                silencedByOs.set(true)
              }
            }
          }
        }
      } else {
        null
      }

    var encoder: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var muxerStarted = false
    var trackIndex = -1
    var swappedEarly = false
    var readErrorFailed = false
    var localPeak = 0

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && recordingCallback != null) {
        recorder.registerAudioRecordingCallback(callbackExecutor, recordingCallback)
      }

      val mediaFormat =
        MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
          setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
          setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
      encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
      encoder.configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      encoder.start()

      targetFile.parentFile?.mkdirs()
      muxer = MediaMuxer(targetFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

      recorder.startRecording()
      if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
        return CaptureAttemptOutcome.INIT_FAILED
      }
      audioSourceUsedLabel = sourceLabel

      val shortChunk = ShortArray(1024)
      val pcmBytes = ByteArray(shortChunk.size * 2)
      val bufferInfo = MediaCodec.BufferInfo()
      var totalSamples = 0L
      var agcGain = 1.6f
      val attemptStartMs = System.currentTimeMillis()
      var lastUiTickMs = 0L
      var zeroAudioFrames = 0
      var emptyReadCount = 0

      while (keepCapturing) {
        val samplesRead = recorder.read(shortChunk, 0, shortChunk.size)
        if (samplesRead < 0) {
          Log.w(TAG, "AudioRecord($sourceLabel).read error code=$samplesRead totalSamples=$totalSamples")
          if (totalSamples == 0L || localPeak == 0) {
            readErrorFailed = true
          }
          break
        }
        if (samplesRead == 0) {
          emptyReadCount += 1
          if (emptyReadCount > 80 && localPeak == 0 && abortIfSilencedEarly) {
            swappedEarly = true
            break
          }
          delay(10L)
          continue
        }
        emptyReadCount = 0

        // Measure raw peak & apply adaptive Voice AGC so speaker/remote speech is clear
        var frameRawPeak = 0
        for (i in 0 until samplesRead) {
          val v = abs(shortChunk[i].toInt())
          if (v > frameRawPeak) frameRawPeak = v
        }
        if (frameRawPeak > localPeak) localPeak = frameRawPeak
        if (localPeak > peakAmplitude) peakAmplitude = localPeak
        latestFrameAmplitude = frameRawPeak

        if (frameRawPeak == 0) zeroAudioFrames += 1 else zeroAudioFrames = 0

        val now = System.currentTimeMillis()
        if (now - lastUiTickMs >= 150L) {
          lastUiTickMs = now
          val elapsed = ((now - startTimeMs) / 1000L).coerceAtLeast(0L)
          val boostedNorm = ((frameRawPeak * agcGain) / 32767f).coerceIn(0.06f, 1f)
          RecorderStateHolder.onTick(elapsed, boostedNorm)
        }

        // Probe cancellation: detect both early and delayed OS silencing (up to 4.2s as MODE_IN_CALL settles).
        val elapsedAttempt = now - attemptStartMs
        if (abortIfSilencedEarly && elapsedAttempt in 350L..SILENCE_PROBE_WINDOW_MS) {
          val osMuted = silencedByOs.get() && (elapsedAttempt <= 1_600L || localPeak == 0)
          val deadZeroes = elapsedAttempt >= 1_100L && localPeak == 0 && zeroAudioFrames >= 25
          if (osMuted || deadZeroes) {
            swappedEarly = true
            break
          }
        }

        // Smooth Voice AGC + soft knee limiter
        val targetGain =
          if (frameRawPeak < 85) {
            0.9f
          } else {
            (22_000f / frameRawPeak.toFloat()).coerceIn(1.2f, 8.5f)
          }
        agcGain = (agcGain * 0.85f) + (targetGain * 0.15f)

        for (i in 0 until samplesRead) {
          val scaled = shortChunk[i].toFloat() * agcGain
          val limited =
            if (abs(scaled) > 26_000f) {
              (26_000f + 6_767f * tanh(((abs(scaled) - 26_000f) / 6_767f).toDouble()).toFloat()) *
                if (scaled < 0f) -1f else 1f
            } else {
              scaled
            }
          val outSample = limited.toInt().coerceIn(-32_768, 32_767).toShort()
          pcmBytes[i * 2] = (outSample.toInt() and 0xFF).toByte()
          pcmBytes[i * 2 + 1] = ((outSample.toInt() shr 8) and 0xFF).toByte()
        }

        val inputIdx = encoder.dequeueInputBuffer(10_000L)
        if (inputIdx >= 0) {
          val inBuf: ByteBuffer? = encoder.getInputBuffer(inputIdx)
          inBuf?.clear()
          val bytesLen = samplesRead * 2
          inBuf?.put(pcmBytes, 0, bytesLen)
          val ptsUs = (totalSamples * 1_000_000L) / sampleRate
          totalSamples += samplesRead
          encoder.queueInputBuffer(inputIdx, 0, bytesLen, ptsUs, 0)
        }

        val muxResult = drainEncoder(encoder, muxer, bufferInfo, muxerStarted, trackIndex, endOfStream = false)
        muxerStarted = muxResult.first
        trackIndex = muxResult.second
      }

      if (!swappedEarly && !readErrorFailed) {
        // Send EOS and drain remaining AAC packets so tail audio isn't truncated
        val eosIdx = encoder.dequeueInputBuffer(50_000L)
        if (eosIdx >= 0) {
          val ptsUs = (totalSamples * 1_000_000L) / sampleRate
          encoder.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        val muxResult = drainEncoder(encoder, muxer, bufferInfo, muxerStarted, trackIndex, endOfStream = true)
        muxerStarted = muxResult.first
        trackIndex = muxResult.second
      }

      return when {
        swappedEarly -> CaptureAttemptOutcome.SILENCED_SWAP_NEXT
        readErrorFailed -> CaptureAttemptOutcome.INIT_FAILED
        localPeak > 0 && muxerStarted -> CaptureAttemptOutcome.COMPLETED_WITH_AUDIO
        else -> CaptureAttemptOutcome.COMPLETED_EMPTY
      }
    } catch (e: Exception) {
      Log.w(TAG, "AudioRecord/AAC capture error for $sourceLabel: ${e.message}")
      return if (abortIfSilencedEarly) CaptureAttemptOutcome.INIT_FAILED else CaptureAttemptOutcome.COMPLETED_EMPTY
    } finally {
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && recordingCallback != null) {
          recorder.unregisterAudioRecordingCallback(recordingCallback)
        }
      } catch (_: Exception) {}
      try {
        recorder.stop()
      } catch (_: Exception) {}
      try {
        recorder.release()
      } catch (_: Exception) {}
      try {
        encoder?.stop()
      } catch (_: Exception) {}
      try {
        encoder?.release()
      } catch (_: Exception) {}
      try {
        if (muxerStarted) {
          muxer?.stop()
        }
      } catch (_: Exception) {}
      try {
        muxer?.release()
      } catch (_: Exception) {}
    }
  }

  private fun drainEncoder(
    encoder: MediaCodec,
    muxer: MediaMuxer,
    bufferInfo: MediaCodec.BufferInfo,
    initialStarted: Boolean,
    initialTrack: Int,
    endOfStream: Boolean,
  ): Pair<Boolean, Int> {
    var started = initialStarted
    var track = initialTrack
    var iterations = 0
    var tryAgainLaterCount = 0
    val maxIterations = if (endOfStream) 200 else 120
    while (iterations < maxIterations) {
      iterations += 1
      val status = encoder.dequeueOutputBuffer(bufferInfo, if (endOfStream) 15_000L else 0L)
      when {
        status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
          if (!endOfStream) break
          tryAgainLaterCount += 1
          if (tryAgainLaterCount >= 25) break
        }
        status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
          tryAgainLaterCount = 0
          if (!started) {
            track = muxer.addTrack(encoder.outputFormat)
            muxer.start()
            started = true
          }
        }
        status >= 0 -> {
          tryAgainLaterCount = 0
          val outBuf = encoder.getOutputBuffer(status)
          if (outBuf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
            if (started && track >= 0) {
              outBuf.position(bufferInfo.offset)
              outBuf.limit(bufferInfo.offset + bufferInfo.size)
              muxer.writeSampleData(track, outBuf, bufferInfo)
            }
          }
          encoder.releaseOutputBuffer(status, false)
          if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            break
          }
        }
      }
    }
    return started to track
  }

  private suspend fun runMediaRecorderFallback(
    file: File,
    direction: CallDirection,
  ) {
    val quality = prefsStore.audioQuality
    val sampleRate = if (direction == CallDirection.MANUAL) quality.sampleRate else 16_000
    val bitRate =
      if (direction == CallDirection.MANUAL) {
        quality.bitRate
      } else {
        if (quality == com.example.model.AudioQuality.HIGH) 32_000 else 24_000
      }
    val candidates = buildCandidateSources(direction)

    var startedLabel: String? = null
    for ((label, source) in candidates) {
      if (!keepCapturing) return
      safeDelete(file)
      file.parentFile?.mkdirs()
      val rec =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          MediaRecorder(context)
        } else {
          @Suppress("DEPRECATION")
          MediaRecorder()
        }
      val ok =
        try {
          rec.setAudioSource(source)
          rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
          rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
          rec.setAudioChannels(1)
          rec.setAudioEncodingBitRate(bitRate)
          rec.setAudioSamplingRate(sampleRate)
          rec.setOutputFile(file.absolutePath)
          rec.prepare()
          rec.start()
          mediaRecorder = rec
          true
        } catch (e: Exception) {
          Log.w(TAG, "MediaRecorder fallback failed for $label: ${e.message}")
          try {
            rec.reset()
            rec.release()
          } catch (_: Exception) {}
          safeDelete(file)
          false
        }
      if (ok) {
        startedLabel = label
        break
      }
    }

    if (startedLabel == null) {
      keepCapturing = false
      return
    }

    audioSourceUsedLabel = "${startedLabel}_MR"
    while (keepCapturing && mediaRecorder != null) {
      val elapsed = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
      val rawAmp =
        try {
          mediaRecorder?.maxAmplitude ?: 0
        } catch (_: Exception) {
          0
        }
      if (rawAmp > peakAmplitude) peakAmplitude = rawAmp
      RecorderStateHolder.onTick(elapsed, (rawAmp / 32767f).coerceIn(0.06f, 1f))
      delay(150L)
    }
  }

  private fun applySpeakerAssistIfPossible(enable: Boolean) {
    try {
      val audioManager = context.getSystemService(AudioManager::class.java) ?: return
      if (enable) {
        var routed = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val speaker =
            audioManager.availableCommunicationDevices.firstOrNull {
              it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }
          if (speaker != null) {
            routed = audioManager.setCommunicationDevice(speaker)
            if (routed) speakerEnabledByRecorder = true
          }
        }
        if (!routed) {
          @Suppress("DEPRECATION")
          if (!speakerEnabledByRecorder) {
            previousSpeakerState = audioManager.isSpeakerphoneOn
          }
          @Suppress("DEPRECATION")
          audioManager.isSpeakerphoneOn = true
          speakerEnabledByRecorder = true
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Speaker assist setup failed: ${e.message}")
    }
  }

  private fun restoreSpeakerAssistIfNeeded() {
    if (!speakerEnabledByRecorder) return
    speakerEnabledByRecorder = false
    try {
      val audioManager = context.getSystemService(AudioManager::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        audioManager.clearCommunicationDevice()
      }
      @Suppress("DEPRECATION")
      audioManager.isSpeakerphoneOn = previousSpeakerState
    } catch (_: Exception) {}
  }

  fun stopAndPersist() {
    val token = currentSessionToken
    if (!sessionActive && !keepCapturing && mediaRecorder == null) {
      releaseWakeLockSafely(detachWakeLock())
      if (destroyRequested) {
        scope.cancel()
        callbackExecutor.shutdownNow()
      }
      onSessionFinished()
      return
    }
    if (persistingSessionToken.getAndSet(token) == token) {
      return
    }

    prepJob?.cancel()
    prepJob = null
    speakerReinforceJob?.cancel()
    speakerReinforceJob = null
    keepCapturing = false
    sessionActive = false
    restoreSpeakerAssistIfNeeded()

    val legacyRec = mediaRecorder
    mediaRecorder = null
    if (legacyRec != null) {
      try {
        legacyRec.stop()
      } catch (_: Exception) {}
      try {
        legacyRec.release()
      } catch (_: Exception) {}
    }

    val recordedFile = outputFile
    val exportedName = displayFileName
    val capturedStartMs = startTimeMs
    val initialPhone = activePhoneNumber
    val initialContact = activeContactName
    val initialDirection = activeDirection
    val pendingCaptureJob = captureJob
    captureJob = null
    outputFile = null
    val heldWakeLock = detachWakeLock()

    // Persist on a detached app-level scope so service teardown cannot kill saving a finished call.
    persistScope.launch {
      try {
        withTimeoutOrNull(4_500L) {
          pendingCaptureJob?.join()
        }

        val finalPeak = peakAmplitude
        val finalSourceLabel = audioSourceUsedLabel
        val finalOsSilenced = anySourceSilencedByOs

        val durationSec =
          if (capturedStartMs > 0L) ((System.currentTimeMillis() - capturedStartMs) / 1000L).coerceAtLeast(1L)
          else 0L

        if (recordedFile == null || !recordedFile.exists() || recordedFile.length() <= 0L) {
          RecorderStateHolder.onStopped(null)
          return@launch
        }

        val fileSize = recordedFile.length()
        val isOnlineNow = PendingCloudUploadManager.isNetworkAvailable(context)
        val lowSignalDuringCall = initialDirection != CallDirection.MANUAL && finalPeak < 120
        val accessEnabled = CallSyncCallAccessibilityService.isEnabled(context)

        val initialInfo =
          when {
            (finalOsSilenced || lowSignalDuringCall) && !accessEnabled ->
              "Android অডিও সুরক্ষায় ভয়েস সীমিত হয়েছে — স্পষ্ট রেকর্ডের জন্য হোম স্ক্রিন থেকে 'কল অডিও সহায়ক (Accessibility)' চালু করুন"
            lowSignalDuringCall ->
              "অডিও সিগন্যাল কম ($finalSourceLabel) — কল চলাকালে লাউডস্পিকার চালু রাখুন"
            !isOnlineNow ->
              "অফলাইন ভল্টে ব্যাকআপ সম্পন্ন ($finalSourceLabel) — ইন্টারনেট চালু হলেই ওয়েবসাইটে যাবে ✓"
            else ->
              "গোপন ফোন ভল্টে সংরক্ষিত ✓ ($finalSourceLabel + Voice AGC)"
          }

        RecorderStateHolder.onStopped(
          when {
            (finalOsSilenced || lowSignalDuringCall) && !accessEnabled ->
              "অডিও ব্লক হয়েছে (${durationSec}s) — 'কল অডিও সহায়ক (Accessibility)' চালু করলে স্পষ্ট শোনা যাবে"
            lowSignalDuringCall ->
              "সেভ হয়েছে (${durationSec}s), তবে সিগন্যাল কম ছিল ($finalSourceLabel)"
            !isOnlineNow ->
              "অফলাইন ভল্টে ব্যাকআপ হয়েছে (${durationSec}s) — ইন্টারনেট পেলেই ওয়েবসাইটে যাবে ✓"
            else ->
              "স্পষ্ট অডিও সহ গোপন ভল্টে সেভ ও ক্লাউড সিঙ্ক শুরু হয়েছে (${durationSec}s)"
          }
        )

        val resolvedCall =
          if (initialDirection != CallDirection.MANUAL &&
            (CallDetailsResolver.isGenericNumber(initialPhone) || initialContact.isBlank())
          ) {
            delay(800L)
            CallDetailsResolver.enrichFromCallLog(
              context = context,
              currentPhone = initialPhone,
              currentContact = initialContact,
              currentDirection = initialDirection,
              callStartEpochMs = capturedStartMs,
            )
          } else {
            val contactLookup =
              if (initialContact.isBlank()) CallDetailsResolver.resolveContactName(context, initialPhone)
              else initialContact
            ResolvedCallDetails(initialPhone, contactLookup, initialDirection)
          }

        val ownerUid =
          try {
            Firebase.auth.currentUser?.uid
          } catch (_: Exception) {
            null
          }
            ?.takeIf { it.isNotBlank() }
            ?: prefsStore.lastSignedInUserId

        PendingCloudUploadManager.enqueue(
          context = context,
          item =
            PendingCloudUploadItem(
              targetRecordingId = "rec_${UUID.randomUUID().toString().replace("-", "").take(20)}",
              ownerUserId = ownerUid,
              signatureKey = "engine|${recordedFile.absolutePath}",
              localVaultPath = recordedFile.absolutePath,
              displayFileName = exportedName,
              phoneNumber = resolvedCall.phoneNumber,
              contactName = resolvedCall.contactName,
              callDirection = resolvedCall.direction.name,
              durationSeconds = durationSec,
              fileSizeBytes = fileSize,
              notes = "",
              tags = emptyList(),
              audioMimeType = "audio/mp4",
              serverInfo = initialInfo,
            ),
        )
        PendingCloudUploadManager.flushPendingUploads(context)
      } catch (e: Exception) {
        Log.e(TAG, "Failed saving or uploading recording", e)
      } finally {
        releaseWakeLockSafely(heldWakeLock)
        if (destroyRequested) {
          scope.cancel()
          callbackExecutor.shutdownNow()
        }
        if (currentSessionToken == token) {
          onSessionFinished()
        }
      }
    }
  }

  fun destroy() {
    destroyRequested = true
    // If a call was actively recording when OS tore down the service, finalize & persist safely
    // before cancelling scope/executor so EOS AAC frames are written completely.
    if (sessionActive || keepCapturing || mediaRecorder != null) {
      stopAndPersist()
    } else {
      prepJob?.cancel()
      speakerReinforceJob?.cancel()
      restoreSpeakerAssistIfNeeded()
      releaseWakeLockSafely(detachWakeLock())
      scope.cancel()
      callbackExecutor.shutdownNow()
    }
  }

  private fun safeDelete(file: File) {
    try {
      if (file.exists()) file.delete()
    } catch (_: Exception) {}
  }

  private companion object {
    const val TAG = "CallRecordingEngine"
    const val WAKELOCK_TAG = "CallSync::RecordingWakeLock"
    const val MAX_WAKELOCK_MS = 2 * 60 * 60 * 1000L // 2-hour safety ceiling
    const val SILENCE_PROBE_WINDOW_MS = 4_200L
    val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }
}
