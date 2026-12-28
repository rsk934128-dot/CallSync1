package com.example.recording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import com.example.model.CallRecordingFilterEvaluator

/**
 * Coordinates call-state transitions from [PhoneStateReceiver], [CallMonitorService], and
 * [CallSyncScreeningService] so incoming and outgoing calls start auto-recording reliably
 * as soon as answered (OFFHOOK), recovering automatically from dropped IDLE events or
 * revoked SAF folder permissions.
 */
object CallStateCoordinator {
  private const val TAG = "CallStateCoord"
  private const val DEDUPE_WINDOW_MS = 1_500L
  private const val STALE_TRIGGER_RECOVERY_MS = 6_000L

  private val lock = Any()
  @Volatile private var activeCallTriggeredRecording: Boolean = false
  @Volatile private var lastSeenDirection: CallDirection? = null
  @Volatile private var lastRingingNumber: String = ""
  @Volatile private var lastRingingContactName: String = ""
  @Volatile private var lastOffhookAtElapsedMs: Long = 0L

  fun handleTelephonyState(context: Context, state: Int, source: String) {
    when (state) {
      TelephonyManager.CALL_STATE_RINGING -> onRinging()
      TelephonyManager.CALL_STATE_OFFHOOK -> onOffhook(context, source)
      TelephonyManager.CALL_STATE_IDLE -> onIdle(context, source)
    }
  }

  fun onRinging(incomingNumber: String = "", contactName: String = "") {
    synchronized(lock) {
      lastSeenDirection = CallDirection.INCOMING
      if (incomingNumber.isNotBlank()) {
        lastRingingNumber = incomingNumber.trim()
      }
      if (contactName.isNotBlank()) {
        lastRingingContactName = contactName.trim()
      }
    }
  }

  fun onOffhook(context: Context, source: String) {
    val appCtx = context.applicationContext
    val prefs = LocalPrefsStore(appCtx)
    if (!prefs.autoRecordCalls) return

    val hasAudio =
      ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasAudio) return

    val phoneNumber: String
    val contactName: String
    val direction: CallDirection
    val usingDeviceRecorderFolder: Boolean

    synchronized(lock) {
      val now = SystemClock.elapsedRealtime()
      val isActuallyRecording = RecorderStateHolder.state.value.activeRecording

      // Self-heal if a previous IDLE broadcast was dropped or a prior start attempt failed silently.
      if (activeCallTriggeredRecording && !isActuallyRecording &&
        lastOffhookAtElapsedMs > 0L && (now - lastOffhookAtElapsedMs) >= STALE_TRIGGER_RECOVERY_MS
      ) {
        Log.w(TAG, "Resetting stale call-trigger flag before $source OFFHOOK")
        activeCallTriggeredRecording = false
      }

      if (activeCallTriggeredRecording || isActuallyRecording) {
        return
      }
      if (lastOffhookAtElapsedMs > 0L && (now - lastOffhookAtElapsedMs) < DEDUPE_WINDOW_MS) {
        return
      }
      lastOffhookAtElapsedMs = now

      val recentDial = prefs.consumeRecentDialIfFresh()
      val screenedCall = prefs.consumeDefaultCallDetails()
      val inferredDirection =
        when {
          recentDial != null -> CallDirection.OUTGOING
          lastSeenDirection == CallDirection.INCOMING -> CallDirection.INCOMING
          screenedCall != null && screenedCall.second.isNotBlank() ->
            CallDirection.safeValueOf(screenedCall.second)
          lastSeenDirection != null -> lastSeenDirection!!
          else -> CallDirection.OUTGOING
        }

      phoneNumber =
        when {
          recentDial != null -> recentDial.first
          lastRingingNumber.isNotBlank() && inferredDirection == CallDirection.INCOMING ->
            lastRingingNumber
          screenedCall != null && screenedCall.first.isNotBlank() -> screenedCall.first
          inferredDirection == CallDirection.INCOMING -> "ইনকামিং কল"
          else -> "ডিফল্ট কল"
        }

      val resolvedContact =
        recentDial?.second?.takeIf { it.isNotBlank() }
          ?: lastRingingContactName.takeIf { it.isNotBlank() }
          ?: screenedCall?.third?.takeIf { it.isNotBlank() }
          ?: CallDetailsResolver.resolveContactName(appCtx, phoneNumber)

      contactName = resolvedContact
      direction = inferredDirection
      lastSeenDirection = null
      lastRingingNumber = ""
      lastRingingContactName = ""

      usingDeviceRecorderFolder = canUseDeviceRecorderFolder(appCtx, prefs)
      activeCallTriggeredRecording = true
    }

    val filterDecision =
      CallRecordingFilterEvaluator.shouldRecordCall(
        config = prefs.getCallRecordingFilterConfig(),
        direction = direction,
        phoneNumber = phoneNumber,
        contactName = contactName,
      )
    if (!filterDecision.allowed) {
      synchronized(lock) {
        activeCallTriggeredRecording = false
      }
      Log.i(TAG, "Skipping auto call recording due to filter: ${filterDecision.reasonBn}")
      RecorderStateHolder.onStopped(filterDecision.reasonBn)
      return
    }

    if (usingDeviceRecorderFolder) {
      Log.d(TAG, "Built-in device call recorder mode active (verified SAF read grant); skipping mic capture")
      return
    }

    if (!CallSyncCallAccessibilityService.isBound()) {
      val listedInSettings = CallSyncCallAccessibilityService.isEnabledInSettings(appCtx)
      SyncNotificationHelper.notifyAccessibilityDropped(
        context = appCtx,
        wasListedInSettings = listedInSettings,
      )
    }

    Log.d(TAG, "Starting auto call recording via $source: $phoneNumber ($direction)")
    CallRecorderService.startRecording(
      context = appCtx,
      phoneNumber = phoneNumber,
      contactName = contactName,
      direction = direction,
    )
  }

  private fun canUseDeviceRecorderFolder(context: Context, prefs: LocalPrefsStore): Boolean {
    if (!prefs.preferDeviceRecorderOverMic || !prefs.autoImportDeviceCallFolder) return false
    val rawUri = prefs.deviceCallFolderUri.trim()
    if (rawUri.isBlank()) return false
    return try {
      val treeUri = Uri.parse(rawUri)
      val hasRead = DeviceCallFolderImporter.hasPersistedReadGrant(context, treeUri)
      if (!hasRead) {
        Log.w(TAG, "SAF read grant missing for built-in recorder folder; falling back to mic capture")
      }
      hasRead
    } catch (_: Exception) {
      false
    }
  }

  fun onIdle(context: Context, source: String) {
    val appCtx = context.applicationContext
    val shouldStop: Boolean
    synchronized(lock) {
      lastSeenDirection = null
      lastRingingNumber = ""
      lastRingingContactName = ""
      lastOffhookAtElapsedMs = 0L
      shouldStop = activeCallTriggeredRecording || RecorderStateHolder.state.value.activeRecording
      activeCallTriggeredRecording = false
    }
    if (shouldStop) {
      Log.d(TAG, "Stopping call recording on IDLE via $source")
      CallRecorderService.stopRecording(appCtx)
      DeviceCallFolderImporter.scheduleImportAfterCallEnd(appCtx)
    }
  }
}
