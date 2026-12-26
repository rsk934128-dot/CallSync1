package com.example.recording

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.LocalPrefsStore
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class AudioSourceProbeStatus {
  WORKING,
  LOW_SIGNAL,
  SILENCED_BY_OS,
  BLOCKED,
}

data class AudioSourceProbeResult(
  val label: String,
  val status: AudioSourceProbeStatus,
  val peakAmplitude: Int,
  val silencedByOs: Boolean,
  val detailBn: String,
)

data class AudioDiagnosticReport(
  val timestampMs: Long = System.currentTimeMillis(),
  val hasMicPermission: Boolean,
  val isAccessibilityBound: Boolean,
  val isAccessibilityListedInSettings: Boolean,
  val audioModeLabel: String,
  val results: List<AudioSourceProbeResult>,
  val bestWorkingSource: String?,
  val summaryBn: String,
)

object AudioDiagnosticTester {
  private const val SAMPLE_RATE = 16_000
  private const val PROBE_DURATION_MS = 680L
  private const val GOOD_SIGNAL_THRESHOLD = 120
  private const val LOW_SIGNAL_THRESHOLD = 20

  suspend fun runDiagnostic(
    context: Context,
    onProgress: (String) -> Unit = {},
  ): AudioDiagnosticReport = withContext(Dispatchers.IO) {
    val appCtx = context.applicationContext
    val hasMic =
      ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val accessBound = CallSyncCallAccessibilityService.isBound()
    val accessInSettings = CallSyncCallAccessibilityService.isEnabledInSettings(appCtx)
    val audioManager = appCtx.getSystemService(AudioManager::class.java)
    val modeLabel = formatAudioMode(audioManager?.mode ?: AudioManager.MODE_NORMAL)

    if (!hasMic) {
      return@withContext AudioDiagnosticReport(
        hasMicPermission = false,
        isAccessibilityBound = accessBound,
        isAccessibilityListedInSettings = accessInSettings,
        audioModeLabel = modeLabel,
        results = emptyList(),
        bestWorkingSource = null,
        summaryBn = "মাইক্রোফোন অনুমতি দেওয়া নেই — প্রথমে RECORD_AUDIO পারমিশন দিন।",
      )
    }

    val sources =
      listOf(
        "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
        "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
        "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        "MIC" to MediaRecorder.AudioSource.MIC,
        "VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL,
      )

    val executor = Executors.newSingleThreadExecutor()
    val results = mutableListOf<AudioSourceProbeResult>()
    try {
      for ((label, sourceId) in sources) {
        onProgress("$label পরীক্ষা হচ্ছে...")
        val res = probeSingleSource(label, sourceId, executor)
        results.add(res)
        delay(80L)
      }
    } finally {
      executor.shutdownNow()
    }

    val bestWorking =
      results
        .filter { it.status == AudioSourceProbeStatus.WORKING }
        .maxByOrNull { it.peakAmplitude }
        ?.label

    if (bestWorking != null && bestWorking != "VOICE_CALL") {
      LocalPrefsStore(appCtx).lastWorkingCallAudioSource = bestWorking
    } else if (bestWorking == "VOICE_CALL") {
      LocalPrefsStore(appCtx).lastWorkingCallAudioSource = "VOICE_CALL"
    }

    val anySilenced = results.any { it.status == AudioSourceProbeStatus.SILENCED_BY_OS }
    val summary =
      when {
        !accessBound && accessInSettings ->
          "সতর্কতা: Accessibility সুইচ চালু থাকলেও ব্যাকগ্রাউন্ড সার্ভিসটি OS বন্ধ করেছে — সেটিংসে Off→On করুন ও Auto-Launch দিন।"
        !accessBound ->
          "Accessibility সার্ভিস বন্ধ আছে। ফোন কলের সময় সাউন্ড ব্লক এড়াতে এটি চালু করুন অথবা নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন।"
        bestWorking != null ->
          "সেরা কার্যকর সোর্স: $bestWorking ✓ — পরবর্তী কলগুলোতে এটি সবার আগে ব্যবহার হবে। (কলের সময় সাউন্ড না এলে ফোল্ডার সিঙ্ক ব্যবহার করুন।)"
        anySilenced ->
          "সিস্টেম অডিও সোর্সগুলো মিউট করছে। নিচের ব্র্যান্ড গাইড দেখে ফোনের নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক চালু করুন।"
        else ->
          "সিগন্যাল খুব কম পাওয়া গেছে — টেস্ট করার সময় স্বাভাবিকভাবে কথা বলে আবার চেষ্টা করুন।"
      }

    AudioDiagnosticReport(
      hasMicPermission = true,
      isAccessibilityBound = accessBound,
      isAccessibilityListedInSettings = accessInSettings,
      audioModeLabel = modeLabel,
      results = results,
      bestWorkingSource = bestWorking,
      summaryBn = summary,
    )
  }

