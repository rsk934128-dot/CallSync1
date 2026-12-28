package com.example.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppCheckInitializer
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import com.example.model.CallRecordingFilterEvaluator

class CallRecorderService : Service() {

  private var recordingEngine: CallRecordingEngine? = null

  override fun onCreate() {
    super.onCreate()
    activeInstance = this
    AppCheckInitializer.configureAppCheck(this)
    ensureNotificationChannel()
    recordingEngine =
      CallRecordingEngine(this) {
        isSessionPendingOrActive = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
      }
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    return when (intent?.action) {
      ACTION_START -> {
        val number = intent.getStringExtra(EXTRA_PHONE_NUMBER).orEmpty().ifBlank { "ফোন কল" }
        val name = intent.getStringExtra(EXTRA_CONTACT_NAME).orEmpty()
        val direction = CallDirection.safeValueOf(intent.getStringExtra(EXTRA_CALL_DIRECTION))
        if (startRecordingFlow(number, name, direction)) START_STICKY else START_NOT_STICKY
      }
      ACTION_STOP -> {
        CallSyncCallAccessibilityService.activeInstance?.stopAutoCallRecording()
        recordingEngine?.stopAndPersist()
        START_NOT_STICKY
      }
      else -> START_NOT_STICKY
    }
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    // Keep active call recording running even if user swipes the app from Recents.
    super.onTaskRemoved(rootIntent)
  }

  private fun startRecordingFlow(
    phoneNumber: String,
    contactName: String,
    direction: CallDirection,
  ): Boolean {
    val engine = recordingEngine ?: return false
    if (engine.isActiveOrPending || isSessionPendingOrActive) return true

    if (direction != CallDirection.MANUAL) {
      val filterDecision =
        CallRecordingFilterEvaluator.shouldRecordCall(
          config = LocalPrefsStore(this).getCallRecordingFilterConfig(),
          direction = direction,
          phoneNumber = phoneNumber,
          contactName = contactName,
        )
      if (!filterDecision.allowed) {
        Log.i(TAG, "CallRecorderService skipped filtered call: ${filterDecision.reasonBn}")
        RecorderStateHolder.onStopped(filterDecision.reasonBn)
        stopSelf()
        return false
      }
    }

    val hasMicPermission =
      ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasMicPermission) {
      RecorderStateHolder.onStopped("মাইক্রোফোন অনুমতি দেওয়া হয়নি")
      stopSelf()
      return false
    }

