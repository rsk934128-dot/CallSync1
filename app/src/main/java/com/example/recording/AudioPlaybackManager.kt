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

data class PlaybackState(
  val activeRecordingId: String? = null,
  val loadingRecordingId: String? = null,
  val playing: Boolean = false,
  val positionMs: Int = 0,
  val durationMs: Int = 0,
  val speechBoostEnabled: Boolean = true,
  val error: String? = null,
)

class AudioPlaybackManager(private val scope: CoroutineScope) {
  private var player: MediaPlayer? = null
  private var loudnessEnhancer: LoudnessEnhancer? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var audioManagerRef: AudioManager? = null
  private var progressJob: Job? = null
  private var boostEnabled: Boolean = true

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

  fun togglePlay(context: Context, recordingId: String, file: File?) {
    val current = _state.value
    if (current.activeRecordingId == recordingId && player != null) {
      val mp = player ?: return
      if (mp.isPlaying) {
        mp.pause()
        progressJob?.cancel()
        _state.value = current.copy(playing = false, loadingRecordingId = null, positionMs = mp.currentPosition)
      } else {
        ensureSpeakerMediaRouting(context)
        mp.start()
        startProgressLoop()
        _state.value = current.copy(playing = true, loadingRecordingId = null)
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
            _state.value =
              PlaybackState(
                activeRecordingId = null,
                playing = false,
                positionMs = 0,
                durationMs = 0,
                speechBoostEnabled = boostEnabled,
              )
          }
          start()
        }
      player = mp
      attachLoudnessEnhancer(mp.audioSessionId)
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          loadingRecordingId = null,
          playing = true,
          positionMs = 0,
          durationMs = mp.duration.coerceAtLeast(1),
          speechBoostEnabled = boostEnabled,
        )
      startProgressLoop()
    } catch (e: Exception) {
      releasePlayerOnly()
      _state.value =
        PlaybackState(
          activeRecordingId = recordingId,
          loadingRecordingId = null,
          playing = false,
          speechBoostEnabled = boostEnabled,
          error = e.localizedMessage ?: "অডিও চালু করা যায়নি",
        )
    }
  }

  fun reportError(recordingId: String, message: String) {
    _state.value =
      PlaybackState(
        activeRecordingId = recordingId,
        loadingRecordingId = null,
        playing = false,
        speechBoostEnabled = boostEnabled,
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
    releasePlayerOnly()
    _state.value = PlaybackState(speechBoostEnabled = boostEnabled)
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