  @SuppressLint("MissingPermission")
  private fun probeSingleSource(
    label: String,
    sourceId: Int,
    executor: java.util.concurrent.Executor,
  ): AudioSourceProbeResult {
    val minBuf =
      AudioRecord.getMinBufferSize(
        SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    if (minBuf <= 0) {
      return AudioSourceProbeResult(
        label = label,
        status = AudioSourceProbeStatus.BLOCKED,
        peakAmplitude = 0,
        silencedByOs = false,
        detailBn = "ডিভাইসে সমর্থিত নয়",
      )
    }

    val recorder =
      try {
        AudioRecord(
          sourceId,
          SAMPLE_RATE,
          AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT,
          maxOf(minBuf * 2, 4096),
        )
      } catch (e: SecurityException) {
        return AudioSourceProbeResult(
          label = label,
          status = AudioSourceProbeStatus.BLOCKED,
          peakAmplitude = 0,
          silencedByOs = true,
          detailBn = "সিস্টেম ব্লক (Root/OEM ছাড়া বন্ধ)",
        )
      } catch (e: Exception) {
        return AudioSourceProbeResult(
          label = label,
          status = AudioSourceProbeStatus.BLOCKED,
          peakAmplitude = 0,
          silencedByOs = false,
          detailBn = "চালু করা যায়নি",
        )
      }

    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
      try {
        recorder.release()
      } catch (_: Exception) {}
      return AudioSourceProbeResult(
        label = label,
        status = AudioSourceProbeStatus.BLOCKED,
        peakAmplitude = 0,
        silencedByOs = false,
        detailBn = "সিস্টেম ইনিশিয়ালাইজ হয়নি",
      )
    }

    val silencedByOs = AtomicBoolean(false)
    val callback =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        object : AudioManager.AudioRecordingCallback() {
          override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            if (configs == null) return
            val sessionId = recorder.audioSessionId
            if (configs.any { it.clientAudioSessionId == sessionId && it.isClientSilenced }) {
              silencedByOs.set(true)
            }
          }
        }
      } else {
        null
      }

    var peak = 0
    var hpPrevIn = 0f
    var hpPrevOut = 0f
    val chunk = ShortArray(512)

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && callback != null) {
        recorder.registerAudioRecordingCallback(executor, callback)
      }
      recorder.startRecording()
      if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
        return AudioSourceProbeResult(
          label = label,
          status = AudioSourceProbeStatus.BLOCKED,
          peakAmplitude = 0,
          silencedByOs = false,
          detailBn = "রেকর্ডিং শুরু হয়নি",
        )
      }

      val deadline = System.currentTimeMillis() + PROBE_DURATION_MS
      while (System.currentTimeMillis() < deadline) {
        val read = recorder.read(chunk, 0, chunk.size)
        if (read < 0) {
          return AudioSourceProbeResult(
            label = label,
            status = AudioSourceProbeStatus.BLOCKED,
            peakAmplitude = peak,
            silencedByOs = silencedByOs.get(),
            detailBn = "রিড ত্রুটি ($read)",
          )
        }
        for (i in 0 until read) {
          val x = chunk[i].toFloat()
          val y = x - hpPrevIn + (0.992f * hpPrevOut)
          hpPrevIn = x
          hpPrevOut = y
          val v = abs(y.toInt())
          if (v > peak) peak = v
        }
      }
    } catch (e: Exception) {
      return AudioSourceProbeResult(
        label = label,
        status = AudioSourceProbeStatus.BLOCKED,
        peakAmplitude = peak,
        silencedByOs = silencedByOs.get(),
        detailBn = e.message?.take(48).orEmpty().ifBlank { "ত্রুটি" },
      )
    } finally {
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && callback != null) {
          recorder.unregisterAudioRecordingCallback(callback)
        }
      } catch (_: Exception) {}
      try {
        recorder.stop()
      } catch (_: Exception) {}
      try {
        recorder.release()
      } catch (_: Exception) {}
    }

    val isSilenced = silencedByOs.get()
    val status =
      when {
        isSilenced && peak < GOOD_SIGNAL_THRESHOLD -> AudioSourceProbeStatus.SILENCED_BY_OS
        peak >= GOOD_SIGNAL_THRESHOLD -> AudioSourceProbeStatus.WORKING
        peak >= LOW_SIGNAL_THRESHOLD -> AudioSourceProbeStatus.LOW_SIGNAL
        else -> AudioSourceProbeStatus.SILENCED_BY_OS
      }
    val detail =
      when (status) {
        AudioSourceProbeStatus.WORKING -> "শব্দ পাওয়া গেছে (peak=$peak)"
        AudioSourceProbeStatus.LOW_SIGNAL -> "সিগন্যাল কম (peak=$peak)"
        AudioSourceProbeStatus.SILENCED_BY_OS ->
          if (isSilenced) "OS মিউট করেছে" else "নীরব / শূন্য সিগন্যাল"
        AudioSourceProbeStatus.BLOCKED -> "ব্লকড"
      }

    return AudioSourceProbeResult(
      label = label,
      status = status,
      peakAmplitude = peak,
      silencedByOs = isSilenced,
      detailBn = detail,
    )
  }

  private fun formatAudioMode(mode: Int): String =
    when (mode) {
      AudioManager.MODE_IN_CALL -> "কলের মধ্যে (MODE_IN_CALL)"
      AudioManager.MODE_IN_COMMUNICATION -> "VoIP কল (MODE_IN_COMMUNICATION)"
      AudioManager.MODE_RINGTONE -> "রিং হচ্ছে (MODE_RINGTONE)"
      else -> "সাধারণ (MODE_NORMAL)"
    }
}
