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
import com.example.data.AppCheckInitializer
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.nio.ByteBuffer
import java.util.Collections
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
  @Volatile private var audioSourceUsedLabel: String = "VOICE_RECOGNITION"
  @Volatile private var anySourceSilencedByOs: Boolean = false
  @Volatile private var sessionSawVoipMode: Boolean = false
  @Volatile private var speakerEnabledByRecorder: Boolean = false
  @Volatile private var previousSpeakerState: Boolean = false
  @Volatile private var volumeBoostAppliedByRecorder: Boolean = false
  @Volatile private var previousVoiceCallVolume: Int = -1
  private val silencedSources = Collections.synchronizedList(mutableListOf<String>())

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
    sessionSawVoipMode = false
    silencedSources.clear()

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
      applySpeakerAssistIfPossible(enable = true, boostVolume = true)
      // Re-apply across delayed Telecom / VoLTE audio route resets (ringing -> answered -> in-call)
      speakerReinforceJob?.cancel()
      speakerReinforceJob =
        scope.launch(Dispatchers.Main) {
          val reinforceDelaysMs = listOf(800L, 1_200L, 1_800L, 1_700L)
          for (waitMs in reinforceDelaysMs) {
            delay(waitMs)
            if (!sessionActive || !keepCapturing || currentSessionToken != token || !prefsStore.autoSpeakerDuringCall) {
              break
            }
            applySpeakerAssistIfPossible(enable = true, boostVolume = false)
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

  private fun buildCandidateSources(direction: CallDirection): List<Pair<String, Int>> {
    if (direction == CallDirection.MANUAL) {
      return listOf(
        "MIC" to MediaRecorder.AudioSource.MIC,
        "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
        "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
      )
    }

    val base =
      buildList {
        // VOICE_RECOGNITION has the strongest Accessibility concurrent-capture eligibility on Android 10–16
        add("VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION)
        // CAMCORDER avoids earpiece AEC so loudspeaker audio is captured clearly
        add("CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER)
        // VOICE_COMMUNICATION is often the only non-silenced source on MediaTek/Tecno/Infinix VoLTE calls
        add("VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        add("MIC" to MediaRecorder.AudioSource.MIC)
        // Direct uplink+downlink when OEM / Root grants CAPTURE_AUDIO_OUTPUT
        add("VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
          add("UNPROCESSED" to MediaRecorder.AudioSource.UNPROCESSED)
        }
        add("DEFAULT" to MediaRecorder.AudioSource.DEFAULT)
      }

    val isVoipMode =
      try {
        (context.getSystemService(AudioManager::class.java)?.mode ?: AudioManager.MODE_NORMAL) ==
          AudioManager.MODE_IN_COMMUNICATION
      } catch (_: Exception) {
        false
      }
    if (isVoipMode) {
      sessionSawVoipMode = true
      return buildList {
        // Official VoIP-friendly capture order (no idle CAMCORDER override)
        add("VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION)
        add("VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION)
        add("MIC" to MediaRecorder.AudioSource.MIC)
        add("CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER)
        add("DEFAULT" to MediaRecorder.AudioSource.DEFAULT)
      }
    }

    // Try the last source that actually captured real speech on this device first.
    val preferredLabel = prefsStore.lastWorkingCallAudioSource.trim()
    val preferredEntry = base.firstOrNull { it.first == preferredLabel } ?: return base
    return listOf(preferredEntry) + base.filterNot { it.first == preferredLabel }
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
          if (!silencedSources.contains(label)) silencedSources.add(label)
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

      val audioManager = context.getSystemService(AudioManager::class.java)
      val shortChunk = ShortArray(1024)
      val pcmBytes = ByteArray(shortChunk.size * 2)
      val bufferInfo = MediaCodec.BufferInfo()
      var totalSamples = 0L
      var agcGain = 2.0f
      val attemptStartMs = System.currentTimeMillis()
      var lastUiTickMs = 0L
      var consecutiveLowFrames = 0
      var sustainedSpeechFrames = 0
      var emptyReadCount = 0
      var seenInCallMode = false
      var inCallTransitionMs = -1L
      var hpPrevIn = 0f
      var hpPrevOut = 0f

      while (keepCapturing) {
        val samplesRead = recorder.read(shortChunk, 0, shortChunk.size)
        if (samplesRead < 0) {
          Log.w(TAG, "AudioRecord($sourceLabel).read error code=$samplesRead totalSamples=$totalSamples")
          if (totalSamples == 0L || localPeak < REAL_AUDIO_PEAK_THRESHOLD) {
            readErrorFailed = true
          }
          break
        }
        if (samplesRead == 0) {
          emptyReadCount += 1
          if (emptyReadCount > 70 && sustainedSpeechFrames < 4 && abortIfSilencedEarly) {
            swappedEarly = true
            break
          }
          delay(10L)
          continue
        }
        emptyReadCount = 0

        val now = System.currentTimeMillis()
        val currentMode =
          try {
            audioManager?.mode ?: AudioManager.MODE_NORMAL
          } catch (_: Exception) {
            AudioManager.MODE_NORMAL
          }
        if (currentMode == AudioManager.MODE_IN_COMMUNICATION) {
          sessionSawVoipMode = true
        }
        val inCallNow =
          currentMode == AudioManager.MODE_IN_CALL ||
            currentMode == AudioManager.MODE_IN_COMMUNICATION
        if (inCallNow && !seenInCallMode) {
          seenInCallMode = true
          inCallTransitionMs = now
        }

        // Apply lightweight single-pole DC-offset/rumble filter before measuring peak & AGC
        var frameRawPeak = 0
        for (i in 0 until samplesRead) {
          val x = shortChunk[i].toFloat()
          val y = x - hpPrevIn + (0.992f * hpPrevOut)
          hpPrevIn = x
          hpPrevOut = y
          val cleaned = y.toInt().coerceIn(-32_768, 32_767).toShort()
          shortChunk[i] = cleaned
          val v = abs(cleaned.toInt())
          if (v > frameRawPeak) frameRawPeak = v
        }
        if (frameRawPeak > localPeak) localPeak = frameRawPeak
        if (localPeak > peakAmplitude) peakAmplitude = localPeak
        latestFrameAmplitude = frameRawPeak

        if (frameRawPeak < SILENCE_NOISE_FLOOR_RAW) {
          consecutiveLowFrames += 1
        } else {
          consecutiveLowFrames = 0
        }
        if (frameRawPeak >= REAL_AUDIO_PEAK_THRESHOLD) {
          sustainedSpeechFrames += 1
        }

        if (now - lastUiTickMs >= 150L) {
          lastUiTickMs = now
          val elapsed = ((now - startTimeMs) / 1000L).coerceAtLeast(0L)
          val boostedNorm = ((frameRawPeak * agcGain) / 32767f).coerceIn(0.06f, 1f)
          RecorderStateHolder.onTick(elapsed, boostedNorm)
        }

        // Extended silence probe: catches delayed OS silencing when outgoing calls connect into MODE_IN_CALL
        // AND catches near-zero digital noise (not just exact 0).
        val elapsedAttempt = now - attemptStartMs
        val elapsedSinceInCall = if (inCallTransitionMs > 0L) now - inCallTransitionMs else -1L
        if (abortIfSilencedEarly && elapsedAttempt in 350L..EXTENDED_SILENCE_PROBE_WINDOW_MS) {
          val mutedDuringConnect =
            silencedByOs.get() && (sustainedSpeechFrames < 8 || elapsedSinceInCall in 0L..2_800L)
          val deadNoiseFloor =
            elapsedAttempt >= 1_200L && sustainedSpeechFrames < 4 && consecutiveLowFrames >= 32
          val mutedAfterInCall =
            seenInCallMode && elapsedSinceInCall >= 900L && consecutiveLowFrames >= 24 && silencedByOs.get()
          if (mutedDuringConnect || deadNoiseFloor || mutedAfterInCall) {
            swappedEarly = true
            break
          }
        }

        // Stronger Adaptive Voice AGC (up to 14x) with gentle noise gate + soft-knee limiter
        val targetGain =
          if (frameRawPeak < 35) {
            0.65f
          } else {
            (23_500f / frameRawPeak.toFloat()).coerceIn(1.2f, 14.0f)
          }
        agcGain =
          if (targetGain < agcGain) {
            (agcGain * 0.78f) + (targetGain * 0.22f)
          } else {
            (agcGain * 0.90f) + (targetGain * 0.10f)
          }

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
        localPeak >= REAL_AUDIO_PEAK_THRESHOLD && muxerStarted -> {
          if (!silencedByOs.get()) {
            prefsStore.lastWorkingCallAudioSource = sourceLabel
          }
          CaptureAttemptOutcome.COMPLETED_WITH_AUDIO
        }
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
    val primarySampleRate = if (direction == CallDirection.MANUAL) quality.sampleRate else 16_000
    val bitRate =
      if (direction == CallDirection.MANUAL) {
        quality.bitRate
      } else {
        if (quality == com.example.model.AudioQuality.HIGH) 32_000 else 24_000
      }

    val candidates = buildCandidateSources(direction)
    // On strict telephony HALs, try 8 kHz narrowband if 16 kHz fails or stays silent.
    val attemptConfigs =
      buildList {
        for ((label, source) in candidates) {
          add(Triple(label, source, primarySampleRate))
        }
        if (direction != CallDirection.MANUAL && primarySampleRate != 8_000) {
          add(Triple("VOICE_RECOGNITION_8K", MediaRecorder.AudioSource.VOICE_RECOGNITION, 8_000))
          add(Triple("VOICE_COMMUNICATION_8K", MediaRecorder.AudioSource.VOICE_COMMUNICATION, 8_000))
          add(Triple("MIC_8K", MediaRecorder.AudioSource.MIC, 8_000))
          add(Triple("VOICE_CALL_8K", MediaRecorder.AudioSource.VOICE_CALL, 8_000))
        }
      }

    for ((index, config) in attemptConfigs.withIndex()) {
      if (!keepCapturing) return
      val (label, source, sampleRate) = config
      val hasMore = index < attemptConfigs.lastIndex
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
          rec.setAudioEncodingBitRate(if (sampleRate <= 8_000) 16_000 else bitRate)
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

      if (!ok) continue

      audioSourceUsedLabel = "${label}_MR"
      val attemptStartMs = System.currentTimeMillis()
      var localMaxAmp = 0
      var shouldSwap = false

      while (keepCapturing && mediaRecorder === rec) {
        val now = System.currentTimeMillis()
        val elapsed = ((now - startTimeMs) / 1000L).coerceAtLeast(0L)
        val rawAmp =
          try {
            rec.maxAmplitude
          } catch (_: Exception) {
            0
          }
        if (rawAmp > localMaxAmp) localMaxAmp = rawAmp
        if (rawAmp > peakAmplitude) peakAmplitude = rawAmp
        RecorderStateHolder.onTick(elapsed, (rawAmp / 32767f).coerceIn(0.06f, 1f))

        // If MediaRecorder stays near-silent after 2.6s while another source exists, probe the next one.
        if (hasMore && (now - attemptStartMs) >= 2_600L && localMaxAmp < SILENCE_NOISE_FLOOR_RAW) {
          Log.w(TAG, "MediaRecorder($label) returned silent audio; trying next source")
          if (!silencedSources.contains(audioSourceUsedLabel)) {
            silencedSources.add(audioSourceUsedLabel)
          }
          shouldSwap = true
          break
        }
        delay(150L)
      }

      if (shouldSwap && keepCapturing) {
        if (mediaRecorder === rec) mediaRecorder = null
        try {
          rec.stop()
        } catch (_: Exception) {}
        try {
          rec.release()
        } catch (_: Exception) {}
        safeDelete(file)
        continue
      }

      if (localMaxAmp >= REAL_AUDIO_PEAK_THRESHOLD && direction != CallDirection.MANUAL) {
        prefsStore.lastWorkingCallAudioSource = label.removeSuffix("_8K")
      }
      return
    }

    keepCapturing = false
  }

  private fun applySpeakerAssistIfPossible(enable: Boolean, boostVolume: Boolean = false) {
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

        // Gently boost voice-call stream volume to >= 75% so loudspeaker voice reaches the mic clearly.
        if (boostVolume) {
          try {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            val targetVol = ((maxVol * 3) / 4).coerceAtLeast(1)
            if (maxVol > 0 && curVol < targetVol) {
              if (!volumeBoostAppliedByRecorder) {
                previousVoiceCallVolume = curVol
              }
              audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, targetVol, 0)
              volumeBoostAppliedByRecorder = true
            }
          } catch (_: Exception) {}
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Speaker assist setup failed: ${e.message}")
    }
  }

  private fun restoreSpeakerAssistIfNeeded() {
    val audioManager = context.getSystemService(AudioManager::class.java)
    if (speakerEnabledByRecorder) {
      speakerEnabledByRecorder = false
      try {
        if (audioManager != null) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.clearCommunicationDevice()
          }
          @Suppress("DEPRECATION")
          audioManager.isSpeakerphoneOn = previousSpeakerState
        }
      } catch (_: Exception) {}
    }
    if (volumeBoostAppliedByRecorder && previousVoiceCallVolume >= 0) {
      val restoreVol = previousVoiceCallVolume
      volumeBoostAppliedByRecorder = false
      previousVoiceCallVolume = -1
      try {
        audioManager?.setStreamVolume(AudioManager.STREAM_VOICE_CALL, restoreVol, 0)
      } catch (_: Exception) {}
    }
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

        val minDurationSec = prefsStore.minRecordingDurationSeconds
        if (initialDirection != CallDirection.MANUAL && minDurationSec > 0 && durationSec < minDurationSec.toLong()) {
          safeDelete(recordedFile)
          RecorderStateHolder.onStopped(
            "ছোট কল (${durationSec}s) বাদ দেওয়া হয়েছে — ন্যূনতম ${minDurationSec}s রুল চালু আছে"
          )
          return@launch
        }

        val lowSignalDuringCall =
          initialDirection != CallDirection.MANUAL && finalPeak < REAL_AUDIO_PEAK_THRESHOLD
        val sawVoip = sessionSawVoipMode

        if (initialDirection != CallDirection.MANUAL &&
          prefsStore.skipSilentRecordings &&
          finalOsSilenced &&
          lowSignalDuringCall
        ) {
          safeDelete(recordedFile)
          RecorderStateHolder.onStopped(
            if (sawVoip) {
              "নীরব VoIP রেকর্ডিং (${durationSec}s) বাদ দেওয়া হয়েছে — Android OS মাইক মিউট করেছে"
            } else {
              "নীরব রেকর্ডিং (${durationSec}s) বাদ দেওয়া হয়েছে — ক্লাউড স্টোরেজ পরিষ্কার রাখতে স্কিপ করা হলো"
            }
          )
          return@launch
        }

        val fileSize = recordedFile.length()
        val isOnlineNow = PendingCloudUploadManager.isNetworkAvailable(context)
        val accessBound = CallSyncCallAccessibilityService.isBound()
        val accessListedInSettings = CallSyncCallAccessibilityService.isEnabledInSettings(context)
        val silencedSummary =
          synchronized(silencedSources) {
            if (silencedSources.isEmpty()) "" else silencedSources.joinToString(",")
          }

        val initialInfo =
          when {
            sawVoip && (finalOsSilenced || lowSignalDuringCall) ->
              "অন্য VoIP প্ল্যাটফর্মের কলে Android মাইক্রোফোন মিউট করেছে — ওই প্ল্যাটফর্মের নিজস্ব রেকর্ডিং ব্যবহার করুন"
            (finalOsSilenced || lowSignalDuringCall) && !accessBound && accessListedInSettings ->
              "Accessibility সুইচ চালু থাকলেও ব্যাকগ্রাউন্ড সার্ভিসটি OS বন্ধ করেছে — Off→On করুন ও Auto-Launch চালু রাখুন"
            (finalOsSilenced || lowSignalDuringCall) && !accessBound ->
              "Android অডিও সুরক্ষায় ভয়েস সীমিত হয়েছে — স্পষ্ট রেকর্ডের জন্য 'কল অডিও সহায়ক (Accessibility)' চালু করুন"
            finalOsSilenced && lowSignalDuringCall ->
              "Android/ROM সব অডিও সোর্স মিউট করেছে ($silencedSummary, peak=$finalPeak) — ফোনের নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন"
            lowSignalDuringCall ->
              "অডিও সিগন্যাল কম ($finalSourceLabel, peak=$finalPeak) — কল চলাকালে লাউডস্পিকার চালু রাখুন"
            !isOnlineNow ->
              "অফলাইন ভল্টে ব্যাকআপ সম্পন্ন ($finalSourceLabel) — ইন্টারনেট চালু হলেই ওয়েবসাইটে যাবে ✓"
            else ->
              "গোপন ফোন ভল্টে সংরক্ষিত ✓ ($finalSourceLabel + Voice AGC)"
          }

        RecorderStateHolder.onStopped(
          when {
            sawVoip && (finalOsSilenced || lowSignalDuringCall) ->
              "VoIP কলে Android OS মাইক মিউট করেছে (${durationSec}s) — ওই অ্যাপের নিজস্ব রেকর্ডিং ব্যবহার করুন"
            (finalOsSilenced || lowSignalDuringCall) && !accessBound && accessListedInSettings ->
              "Accessibility সার্ভিস বন্ধ ছিল (${durationSec}s) — সেটিংস থেকে Off→On করুন"
            (finalOsSilenced || lowSignalDuringCall) && !accessBound ->
              "অডিও ব্লক হয়েছে (${durationSec}s) — 'কল অডিও সহায়ক (Accessibility)' চালু করুন"
            finalOsSilenced && lowSignalDuringCall ->
              "ফোনের সিস্টেম মাইক মিউট করেছে (${durationSec}s) — নিজস্ব রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন"
            lowSignalDuringCall ->
              "সেভ হয়েছে (${durationSec}s), তবে সিগন্যাল কম ছিল ($finalSourceLabel)"
            !isOnlineNow ->
              "অফলাইন ভল্টে ব্যাকআপ হয়েছে (${durationSec}s) — ইন্টারনেট পেলেই ওয়েবসাইটে যাবে ✓"
            else ->
              "স্পষ্ট অডিও সহ গোপন ভল্টে সেভ ও ক্লাউড সিঙ্ক শুরু হয়েছে (${durationSec}s)"
          }
        )

        if (initialDirection != CallDirection.MANUAL && durationSec >= 2L &&
          ((finalOsSilenced && lowSignalDuringCall) || (!accessBound && lowSignalDuringCall))
        ) {
          SyncNotificationHelper.notifySilentRecordingDetected(
            context = context,
            phoneNumber = initialPhone,
            durationSeconds = durationSec,
            accessibilityBound = accessBound,
            accessibilityInSettings = accessListedInSettings,
            silencedSummary = silencedSummary,
          )
        }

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
          if (AppCheckInitializer.isFirebaseInitialized(context)) {
            try {
              Firebase.auth.currentUser?.uid
            } catch (_: Exception) {
              null
            }
          } else {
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
        PendingCloudUploadManager.triggerImmediateFlushAsync(context, forceRetry = true)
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
    const val EXTENDED_SILENCE_PROBE_WINDOW_MS = 15_000L
    const val SILENCE_NOISE_FLOOR_RAW = 24
    const val REAL_AUDIO_PEAK_THRESHOLD = 120
    val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  }
}