    val notification = buildRecordingNotification(phoneNumber)
    val foregroundStarted =
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
          )
        } else {
          startForeground(NOTIFICATION_ID, notification)
        }
        true
      } catch (e: Exception) {
        Log.w(TAG, "Background microphone FGS blocked by OS: ${e.message}")
        false
      }

    if (!foregroundStarted) {
      // Fallback: if Accessibility Voice Helper is active, let it host the capture seamlessly.
      if (direction != CallDirection.MANUAL &&
        CallSyncCallAccessibilityService.activeInstance?.startAutoCallRecording(
          phoneNumber,
          contactName,
          direction,
        ) == true
      ) {
        stopSelf()
        return false
      }
      postTapToRecordNotification(this, phoneNumber, contactName, direction)
      RecorderStateHolder.onStopped("ব্যাকগ্রাউন্ড অটো-রেকর্ড চালু করতে 'কল অডিও সহায়ক (Accessibility)' সক্রিয় করুন অথবা নোটিফিকেশনে ট্যাপ করুন")
      stopSelf()
      return false
    }

    getSystemService(NotificationManager::class.java)?.cancel(TAP_PROMPT_NOTIFICATION_ID)
    isSessionPendingOrActive = true
    engine.startSession(phoneNumber, contactName, direction)
    return true
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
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

  private fun buildRecordingNotification(phoneNumber: String): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, CallRecorderService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentTitle(getString(R.string.notification_recording_title))
      .setContentText("$phoneNumber • ${getString(R.string.notification_recording_text)}")
      .setOngoing(true)
      .setContentIntent(openIntent)
      .addAction(android.R.drawable.ic_media_pause, "থামান", stopIntent)
      .build()
  }

  override fun onDestroy() {
    if (activeInstance === this) {
      activeInstance = null
    }
    isSessionPendingOrActive = false
    recordingEngine?.destroy()
    recordingEngine = null
    super.onDestroy()
  }

  companion object {
    private const val TAG = "CallRecorderService"
    private const val CHANNEL_ID = "callsync_recording_channel"
    private const val NOTIFICATION_ID = 4012

    @Volatile private var isSessionPendingOrActive: Boolean = false
    @Volatile private var activeInstance: CallRecorderService? = null

    const val ACTION_START = "com.example.recording.ACTION_START"
    const val ACTION_STOP = "com.example.recording.ACTION_STOP"
    const val EXTRA_PHONE_NUMBER = "extra_phone_number"
    const val EXTRA_CONTACT_NAME = "extra_contact_name"
    const val EXTRA_CALL_DIRECTION = "extra_call_direction"
    const val EXTRA_AUTO_START_FROM_NOTIF = "extra_auto_start_from_notif"
    private const val TAP_PROMPT_NOTIFICATION_ID = 4013

    fun startRecording(
      context: Context,
      phoneNumber: String,
      contactName: String = "",
      direction: CallDirection = CallDirection.MANUAL,
    ) {
      val appCtx = context.applicationContext

      // When Accessibility Voice Helper is active for an incoming/outgoing phone call, host the
      // recording inside it directly: bypasses Android 14+ background microphone FGS restrictions
      // AND prevents Android's AudioPolicyManager from silencing microphone audio during MODE_IN_CALL.
      if (direction != CallDirection.MANUAL &&
        CallSyncCallAccessibilityService.activeInstance?.startAutoCallRecording(
          phoneNumber = phoneNumber,
          contactName = contactName,
          direction = direction,
        ) == true
      ) {
        return
      }

      val intent =
        Intent(appCtx, CallRecorderService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_PHONE_NUMBER, phoneNumber)
          putExtra(EXTRA_CONTACT_NAME, contactName)
          putExtra(EXTRA_CALL_DIRECTION, direction.name)
        }
      try {
        ContextCompat.startForegroundService(appCtx, intent)
      } catch (e: Exception) {
        Log.w(TAG, "startForegroundService failed from background: ${e.message}")
        if (direction != CallDirection.MANUAL &&
          CallSyncCallAccessibilityService.activeInstance?.startAutoCallRecording(
            phoneNumber = phoneNumber,
            contactName = contactName,
            direction = direction,
          ) == true
        ) {
          return
        }
        CallMonitorService.start(appCtx)
        postTapToRecordNotification(appCtx, phoneNumber, contactName, direction)
      }
    }

    fun stopRecording(context: Context) {
      val appCtx = context.applicationContext
      val manager = appCtx.getSystemService(NotificationManager::class.java)
      manager?.cancel(TAP_PROMPT_NOTIFICATION_ID)

      // Stop Accessibility-hosted session if one is running.
      CallSyncCallAccessibilityService.activeInstance?.stopAutoCallRecording()

      if (!isSessionPendingOrActive && !RecorderStateHolder.state.value.activeRecording) return
      val serviceInstance = activeInstance
      if (serviceInstance != null) {
        serviceInstance.recordingEngine?.stopAndPersist()
        return
      }
      val intent =
        Intent(appCtx, CallRecorderService::class.java).apply {
          action = ACTION_STOP
        }
      try {
        appCtx.startService(intent)
      } catch (e: Exception) {
        Log.w(TAG, "stopRecording startService skipped: ${e.message}")
      }
    }

    private fun postTapToRecordNotification(
      context: Context,
      phoneNumber: String,
      contactName: String,
      direction: CallDirection,
    ) {
      val hasPostNotif =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
      if (!hasPostNotif) return

      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
          )
        manager.createNotificationChannel(channel)
      }

      val tapIntent =
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
          putExtra(EXTRA_AUTO_START_FROM_NOTIF, true)
          putExtra(EXTRA_PHONE_NUMBER, phoneNumber)
          putExtra(EXTRA_CONTACT_NAME, contactName)
          putExtra(EXTRA_CALL_DIRECTION, direction.name)
        }
      val pendingIntent =
        PendingIntent.getActivity(
          context,
          4013,
          tapIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
          .setSmallIcon(android.R.drawable.ic_btn_speak_now)
          .setContentTitle(context.getString(R.string.notification_tap_record_title))
          .setContentText("$phoneNumber • ${context.getString(R.string.notification_tap_record_text)}")
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .setAutoCancel(true)
          .setContentIntent(pendingIntent)
          .build()

      manager.notify(TAP_PROMPT_NOTIFICATION_ID, notification)
    }
  }
}
