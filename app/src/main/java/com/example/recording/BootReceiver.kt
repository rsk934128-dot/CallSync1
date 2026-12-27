package com.example.recording

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val action = intent.action ?: return
    if (SUPPORTED_ACTIONS.contains(action)) {
      PendingUploadSyncScheduler.ensurePeriodicSync(context)
      StorageCleanupScheduler.syncSchedule(context)
      if (PendingCloudUploadManager.hasPendingItems(context)) {
        PendingUploadSyncScheduler.enqueueImmediateSync(context)
      }
      try {
        CallMonitorService.start(context)
      } catch (e: Exception) {
        Log.w("BootReceiver", "Could not restart CallMonitorService on $action: ${e.message}")
      }
    }
  }

  private companion object {
    val SUPPORTED_ACTIONS =
      setOf(
        Intent.ACTION_BOOT_COMPLETED,
        Intent.ACTION_MY_PACKAGE_REPLACED,
        "android.intent.action.QUICKBOOT_POWERON",
        "com.htc.intent.action.QUICKBOOT_POWERON",
      )
  }
}
