package com.example.recording

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatMode(val labelBn: String) {
  OFF("রিপিট বন্ধ"),
  ONE("১টি রিপিট"),
  ALL("সব রিপিট");

  companion object {
    fun safeValueOf(raw: String?): RepeatMode =
      entries.firstOrNull { it.name == raw } ?: OFF
  }
}

data class PlaybackState(
  val activeRecordingId: String? = null,
  val loadingRecordingId: String? = null,
  val playing: Boolean = false,
  val positionMs: Int = 0,
  val durationMs: Int = 0,
  val speechBoostEnabled: Boolean = true,
  val playbackSpeed: Float = 1.0f,
  val autoPlayNext: Boolean = true,
  val repeatMode: RepeatMode = RepeatMode.OFF,
  val waveformAmplitudes: List<Float> = emptyList(),
  val isWaveformLoading: Boolean = false,
  val isWaveformReal: Boolean = false,
  val error: String? = null,
)

class AudioPlaybackManager(private val scope: CoroutineScope) {
  private var player: MediaPlayer? = null
  private var loudnessEnhancer: LoudnessEnhancer? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var audioManagerRef: AudioManager? = null
  private var progressJob: Job? = null
  private var waveformJob: Job? = null
  private var boostEnabled: Boolean = true
  private var currentSpeed: Float = 1.0f
  private var autoPlayNextEnabled: Boolean = true
  private var currentRepeatMode: RepeatMode = RepeatMode.OFF

  var onTrackCompleted: ((recordingId: String) -> Unit)? = null

  private val _state = MutableStateFlow(PlaybackState())
  val state: StateFlow<PlaybackState> = _state.asStateFlow()

  fun setLoading(recordingId: String?) {
    _state.value = _state.value.copy(loadingRecordingId = recordingId, error = null)
  }

  fun toggleSpeechBoost() {
    boostEnabled = !boostEnabled
    applyLoudnessGain()
    _state.value = _state.value.copy(speechBoostEnabled = boostEnabled)
  }

  fun setPlaybackSpeed(speed: Float) {
    val sanitized = SUPPORTED_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
    currentSpeed = sanitized
    applyPlaybackSpeedIfPlaying()
    _state.value = _state.value.copy(playbackSpeed = currentSpeed)
  }

  fun cyclePlaybackSpeed() {
    val idx = SUPPORTED_SPEEDS.indexOfFirst { kotlin.math.abs(it - currentSpeed) < 0.01f }
    val nextSpeed = SUPPORTED_SPEEDS[(idx + 1) % SUPPORTED_SPEEDS.size]
    setPlaybackSpeed(nextSpeed)
  }

  fun setAutoPlayNext(enabled: Boolean) {
    autoPlayNextEnabled = enabled
    _state.value = _state.value.copy(autoPlayNext = enabled)
  }

  fun toggleAutoPlayNext(): Boolean {
    setAutoPlayNext(!autoPlayNextEnabled)
    return autoPlayNextEnabled
  }

  fun setRepeatMode(mode: RepeatMode) {
    currentRepeatMode = mode
    _state.value = _state.value.copy(repeatMode = mode)
  }

  fun cycleRepeatMode(): RepeatMode {
    val modes = RepeatMode.entries
    val next = modes[(modes.indexOf(currentRepeatMode) + 1) % modes.size]
    setRepeatMode(next)
    return next
  }

  fun skipBy(deltaMs: Int) {
    val mp = player ?: return
    val basePos = try {
      mp.currentPosition
    } catch (_: Exception) {
      _state.value.positionMs
    }
    seekTo(basePos + deltaMs)
  }

  fun togglePlay(context: Context, recordingId: String, file: File?) {
    val current = _state.value
    if (current.activeRecordingId == recordingId && player != null) {
      val mp = player ?: return
      if (mp.isPlaying) {
        mp.pause()
        progressJob?.cancel()
        _state.value =
          current.copy(
            playing = false,
            loadingRecordingId = null,
            positionMs = mp.currentPosition,
            playbackSpeed = currentSpeed,
          )
      } else {
        ensureSpeakerMediaRouting(context)
        mp.start()
        applyPlaybackSpeedIfPlaying()
        startProgressLoop()
        _state.value =
          current.copy(
            playing = true,
            loadingRecordingId = null,
            playbackSpeed = currentSpeed,
          )
      }
      return
    }

    stop()
    if (file == null || !file.exists() || file.length() <= 0L) {
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          playing = false,
          speechBoostEnabled = boostEnabled,
          playbackSpeed = currentSpeed,
          autoPlayNext = autoPlayNextEnabled,
          repeatMode = currentRepeatMode,
          error = "এই ডিভাইস বা ক্লাউডে অডিও ফাইলটি পাওয়া যায়নি",
        )
      return
    }

