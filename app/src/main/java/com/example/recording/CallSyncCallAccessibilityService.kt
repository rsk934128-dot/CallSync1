package com.example.recording

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import com.example.model.CallRecordingFilterEvaluator

/**
 * Optional, user-consented AccessibilityService used solely to enable seamless automatic
 * background call recording on Android 10–15 without notification tap prompts and to prevent
 * Android's AudioPolicyManager from silencing microphone capture during MODE_IN_CALL.
 * Does not inspect or collect any screen content.
 */
class CallSyncCallAccessibilityService : AccessibilityService() {

  private var recordingEngine: CallRecordingEngine? = null

  override fun onServiceConnected() {
    super.onServiceConnected()
    activeInstance = this
    try {
      ensureNotificationChannel()
    } catch (_: Exception) {}
  }

  private fun getOrCreateEngine(): CallRecordingEngine {
    val existing = recordingEngine
    if (existing != null) return existing
    return CallRecordingEngine(this) {
      dismissRecordingNotification()
    }.also { recordingEngine = it }
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // Intentionally empty: window content retrieval is disabled; service exists only for call-audio eligibility.
  }

  override fun onInterrupt() {
    // No ongoing accessibility feedback to interrupt.
  }

  override fun onDestroy() {
    if (activeInstance === this) {
      activeInstance = null
    }
    dismissRecordingNotification()
    try {
      recordingEngine?.destroy()
    } catch (_: Exception) {}
    recordingEngine = null
    super.onDestroy()
  }

  fun startAutoCallRecording(
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ): Boolean {
    return try {
      if (direction != CallDirection.MANUAL) {
        val decision =
          CallRecordingFilterEvaluator.shouldRecordCall(
            config = LocalPrefsStore(this).getCallRecordingFilterConfig(),
            direction = direction,
            phoneNumber = phoneNumber,
            contactName = contactName,
          )
        if (!decision.allowed) {
          RecorderStateHolder.onStopped(decision.reasonBn)
          return false
        }
      }
      val hasMic =
        androidx.core.content.ContextCompat.checkSelfPermission(
          this,
          android.Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
      if (!hasMic) return false
      val engine = getOrCreateEngine()
      if (engine.isActiveOrPending) return true
      postActiveRecordingNotification(phoneNumber)
      engine.startSession(phoneNumber, contactName, direction)
      true
    } catch (_: Exception) {
      dismissRecordingNotification()
      false
    }
  }

  fun stopAutoCallRecording() {
    dismissRecordingNotification()
    recordingEngine?.stopAndPersist()
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.notification_channel_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun postActiveRecordingNotification(phoneNumber: String) {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    val openIntent =
      PendingIntent.getActivity(
        this,
        20,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val stopIntent =
      PendingIntent.getService(
        this,
        21,
        Intent(this, CallRecorderService::class.java).apply { action = CallRecorderService.ACTION_STOP },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val notification =
      NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
        .setContentTitle(getString(R.string.notification_recording_title))
        .setContentText("$phoneNumber • ${getString(R.string.notification_recording_text)}")
        .setOngoing(true)
        .setContentIntent(openIntent)
        .addAction(android.R.drawable.ic_media_pause, "থামান", stopIntent)
        .build()
    try {
      manager.notify(NOTIFICATION_ID, notification)
    } catch (_: Exception) {}
  }

  private fun dismissRecordingNotification() {
    try {
      getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    } catch (_: Exception) {}
  }

  companion object {
    private const val CHANNEL_ID = "callsync_recording_channel"
    private const val NOTIFICATION_ID = 4014

    @Volatile
    var activeInstance: CallSyncCallAccessibilityService? = null
      private set

    fun isBound(): Boolean = activeInstance != null

    fun isEnabled(context: Context): Boolean {
      if (activeInstance != null) return true
      return isEnabledInSettings(context)
    }

    fun isEnabledInSettings(context: Context): Boolean {
      val expectedComponent =
        ComponentName(context.applicationContext, CallSyncCallAccessibilityService::class.java)
      val enabledServices =
        try {
          Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
          )
        } catch (_: Exception) {
          null
        } ?: return false
      val splitter = TextUtils.SimpleStringSplitter(':')
      splitter.setString(enabledServices)
      while (splitter.hasNext()) {
        val comp = ComponentName.unflattenFromString(splitter.next())
        if (comp == expectedComponent) return true
      }
      return false
    }
  }
}
