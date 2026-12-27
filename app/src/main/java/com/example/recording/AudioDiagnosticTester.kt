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
import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class AudioSourceProbeStatus {
  WORKING,
  LOW_SIGNAL,
  REQUIRES_ACTIVE_CALL,
  SILENCED_BY_OS,
  BLOCKED,
}

enum class VoiceClarityGrade(val labelBn: String) {
  EXCELLENT("খুব স্পষ্ট"),
  GOOD("স্পষ্ট"),
  LOW("কম ভলিউম"),
  CLIPPING("ক্লিপিং/বেশি"),
  SILENT("নীরব"),
  NOT_IN_CALL("কলের সময়"),
  BLOCKED("ব্লকড"),
}

enum class DeviceAudioProfile(
  val id: String,
  val displayName: String,
  val osLabel: String,
  val recommendedSourceHint: String,
  val incomingVoiceTipBn: String,
  val backgroundTipBn: String,
) {
  TECNO(
    id = "tecno",
    displayName = "Tecno",
    osLabel = "HiOS / XOS",
    recommendedSourceHint = "VOICE_COMMUNICATION → VOICE_RECOGNITION → CAMCORDER",
    incomingVoiceTipBn =
      "Tecno/Infinix (HiOS) ফোনে কলের অপর পাশের কথা স্পষ্ট ধরতে VOICE_COMMUNICATION ও VOICE_RECOGNITION সবচেয়ে কার্যকর; স্পিকার ছাড়া সাউন্ড কম হলে ফোনের নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন।",
    backgroundTipBn =
      "Phone Master → Auto-Start Management-এ CallSync চালু রাখুন এবং Battery Saver থেকে বাদ দিন।",
  ),
  SAMSUNG(
    id = "samsung",
    displayName = "Samsung",
    osLabel = "One UI",
    recommendedSourceHint = "CAMCORDER (স্পিকার) → VOICE_RECOGNITION → MIC",
    incomingVoiceTipBn =
      "Samsung (One UI) ফোনে কলের সময় সাধারণ মাইক সোর্স সীমিত থাকে; স্পষ্ট ইনকামিং ভয়েসের জন্য কলের সময় লাউডস্পিকারসহ CAMCORDER অথবা One UI-এর নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন।",
    backgroundTipBn =
      "Settings → Device Care → Battery → Background usage limits থেকে CallSync-কে Never sleeping apps-এ রাখুন।",
  ),
  REALME(
    id = "realme",
    displayName = "Realme",
    osLabel = "Realme UI / ColorOS",
    recommendedSourceHint = "VOICE_RECOGNITION → CAMCORDER → VOICE_COMMUNICATION",
    incomingVoiceTipBn =
      "Realme/OPPO (ColorOS) ফোনে VOICE_RECOGNITION ও CAMCORDER ভালো কাজ করে; কল চলাকালে অপর পাশের শব্দ ক্ষীণ হলে লাউডস্পিকার চালু করুন বা নিজস্ব কল রেকর্ডার ফোল্ডার সিঙ্ক করুন।",
    backgroundTipBn =
      "App Info → Battery usage-এ Allow background activity চালু করুন এবং Recents-এ CallSync লক করে রাখুন।",
  ),
  GENERIC(
    id = "android",
    displayName = "Android",
    osLabel = "Stock / Other",
    recommendedSourceHint = "VOICE_RECOGNITION → CAMCORDER → VOICE_COMMUNICATION",
    incomingVoiceTipBn =
      "স্পষ্ট ইনকামিং ভয়েস ক্যাপচারের জন্য সবচেয়ে বেশি ভলিউম ও স্পষ্টতা দেওয়া সোর্সটি ব্যবহার হবে; সিস্টেম মিউট করলে ফোনের নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন।",
    backgroundTipBn =
      "Battery optimization থেকে CallSync-কে Unrestricted রাখুন যাতে ব্যাকগ্রাউন্ডে Accessibility সক্রিয় থাকে।",
  );

  companion object {
    fun detectCurrent(): DeviceAudioProfile {
      val mfg = Build.MANUFACTURER.orEmpty().lowercase()
      val brand = Build.BRAND.orEmpty().lowercase()
      val combined = "$mfg $brand"
      return when {
        combined.contains("tecno") ||
          combined.contains("infinix") ||
          combined.contains("itel") ||
          combined.contains("transsion") -> TECNO
        combined.contains("samsung") -> SAMSUNG
        combined.contains("realme") ||
          combined.contains("oppo") ||
          combined.contains("oneplus") -> REALME
        else -> GENERIC
      }
    }

    val supportedBrands: List<DeviceAudioProfile> = listOf(TECNO, SAMSUNG, REALME)
  }
}

