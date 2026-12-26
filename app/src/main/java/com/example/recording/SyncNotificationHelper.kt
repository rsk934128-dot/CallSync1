package com.example.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import java.util.Locale

/**
 * Posts rich, styled Android notifications when call recordings reach the Cloud Vault / Website,
 * even when the CallSync UI app is closed (triggered from background CallMonitorService or
 * PendingCloudUploadManager).
 */
object SyncNotificationHelper {
  const val SYNC_CHANNEL_ID = "callsync_website_sync_channel"
  const val HEALTH_CHANNEL_ID = "callsync_health_alert_channel"
  const val EXTRA_OPEN_TAB = "extra_open_tab"
  const val EXTRA_RECORDING_ID = "extra_recording_id"
  const val TAB_RECORDINGS = "recordings"

  private const val DEFAULT_WEBSITE_VAULT_URL = "https://callsync-ten.vercel.app/#cloud-vault"
  private const val EMERALD_ACCENT_ARGB = 0xFF10B981.toInt()
  private const val AMBER_ACCENT_ARGB = 0xFFF59E0B.toInt()
  private const val BATCH_NOTIFICATION_ID = 5001
  private const val TEST_NOTIFICATION_ID = 5002
  private const val TEST_BATCH_NOTIFICATION_ID = 5003
  private const val ACCESSIBILITY_ALERT_NOTIFICATION_ID = 5010
  private const val SILENT_CALL_ALERT_NOTIFICATION_ID = 5011
  private const val ACCESSIBILITY_ALERT_THROTTLE_MS = 10 * 60 * 1000L

  fun hasNotificationPermission(context: Context): Boolean {
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
  }

  fun ensureSyncChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      val existing = manager.getNotificationChannel(SYNC_CHANNEL_ID)
      if (existing != null) return