    try {
      ensureSpeakerMediaRouting(context)
      val mp =
        MediaPlayer().apply {
          setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          FileInputStream(file).use { fis ->
            setDataSource(fis.fd)
          }
          prepare()
          setVolume(1.0f, 1.0f)
          setOnCompletionListener {
            progressJob?.cancel()
            releasePlayerOnly()
            val handler = onTrackCompleted
            if (handler != null) {
              handler(recordingId)
            } else {
              _state.value =
                PlaybackState(
                  activeRecordingId = null,
                  playing = false,
                  positionMs = 0,
                  durationMs = 0,
                  speechBoostEnabled = boostEnabled,
                  playbackSpeed = currentSpeed,
                  autoPlayNext = autoPlayNextEnabled,
                  repeatMode = currentRepeatMode,
                )
            }
          }
          start()
        }
      player = mp
      applyPlaybackSpeedIfPlaying()
      attachLoudnessEnhancer(mp.audioSessionId)
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          loadingRecordingId = null,
          playing = true,
          positionMs = 0,
          durationMs = mp.duration.coerceAtLeast(1),
          speechBoostEnabled = boostEnabled,
          playbackSpeed = currentSpeed,
          autoPlayNext = autoPlayNextEnabled,
          repeatMode = currentRepeatMode,
          isWaveformLoading = true,
        )
      startProgressLoop()
      startWaveformExtraction(recordingId, file)
    } catch (e: Exception) {
      releasePlayerOnly()
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          loadingRecordingId = null,
          playing = false,
          speechBoostEnabled = boostEnabled,
          playbackSpeed = currentSpeed,
          autoPlayNext = autoPlayNextEnabled,
          repeatMode = currentRepeatMode,
          error = e.localizedMessage ?: "অডিও চালু করা যায়নি",
        )
    }
  }

  fun playFresh(context: Context, recordingId: String, file: File?) {
    stop()
    togglePlay(context, recordingId, file)
  }

  fun reportError(recordingId: String, message: String) {
    _state.value =
      PlaybackState(
        activeRecordingId = recordingId,
        loadingRecordingId = null,
        playing = false,
        speechBoostEnabled = boostEnabled,
        playbackSpeed = currentSpeed,
        autoPlayNext = autoPlayNextEnabled,
        repeatMode = currentRepeatMode,
        error = message,
      )
  }

  fun seekTo(positionMs: Int) {
    val mp = player ?: return
    val clamped = positionMs.coerceIn(0, mp.duration.coerceAtLeast(0))
    mp.seekTo(clamped)
    _state.value = _state.value.copy(positionMs = clamped)
  }

  fun stop() {
    progressJob?.cancel()
    waveformJob?.cancel()
    releasePlayerOnly()
    _state.value =
      PlaybackState(
        speechBoostEnabled = boostEnabled,
        playbackSpeed = currentSpeed,
        autoPlayNext = autoPlayNextEnabled,
        repeatMode = currentRepeatMode,
      )
  }

  private fun startWaveformExtraction(recordingId: String, file: File) {
    waveformJob?.cancel()
    waveformJob =
      scope.launch {
        val data = AudioWaveformExtractor.extract(recordingId, file)
        val current = _state.value
        if (current.activeRecordingId == recordingId) {
          _state.value =
            current.copy(
              waveformAmplitudes = data.amplitudes,
              isWaveformLoading = false,
              isWaveformReal = data.isDecodedFromAudio,
            )
        }
      }
  }

  private fun applyPlaybackSpeedIfPlaying() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    val mp = player ?: return
    try {
      // Only update PlaybackParams while actively playing so paused tracks don't auto-start.
      if (mp.isPlaying) {
        val params = mp.playbackParams
        params.speed = currentSpeed
        mp.playbackParams = params
      }
    } catch (_: Exception) {}
  }

  companion object {
    val SUPPORTED_SPEEDS = listOf(1.0f, 1.25f, 1.5f, 2.0f)

    fun formatSpeedLabel(speed: Float): String =
      when {
        kotlin.math.abs(speed - 1.0f) < 0.01f -> "1x"
        kotlin.math.abs(speed - 1.25f) < 0.01f -> "1.25x"
        kotlin.math.abs(speed - 1.5f) < 0.01f -> "1.5x"
        kotlin.math.abs(speed - 2.0f) < 0.01f -> "2x"
        else -> "${speed}x"
      }
  }

  private fun attachLoudnessEnhancer(audioSessionId: Int) {
    try {
      loudnessEnhancer?.release()
      loudnessEnhancer =
        LoudnessEnhancer(audioSessionId).apply {
          setTargetGain(1400) // +14 dB clarity gain for quiet call speech
          enabled = boostEnabled
        }
    } catch (_: Exception) {
      loudnessEnhancer = null
    }
  }

  private fun applyLoudnessGain() {
    try {
      loudnessEnhancer?.let { enhancer ->
        enhancer.setTargetGain(1400)
        enhancer.enabled = boostEnabled
      }
    } catch (_: Exception) {}
  }

  private fun ensureSpeakerMediaRouting(context: Context) {
    try {
      val audioManager =
        audioManagerRef ?: context.applicationContext.getSystemService(AudioManager::class.java).also {
          audioManagerRef = it
        } ?: return
      if (audioManager.mode == AudioManager.MODE_IN_COMMUNICATION || audioManager.mode == AudioManager.MODE_RINGTONE) {
        audioManager.mode = AudioManager.MODE_NORMAL
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val attrs =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req =
          AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .build()
        audioFocusRequest = req
        audioManager.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
      }
    } catch (_: Exception) {}
  }

  private fun startProgressLoop() {
    progressJob?.cancel()
    progressJob =
      scope.launch(Dispatchers.Main) {
        while (isActive) {
          val mp = player ?: break
          if (mp.isPlaying) {
            _state.value =
              _state.value.copy(
                positionMs = mp.currentPosition,
                durationMs = mp.duration.coerceAtLeast(1),
                playing = true,
              )
          }
          delay(200L)
        }
      }
  }

  private fun releasePlayerOnly() {
    try {
      loudnessEnhancer?.release()
    } catch (_: Exception) {}
    loudnessEnhancer = null
    try {
      player?.stop()
    } catch (_: Exception) {}
    try {
      player?.release()
    } catch (_: Exception) {}
    player = null
    try {
      val am = audioManagerRef
      if (am != null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
          @Suppress("DEPRECATION")
          am.abandonAudioFocus(null)
        }
      }
    } catch (_: Exception) {}
    audioFocusRequest = null
  }
}