data class AudioSourceProbeResult(
  val label: String,
  val status: AudioSourceProbeStatus,
  val peakAmplitude: Int,
  val rmsDb: Int,
  val noiseFloorDb: Int = -60,
  val snrDb: Int = 0,
  val volumePercent: Int,
  val clippingPercent: Int,
  val clarityGrade: VoiceClarityGrade,
  val silencedByOs: Boolean,
  val detailBn: String,
)

data class AudioDiagnosticReport(
  val timestampMs: Long = System.currentTimeMillis(),
  val hasMicPermission: Boolean,
  val isAccessibilityBound: Boolean,
  val isAccessibilityListedInSettings: Boolean,
  val audioModeLabel: String,
  val deviceProfile: DeviceAudioProfile,
  val results: List<AudioSourceProbeResult>,
  val bestWorkingSource: String?,
  val bestMicVolumePercent: Int,
  val bestRmsDb: Int,
  val overallClarity: VoiceClarityGrade,
  val summaryBn: String,
)

object AudioDiagnosticTester {
  private const val SAMPLE_RATE = 16_000
  private const val PROBE_DURATION_MS = 680L
  private const val GOOD_SIGNAL_THRESHOLD = 120
  private const val LOW_SIGNAL_THRESHOLD = 20
  private const val CLIPPING_SAMPLE_THRESHOLD = 31_000