      val channel =
        NotificationChannel(
            SYNC_CHANNEL_ID,
            context.getString(R.string.notification_sync_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
          )
          .apply {
            description = context.getString(R.string.notification_sync_channel_desc)
            enableLights(true)
            lightColor = EMERALD_ACCENT_ARGB
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 140L, 80L, 180L)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
          }
      manager.createNotificationChannel(channel)
    }
  }

  private fun ensureHealthChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      if (manager.getNotificationChannel(HEALTH_CHANNEL_ID) != null) return
      val channel =
        NotificationChannel(
          HEALTH_CHANNEL_ID,
          "কল রেকর্ডিং স্বাস্থ্য সতর্কতা",
          NotificationManager.IMPORTANCE_HIGH,
        ).apply {
          description = "Accessibility বন্ধ হয়ে গেলে বা কল অডিও নীরব থাকলে সতর্কতা দেয়।"
          enableLights(true)
          lightColor = AMBER_ACCENT_ARGB
          enableVibration(true)
          setShowBadge(true)
        }
      manager.createNotificationChannel(channel)
    }
  }

  fun notifyAccessibilityDropped(
    context: Context,
    wasListedInSettings: Boolean,
  ) {
    val appCtx = context.applicationContext
    if (!hasNotificationPermission(appCtx)) return
    val prefs = LocalPrefsStore(appCtx)
    val now = System.currentTimeMillis()
    if (now - prefs.lastAccessibilityAlertEpochMs < ACCESSIBILITY_ALERT_THROTTLE_MS) return
    prefs.lastAccessibilityAlertEpochMs = now

    ensureHealthChannel(appCtx)
    val manager = appCtx.getSystemService(NotificationManager::class.java) ?: return

    val title =
      if (wasListedInSettings) "CallSync Accessibility বন্ধ হয়ে গেছে"
      else "কল অডিও সহায়ক (Accessibility) চালু নেই"
    val shortText =
      if (wasListedInSettings) "সেটিংস থেকে CallSync সুইচ Off → On করে Auto-Launch চালু করুন"
      else "স্পষ্ট কল রেকর্ডের জন্য Accessibility চালু করুন অথবা ফোল্ডার সিঙ্ক ব্যবহার করুন"

    val openAccessibility =
      Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val openAccPending =
      PendingIntent.getActivity(
        appCtx,
        ACCESSIBILITY_ALERT_NOTIFICATION_ID,
        openAccessibility,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val openAppPending =
      PendingIntent.getActivity(
        appCtx,
        ACCESSIBILITY_ALERT_NOTIFICATION_ID + 1,
        Intent(appCtx, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(appCtx, HEALTH_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_warning)
        .setColor(AMBER_ACCENT_ARGB)
        .setContentTitle(title)
        .setContentText(shortText)
        .setStyle(NotificationCompat.BigTextStyle().bigText(shortText).setBigContentTitle(title))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setAutoCancel(true)
        .setContentIntent(openAppPending)
        .addAction(android.R.drawable.ic_menu_preferences, "Accessibility খুলুন", openAccPending)
        .build()

    manager.notify(ACCESSIBILITY_ALERT_NOTIFICATION_ID, notification)
  }

  fun notifySilentRecordingDetected(
    context: Context,
    phoneNumber: String,
    durationSeconds: Long,
    accessibilityBound: Boolean,
    accessibilityInSettings: Boolean,
    silencedSummary: String,
  ) {
    val appCtx = context.applicationContext
    if (!hasNotificationPermission(appCtx)) return
    ensureHealthChannel(appCtx)
    val manager = appCtx.getSystemService(NotificationManager::class.java) ?: return

    val callerLabel = phoneNumber.trim().ifBlank { "সর্বশেষ কল" }
    val title = "কল অডিও নীরব ছিল (${formatDuration(durationSeconds)})"
    val detail =
      when {
        !accessibilityBound && accessibilityInSettings ->
          "$callerLabel: OS ব্যাকগ্রাউন্ডে Accessibility বন্ধ করেছিল। সেটিংসে Off→On করুন ও Auto-Launch দিন।"
        !accessibilityBound ->
          "$callerLabel: Accessibility চালু নেই। স্পষ্ট রেকর্ডের জন্য এটি চালু করুন বা নিজস্ব রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন।"
        silencedSummary.isNotBlank() ->
          "$callerLabel: ফোনের সিস্টেম মাইক মিউট করেছে ($silencedSummary)। নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করুন।"
        else ->
          "$callerLabel: অডিও সিগন্যাল খুব কম ছিল। কল চলাকালে স্পিকার ব্যবহার করুন বা মাইক টেস্ট চালান।"
      }

    val openAppPending =
      PendingIntent.getActivity(
        appCtx,
        SILENT_CALL_ALERT_NOTIFICATION_ID,
        Intent(appCtx, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
          putExtra(EXTRA_OPEN_TAB, TAB_RECORDINGS)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(appCtx, HEALTH_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_warning)
        .setColor(AMBER_ACCENT_ARGB)
        .setContentTitle(title)
        .setContentText(detail)
        .setStyle(NotificationCompat.BigTextStyle().bigText(detail).setBigContentTitle(title))
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setCategory(NotificationCompat.CATEGORY_STATUS)
        .setAutoCancel(true)
        .setContentIntent(openAppPending)
        .build()

    manager.notify(SILENT_CALL_ALERT_NOTIFICATION_ID, notification)
  }

  fun notifyRecordingReachedWebsite(
    context: Context,
    recordingId: String,
    contactName: String,
    phoneNumber: String,
    callDirection: String,
    durationSeconds: Long,
    deviceName: String,
    viaWebhook: Boolean,
  ) {
    if (recordingId.isBlank()) return
    val appCtx = context.applicationContext
    val prefs = LocalPrefsStore(appCtx)
    if (!prefs.notifyOnWebsiteSync) return
    if (!hasNotificationPermission(appCtx)) return
    if (prefs.hasNotifiedRecordingId(recordingId)) return

    prefs.markRecordingIdNotified(recordingId)
    ensureSyncChannel(appCtx)
    val manager = appCtx.getSystemService(NotificationManager::class.java) ?: return

    val title =
      if (viaWebhook) "ওয়েবসাইটে নতুন রেকর্ড পৌঁছেছে ✓"
      else "ক্লাউড ভল্টে নতুন রেকর্ড পৌঁছেছে ✓"

    val cleanContact = contactName.trim()
    val cleanPhone = phoneNumber.trim()
    val callerSummary =
      when {
        cleanContact.isNotEmpty() && cleanPhone.isNotEmpty() && cleanContact != cleanPhone ->
          "$cleanContact ($cleanPhone)"
        cleanContact.isNotEmpty() -> cleanContact
        cleanPhone.isNotEmpty() -> cleanPhone
        else -> "অজানা নম্বর"
      }

    val dirLabel = CallDirection.safeValueOf(callDirection).labelBn
    val durationLabel = formatDuration(durationSeconds)
    val devLabel = deviceName.trim().ifBlank { DeviceIdentityManager.getDeviceName(appCtx) }

    val shortText = "$callerSummary • $durationLabel • ওয়েব ভল্টে প্রস্তুত"
    val expandedText =
      "$callerSummary • $dirLabel ($durationLabel)\nডিভাইস: $devLabel\nওয়েবসাইট ও ক্লাউড ভল্টে শুনতে বা Excel/CSV এক্সপোর্ট করতে ট্যাপ করুন।"

    val notifId = 5100 + (recordingId.hashCode() and 0x0FFF)
    val builder =
      buildStyledBuilder(
        context = appCtx,
        title = title,
        shortText = shortText,
        expandedText = expandedText,
        recordingId = recordingId,
        requestCodeBase = notifId,
        webhookUrl = prefs.webhookUrl,
      )
    manager.notify(notifId, builder.build())
  }

  fun notifyBatchUploadedToWebsite(
    context: Context,
    recordingIds: List<String>,
    latestCallerLabel: String,
    viaWebhook: Boolean,
    batchId: String = "",
    totalDurationSeconds: Long = 0L,
    sourceDeviceName: String = "",
    targetDeviceCount: Int = 0,
  ) {
    if (recordingIds.isEmpty() && batchId.isBlank()) return
    val appCtx = context.applicationContext
    val prefs = LocalPrefsStore(appCtx)
    val batchDedupKey = batchId.trim().takeIf { it.isNotBlank() }?.let { "batch_$it" }
    if (batchDedupKey != null && prefs.hasNotifiedRecordingId(batchDedupKey)) return

    if (batchDedupKey != null) {
      prefs.markRecordingIdNotified(batchDedupKey)
    }
    recordingIds.forEach { recId ->
      if (recId.isNotBlank()) prefs.markRecordingIdNotified(recId)
    }
    if (!prefs.notifyOnWebsiteSync) return
    if (!hasNotificationPermission(appCtx)) return

    ensureSyncChannel(appCtx)
    val manager = appCtx.getSystemService(NotificationManager::class.java) ?: return

    val count = maxOf(recordingIds.size, 1)
    val title =
      if (viaWebhook) "${count}টি নতুন রেকর্ড ওয়েবসাইটে পৌঁছেছে ✓"
      else "${count}টি নতুন রেকর্ড ক্লাউড ভল্টে পৌঁছেছে ✓"
    val durPart =
      if (totalDurationSeconds > 0L) " • মোট সময়: ${formatDuration(totalDurationSeconds)}"
      else ""
    val devPart =
      sourceDeviceName.trim().takeIf { it.isNotBlank() }?.let { "\nডিভাইস: $it" } ?: ""
    val deviceReachPart =
      if (targetDeviceCount > 1) "\nক্লাউড ভল্টের ${targetDeviceCount}টি সংযুক্ত ডিভাইসে সিঙ্ক হয়েছে ✓"
      else ""
    val callerText = latestCallerLabel.trim().ifBlank { "কল রেকর্ডিং" }
    val shortText = "সর্বশেষ: $callerText$durPart • ওয়েবসাইটে সিঙ্ক হয়েছে"
    val expandedText =
      "অফলাইন বা ব্যাকগ্রাউন্ডে থাকা মোট ${count}টি কল রেকর্ডিং সফলভাবে ওয়েবসাইটে পৌঁছেছে।\nসর্বশেষ কল: $callerText$durPart$devPart$deviceReachPart"

    val notifId =
      if (batchId.isNotBlank()) BATCH_NOTIFICATION_ID + (batchId.hashCode() and 0x0FFF)
      else BATCH_NOTIFICATION_ID

    val builder =
      buildStyledBuilder(
        context = appCtx,
        title = title,
        shortText = shortText,
        expandedText = expandedText,
        recordingId = recordingIds.lastOrNull().orEmpty(),
        requestCodeBase = notifId,
        webhookUrl = prefs.webhookUrl,
      )
    manager.notify(notifId, builder.build())
  }

  fun sendTestSyncNotification(context: Context): Boolean {
    val appCtx = context.applicationContext
    if (!hasNotificationPermission(appCtx)) return false
    val prefs = LocalPrefsStore(appCtx)
    ensureSyncChannel(appCtx)
    val manager = appCtx.getSystemService(NotificationManager::class.java) ?: return false

    val builder =
      buildStyledBuilder(
        context = appCtx,
        title = "CallSync ওয়েবসাইট নোটিফিকেশন সক্রিয় ✓",
        shortText = "অ্যাপ বন্ধ থাকলেও নতুন রেকর্ড ওয়েবসাইটে পৌঁছালে নোটিফিকেশন আসবে",
        expandedText =
          "আপনার কল রেকর্ডিং ওয়েবসাইটে পৌঁছানোর সাথে সাথেই লক-স্ক্রিন ও স্ট্যাটাস বারে এভাবে রিয়েল-টাইম নোটিফিকেশন দেখাবে।",
        recordingId = "",
        requestCodeBase = TEST_NOTIFICATION_ID,
        webhookUrl = prefs.webhookUrl,
      )
    manager.notify(TEST_NOTIFICATION_ID, builder.build())
    return true
  }

  fun sendTestBatchSyncNotification(
    context: Context,
    connectedDeviceCount: Int,
  ): Boolean {
    val appCtx = context.applicationContext
    if (!hasNotificationPermission(appCtx)) return false
    val prefs = LocalPrefsStore(appCtx)
    ensureSyncChannel(appCtx)
    val manager = appCtx.getSystemService(NotificationManager::class.java) ?: return false

    val deviceScope =
      if (connectedDeviceCount > 0) {
        "ক্লাউড ভল্টের ${connectedDeviceCount}টি সংযুক্ত ডিভাইস ও ব্রাউজারে ব্যাচ পুশ পাঠানো হয়েছে ✓"
      } else {
        "ক্লাউড ভল্টের সব সংযুক্ত ডিভাইস ও ব্রাউজারে ব্যাচ পুশ পাঠানো হয়েছে ✓"
      }

    val builder =
      buildStyledBuilder(
        context = appCtx,
        title = "CallSync ব্যাচ পুশ সক্রিয় (২+ রেকর্ডিং সিঙ্ক) ✓",
        shortText = deviceScope,
        expandedText =
          "অফলাইন বা একসাথে একাধিক রেকর্ডিং সিঙ্ক হলে আলাদা আলাদা অ্যালার্ট না পাঠিয়ে সব ডিভাইসে এভাবে একটি সম্মিলিত ব্যাচ নোটিফিকেশন পাঠানো হবে।\n$deviceScope",
        recordingId = "",
        requestCodeBase = TEST_BATCH_NOTIFICATION_ID,
        webhookUrl = prefs.webhookUrl,
      )
    manager.notify(TEST_BATCH_NOTIFICATION_ID, builder.build())
    return true
  }

  private fun buildStyledBuilder(
    context: Context,
    title: String,
    shortText: String,
    expandedText: String,
    recordingId: String,
    requestCodeBase: Int,
    webhookUrl: String,
  ): NotificationCompat.Builder {
    val openAppIntent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_OPEN_TAB, TAB_RECORDINGS)
        if (recordingId.isNotBlank()) {
          putExtra(EXTRA_RECORDING_ID, recordingId)
        }
      }
    val openAppPending =
      PendingIntent.getActivity(
        context,
        requestCodeBase,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val vaultUrl = resolveWebsiteVaultUrl(webhookUrl)
    val openWebIntent =
      Intent(Intent.ACTION_VIEW, Uri.parse(vaultUrl)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val openWebPending =
      PendingIntent.getActivity(
        context,
        requestCodeBase + 10000,
        openWebIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(context, SYNC_CHANNEL_ID)
      .setSmallIcon(android.R.drawable.stat_sys_upload_done)
      .setColor(EMERALD_ACCENT_ARGB)
      .setContentTitle(title)
      .setContentText(shortText)
      .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText).setBigContentTitle(title))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setAutoCancel(true)
      .setContentIntent(openAppPending)
      .addAction(android.R.drawable.ic_menu_view, "ওয়েব ভল্ট খুলুন", openWebPending)
  }

  fun resolveWebsiteVaultUrl(webhookUrl: String): String {
    val trimmed = webhookUrl.trim()
    if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
      return try {
        val uri = Uri.parse(trimmed)
        val scheme = uri.scheme
        val authority = uri.encodedAuthority
        if (!scheme.isNullOrBlank() && !authority.isNullOrBlank()) {
          "$scheme://$authority/#cloud-vault"
        } else {
          DEFAULT_WEBSITE_VAULT_URL
        }
      } catch (_: Exception) {
        DEFAULT_WEBSITE_VAULT_URL
      }
    }
    return DEFAULT_WEBSITE_VAULT_URL
  }

  private fun formatDuration(seconds: Long): String {
    val total = seconds.coerceAtLeast(0L)
    val hrs = total / 3600L
    val mins = (total % 3600L) / 60L
    val secs = total % 60L
    return if (hrs > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
      String.format(Locale.US, "%02d:%02d", mins, secs)
    }
  }
}