  suspend fun runDiagnostic(
    context: Context,
    profileOverride: DeviceAudioProfile? = null,
    onProgress: (String) -> Unit = {},
  ): AudioDiagnosticReport = withContext(Dispatchers.IO) {
    val appCtx = context.applicationContext
    val deviceProfile = profileOverride ?: DeviceAudioProfile.detectCurrent()
    val hasMic =
      ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    val accessBound = CallSyncCallAccessibilityService.isBound()
    val accessInSettings = CallSyncCallAccessibilityService.isEnabledInSettings(appCtx)
    val audioManager = appCtx.getSystemService(AudioManager::class.java)
    val audioMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
    val modeLabel = formatAudioMode(audioMode)

    if (!hasMic) {
      return@withContext AudioDiagnosticReport(
        hasMicPermission = false,
        isAccessibilityBound = accessBound,
        isAccessibilityListedInSettings = accessInSettings,
        audioModeLabel = modeLabel,
        deviceProfile = deviceProfile,
        results = emptyList(),
        bestWorkingSource = null,
        bestMicVolumePercent = 0,
        bestRmsDb = -60,
        overallClarity = VoiceClarityGrade.BLOCKED,
        summaryBn = "মাইক্রোফোন অনুমতি দেওয়া নেই — প্রথমে RECORD_AUDIO পারমিশন দিন।",
      )
    }

    // Order probes according to the detected brand so Tecno/Samsung/Realme test their best sources first.
    val sources =
      when (deviceProfile) {
        DeviceAudioProfile.TECNO ->
          listOf(
            "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
            "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
            "MIC" to MediaRecorder.AudioSource.MIC,
            "VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL,
          )
        DeviceAudioProfile.SAMSUNG ->
          listOf(
            "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
            "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
            "MIC" to MediaRecorder.AudioSource.MIC,
            "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            "VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL,
          )
        DeviceAudioProfile.REALME,
        DeviceAudioProfile.GENERIC ->
          listOf(
            "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
            "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
            "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            "MIC" to MediaRecorder.AudioSource.MIC,
            "VOICE_CALL" to MediaRecorder.AudioSource.VOICE_CALL,
          )
      }

    val executor = Executors.newSingleThreadExecutor()
    val results = mutableListOf<AudioSourceProbeResult>()
    try {
      for ((label, sourceId) in sources) {
        onProgress("$label পরীক্ষা হচ্ছে...")
        val res = probeSingleSource(label, sourceId, audioMode, executor)
        results.add(res)
        delay(80L)
      }
    } finally {
      executor.shutdownNow()
    }

    val bestResult =
      results
        .filter { it.status == AudioSourceProbeStatus.WORKING }
        .maxByOrNull { scoreForClarity(it) }
        ?: results
          .filter { it.status == AudioSourceProbeStatus.LOW_SIGNAL }
          .maxByOrNull { it.rmsDb }
    val bestWorking = bestResult?.takeIf { it.status == AudioSourceProbeStatus.WORKING }?.label

    if (bestWorking != null) {
      val prefs = LocalPrefsStore(appCtx)
      val shouldPersist =
        audioMode == AudioManager.MODE_IN_CALL ||
          audioMode == AudioManager.MODE_IN_COMMUNICATION ||
          prefs.lastWorkingCallAudioSource.isBlank()
      if (shouldPersist) {
        prefs.lastWorkingCallAudioSource = bestWorking
      }
    }

    val anySilenced = results.any { it.status == AudioSourceProbeStatus.SILENCED_BY_OS }
    val overallClarity = bestResult?.clarityGrade ?: if (anySilenced) VoiceClarityGrade.SILENT else VoiceClarityGrade.LOW
    val bestVolPct = bestResult?.volumePercent ?: 0
    val bestDb = bestResult?.rmsDb ?: -60

    val summary =
      when {
        !accessBound && accessInSettings ->
          "সতর্কতা (${deviceProfile.displayName}): Accessibility সুইচ চালু থাকলেও OS ব্যাকগ্রাউন্ড সার্ভিসটি বন্ধ করেছে — Off→On করুন ও ${deviceProfile.backgroundTipBn}"
        !accessBound ->
          "Accessibility সার্ভিস বন্ধ আছে। ${deviceProfile.displayName} ফোনে ইনকামিং ভয়েস স্পষ্ট রাখতে এটি চালু করুন অথবা নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন।"
        bestWorking != null ->
          "${deviceProfile.displayName} (${deviceProfile.osLabel})-এর সেরা সোর্স: $bestWorking ✓ — ভলিউম $bestVolPct% ($bestDb dBFS), স্পষ্টতা: ${overallClarity.labelBn}। কলের অপর পাশের কথা আরও পরিষ্কার চাইলে ফোল্ডার সিঙ্ক বা স্পিকার ব্যবহার করুন।"
        anySilenced ->
          "সিস্টেম অডিও সোর্সগুলো মিউট করছে। ${deviceProfile.incomingVoiceTipBn}"
        else ->
          "মাইক সিগন্যাল কম পাওয়া গেছে — টেস্ট করার সময় ফোনের কাছ থেকে স্বাভাবিকভাবে কথা বলে আবার চেষ্টা করুন।"
      }

    AudioDiagnosticReport(
      hasMicPermission = true,
      isAccessibilityBound = accessBound,
      isAccessibilityListedInSettings = accessInSettings,
      audioModeLabel = modeLabel,
      deviceProfile = deviceProfile,
      results = results,
      bestWorkingSource = bestWorking,
      bestMicVolumePercent = bestVolPct,
      bestRmsDb = bestDb,
      overallClarity = overallClarity,
      summaryBn = summary,
    )
  }

  private fun scoreForClarity(result: AudioSourceProbeResult): Double {
    val clippingPenalty = result.clippingPercent * 4.0
    val rmsScore = (result.rmsDb + 60) * 1.4
    val snrScore = result.snrDb.coerceIn(0, 40) * 0.7
    val peakScore = (result.peakAmplitude / 327.67) * 0.35
    return rmsScore + snrScore + peakScore - clippingPenalty
  }

  @SuppressLint("MissingPermission")
  private fun probeSingleSource(
    label: String,
    sourceId: Int,
    audioMode: Int,
    executor: java.util.concurrent.Executor,
  ): AudioSourceProbeResult {
    val isVoiceCallIdle =
      sourceId == MediaRecorder.AudioSource.VOICE_CALL &&
        audioMode != AudioManager.MODE_IN_CALL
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
        rmsDb = -60,
        volumePercent = 0,
        clippingPercent = 0,
        clarityGrade = VoiceClarityGrade.BLOCKED,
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
      } catch (_: SecurityException) {
        if (isVoiceCallIdle) return voiceCallIdleResult(label)
        return blockedResult(label, silenced = true, detail = "সিস্টেম ব্লক (Root/OEM ছাড়া বন্ধ)")
      } catch (_: Exception) {
        if (isVoiceCallIdle) return voiceCallIdleResult(label)
        return blockedResult(label, silenced = false, detail = "চালু করা যায়নি")
      }

    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
      try {
        recorder.release()
      } catch (_: Exception) {}
      if (isVoiceCallIdle) return voiceCallIdleResult(label)
      return blockedResult(label, silenced = false, detail = "সিস্টেম ইনিশিয়ালাইজ হয়নি")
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
    var sumSq = 0.0
    var totalSamples = 0L
    var clippedSamples = 0L
    var hpPrevIn = 0f
    var hpPrevOut = 0f
    val chunk = ShortArray(512)
    val frameDbValues = ArrayList<Int>(32)

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && callback != null) {
        recorder.registerAudioRecordingCallback(executor, callback)
      }
      recorder.startRecording()
      if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
        return blockedResult(label, silenced = false, detail = "রেকর্ডিং শুরু হয়নি")
      }

      val deadline = System.currentTimeMillis() + PROBE_DURATION_MS
      while (System.currentTimeMillis() < deadline) {
        val read = recorder.read(chunk, 0, chunk.size)
        if (read < 0) {
          return blockedResult(label, silenced = silencedByOs.get(), detail = "রিড ত্রুটি ($read)")
        }
        var frameSumSq = 0.0
        for (i in 0 until read) {
          val x = chunk[i].toFloat()
          val y = x - hpPrevIn + (0.992f * hpPrevOut)
          hpPrevIn = x
          hpPrevOut = y
          val v = abs(y.toInt())
          if (v > peak) peak = v
          if (v >= CLIPPING_SAMPLE_THRESHOLD) clippedSamples += 1L
          val d = y.toDouble()
          sumSq += d * d
          frameSumSq += d * d
          totalSamples += 1L
        }
        if (read > 0) {
          val frameRms = sqrt(frameSumSq / read.toDouble())
          val fDb =
            if (frameRms <= 1.0) -60
            else (20.0 * log10(frameRms / 32768.0)).toInt().coerceIn(-60, 0)
          frameDbValues.add(fDb)
        }
      }
    } catch (e: Exception) {
      return blockedResult(
        label = label,
        silenced = silencedByOs.get(),
        detail = e.message?.take(48).orEmpty().ifBlank { "ত্রুটি" },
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

    val rms = if (totalSamples > 0L) sqrt(sumSq / totalSamples.toDouble()) else 0.0
    val rmsDb =
      if (rms <= 1.0) -60
      else (20.0 * log10(rms / 32768.0)).toInt().coerceIn(-60, 0)
    val sortedFrames = frameDbValues.sorted()
    val noiseFloorDb =
      if (sortedFrames.size >= 4) sortedFrames[sortedFrames.size / 5]
      else sortedFrames.firstOrNull() ?: -60
    val highFrameDb =
      if (sortedFrames.size >= 4) sortedFrames[(sortedFrames.size * 4) / 5]
      else sortedFrames.lastOrNull() ?: rmsDb
    val snrDb = (highFrameDb - noiseFloorDb).coerceIn(0, 60)
    val volumePercent = ((rmsDb + 60) * 100 / 60).coerceIn(0, 100)
    val clippingPercent =
      if (totalSamples > 0L) ((clippedSamples * 100L) / totalSamples).toInt().coerceIn(0, 100)
      else 0

    val isSilenced = silencedByOs.get()
    val status =
      when {
        isSilenced && peak < GOOD_SIGNAL_THRESHOLD -> AudioSourceProbeStatus.SILENCED_BY_OS
        peak >= GOOD_SIGNAL_THRESHOLD -> AudioSourceProbeStatus.WORKING
        peak >= LOW_SIGNAL_THRESHOLD -> AudioSourceProbeStatus.LOW_SIGNAL
        else -> AudioSourceProbeStatus.SILENCED_BY_OS
      }

    val clarityGrade =
      when {
        status == AudioSourceProbeStatus.SILENCED_BY_OS -> VoiceClarityGrade.SILENT
        status == AudioSourceProbeStatus.LOW_SIGNAL -> VoiceClarityGrade.LOW
        clippingPercent >= 3 -> VoiceClarityGrade.CLIPPING
        rmsDb >= -28 -> VoiceClarityGrade.EXCELLENT
        rmsDb >= -42 -> VoiceClarityGrade.GOOD
        else -> VoiceClarityGrade.LOW
      }

    val detail =
      when (status) {
        AudioSourceProbeStatus.WORKING ->
          when (clarityGrade) {
            VoiceClarityGrade.EXCELLENT -> "খুব স্পষ্ট ভয়েস ($rmsDb dBFS • SNR +$snrDb dB)"
            VoiceClarityGrade.CLIPPING -> "বেশি শব্দ/ক্লিপিং ${clippingPercent}% ($rmsDb dBFS)"
            else -> "স্পষ্ট শব্দ ($rmsDb dBFS • SNR +$snrDb dB)"
          }
        AudioSourceProbeStatus.LOW_SIGNAL -> "ভলিউম কম ($rmsDb dBFS)"
        AudioSourceProbeStatus.REQUIRES_ACTIVE_CALL -> "সক্রিয় কলের সময় পরীক্ষা হয়"
        AudioSourceProbeStatus.SILENCED_BY_OS ->
          if (isSilenced) "OS মিউট করেছে" else "নীরব / শূন্য সিগন্যাল"
        AudioSourceProbeStatus.BLOCKED -> "ব্লকড"
      }

    return AudioSourceProbeResult(
      label = label,
      status = status,
      peakAmplitude = peak,
      rmsDb = rmsDb,
      noiseFloorDb = noiseFloorDb,
      snrDb = snrDb,
      volumePercent = volumePercent,
      clippingPercent = clippingPercent,
      clarityGrade = clarityGrade,
      silencedByOs = isSilenced,
      detailBn = detail,
    )
  }

  private fun voiceCallIdleResult(label: String): AudioSourceProbeResult =
    AudioSourceProbeResult(
      label = label,
      status = AudioSourceProbeStatus.REQUIRES_ACTIVE_CALL,
      peakAmplitude = 0,
      rmsDb = -60,
      volumePercent = 0,
      clippingPercent = 0,
      clarityGrade = VoiceClarityGrade.NOT_IN_CALL,
      silencedByOs = false,
      detailBn = "সক্রিয় কলের সময় পরীক্ষা হয় (এখন সাধারণ মোড)",
    )

  private fun blockedResult(
    label: String,
    silenced: Boolean,
    detail: String,
  ): AudioSourceProbeResult =
    AudioSourceProbeResult(
      label = label,
      status = AudioSourceProbeStatus.BLOCKED,
      peakAmplitude = 0,
      rmsDb = -60,
      volumePercent = 0,
      clippingPercent = 0,
      clarityGrade = VoiceClarityGrade.BLOCKED,
      silencedByOs = silenced,
      detailBn = detail,
    )

  private fun formatAudioMode(mode: Int): String =
    when (mode) {
      AudioManager.MODE_IN_CALL -> "কলের মধ্যে (MODE_IN_CALL)"
      AudioManager.MODE_IN_COMMUNICATION -> "VoIP কল (MODE_IN_COMMUNICATION)"
      AudioManager.MODE_RINGTONE -> "রিং হচ্ছে (MODE_RINGTONE)"
      else -> "সাধারণ (MODE_NORMAL)"
    }
}
