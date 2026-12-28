package com.example.recording

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.AppCheckInitializer
import com.example.data.LocalPrefsStore
import com.example.model.BackupFrequency
import com.example.model.BackupNetworkPolicy
import com.example.model.BackupScheduleConfig
import com.example.model.BackupWorkStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Policy-compliant background sync worker powered by Jetpack WorkManager.
 * Automatically retries pending audio recordings and Firestore metadata/chunk uploads
 * whenever network connectivity is available or restored, even after process death or reboot.
 */
class PendingUploadSyncWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val ctx = applicationContext
    return try {
      AppCheckInitializer.configureAppCheck(ctx)
      PendingCloudUploadManager.refreshState(ctx)

      if (!PendingCloudUploadManager.hasPendingItems(ctx)) {
        return Result.success()
      }

      val signedInUser =
        try {
          Firebase.auth.currentUser
        } catch (_: Exception) {
          null
        }
      if (signedInUser == null) {
        Log.d(TAG, "No signed-in user yet; deferring pending uploads (attempt=$runAttemptCount)")
        return if (runAttemptCount < MAX_AUTH_RESTORE_RETRIES) Result.retry() else Result.success()
      }

      if (!PendingCloudUploadManager.isNetworkAvailable(ctx)) {
        Log.d(TAG, "Network unavailable; asking WorkManager to retry when connected")
        return Result.retry()
      }

      val forceRetry = inputData.getBoolean(KEY_FORCE_RETRY, false)
      val uploadedCount = PendingCloudUploadManager.flushPendingUploads(ctx, forceRetry = forceRetry)
      val remainingCount = PendingCloudUploadManager.pendingCountFlow.value
      val stillPending = PendingCloudUploadManager.hasPendingItems(ctx)
      val lastError = PendingCloudUploadManager.lastErrorFlow.value.orEmpty().take(240)
      val runStatus =
        when {
          uploadedCount > 0 && !stillPending -> "${uploadedCount}টি কল ব্যাকআপ সফল ✓"
          uploadedCount > 0 && stillPending -> "${uploadedCount}টি সফল, ${remainingCount}টি বাকি"
          stillPending && lastError.isNotBlank() -> "পুনরায় চেষ্টা অপেক্ষমাণ: ${lastError.take(60)}"
          stillPending -> "${remainingCount}টি কল অপেক্ষমাণ"
          else -> "সব কল আগেই সিঙ্কড ✓"
        }
      LocalPrefsStore(ctx).recordBackupWorkerRun(uploadedCount, runStatus)
      Log.i(
        TAG,
        "WorkManager sync pass finished: uploaded=$uploadedCount remaining=$remainingCount stillPending=$stillPending attempt=$runAttemptCount",
      )

      val output =
        workDataOf(
          KEY_UPLOADED_COUNT to uploadedCount,
          KEY_REMAINING_COUNT to remainingCount,
          KEY_LAST_ERROR to lastError,
        )

      if (stillPending && runAttemptCount < MAX_ONE_TIME_RETRIES) {
        Result.retry()
      } else {
        // Periodic worker remains scheduled according to user's backup schedule settings.
        Result.success(output)
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: Exception) {
      Log.w(TAG, "PendingUploadSyncWorker encountered transient error: ${e.message}")
      LocalPrefsStore(ctx).recordBackupWorkerRun(0, "অস্থায়ী ত্রুটি — পুনরায় চেষ্টা হবে")
      if (runAttemptCount < MAX_ONE_TIME_RETRIES) Result.retry() else Result.success()
    }
  }

  companion object {
    const val TAG = "PendingUploadSyncWorker"
    const val KEY_FORCE_RETRY = "force_retry"
    const val KEY_UPLOADED_COUNT = "uploaded_count"
    const val KEY_REMAINING_COUNT = "remaining_count"
    const val KEY_LAST_ERROR = "last_error"
    private const val MAX_ONE_TIME_RETRIES = 8
    private const val MAX_AUTH_RESTORE_RETRIES = 2
  }
}

object PendingUploadSyncScheduler {
  private const val TAG = "PendingUploadScheduler"
  const val UNIQUE_IMMEDIATE_WORK_NAME = "callsync_pending_upload_immediate"
  const val UNIQUE_PERIODIC_WORK_NAME = "callsync_pending_upload_periodic"

  private fun connectedConstraints(): Constraints =
    Constraints.Builder()
      .setRequiredNetworkType(NetworkType.CONNECTED)
      .build()

  private fun buildConstraints(
    networkPolicy: BackupNetworkPolicy,
    requireCharging: Boolean,
    requireBatteryNotLow: Boolean,
  ): Constraints =
    Constraints.Builder()
      .setRequiredNetworkType(
        if (networkPolicy == BackupNetworkPolicy.WIFI_ONLY) NetworkType.UNMETERED
        else NetworkType.CONNECTED,
      )
      .setRequiresCharging(requireCharging)
      .setRequiresBatteryNotLow(requireBatteryNotLow)
      .build()

  /**
   * Enqueues a network-constrained one-time sync pass with exponential backoff.
   * WorkManager executes it immediately when online or automatically the moment connectivity returns.
   */
  fun enqueueImmediateSync(
    context: Context,
    forceRetry: Boolean = false,
  ) {
    try {
      val appCtx = context.applicationContext
      val prefs = LocalPrefsStore(appCtx)
      // Explicit user-triggered retry always allows any connected network.
      val constraints =
        if (forceRetry) {
          connectedConstraints()
        } else {
          buildConstraints(
            networkPolicy = prefs.backupNetworkPolicy,
            requireCharging = false,
            requireBatteryNotLow = false,
          )
        }
      val request =
        OneTimeWorkRequestBuilder<PendingUploadSyncWorker>()
          .setConstraints(constraints)
          .setInputData(workDataOf(PendingUploadSyncWorker.KEY_FORCE_RETRY to forceRetry))
          .setBackoffCriteria(
            BackoffPolicy.EXPONENTIAL,
            ONE_TIME_BACKOFF_SECONDS,
            TimeUnit.SECONDS,
          )
          .addTag(UNIQUE_IMMEDIATE_WORK_NAME)
          .build()

      val policy = if (forceRetry) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
      WorkManager.getInstance(appCtx)
        .enqueueUniqueWork(UNIQUE_IMMEDIATE_WORK_NAME, policy, request)
    } catch (e: Exception) {
      Log.w(TAG, "Unable to enqueue immediate WorkManager sync: ${e.message}")
    }
  }

  private const val ONE_TIME_BACKOFF_SECONDS = 30L
  private const val PERIODIC_BACKOFF_MINUTES = 1L

  /**
   * Ensures the periodic background backup matches the user's persisted BackupScheduleConfig.
   * Called at app startup, boot, and after new recordings are queued.
   */
  fun ensurePeriodicSync(context: Context) {
    val config = LocalPrefsStore(context.applicationContext).getBackupScheduleConfig()
    applySchedule(context, config, replaceExisting = false)
  }

  /**
   * Applies the user's chosen backup frequency and constraints to WorkManager.
   * Cancels the periodic worker when MANUAL is selected.
   */
  fun applySchedule(
    context: Context,
    config: BackupScheduleConfig,
    replaceExisting: Boolean = true,
  ) {
    try {
      val appCtx = context.applicationContext
      val wm = WorkManager.getInstance(appCtx)
      if (config.frequency == BackupFrequency.MANUAL || config.frequency.intervalMinutes <= 0L) {
        wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
        return
      }
      val intervalMin = config.frequency.intervalMinutes.coerceAtLeast(15L)
      val constraints =
        buildConstraints(
          networkPolicy = config.networkPolicy,
          requireCharging = config.requireCharging,
          requireBatteryNotLow = config.requireBatteryNotLow,
        )
      val request =
        PeriodicWorkRequestBuilder<PendingUploadSyncWorker>(intervalMin, TimeUnit.MINUTES)
          .setConstraints(constraints)
          .setBackoffCriteria(
            BackoffPolicy.EXPONENTIAL,
            PERIODIC_BACKOFF_MINUTES,
            TimeUnit.MINUTES,
          )
          .addTag(UNIQUE_PERIODIC_WORK_NAME)
          .build()

      val policy =
        if (replaceExisting) ExistingPeriodicWorkPolicy.UPDATE
        else ExistingPeriodicWorkPolicy.KEEP
      wm.enqueueUniquePeriodicWork(UNIQUE_PERIODIC_WORK_NAME, policy, request)
    } catch (e: Exception) {
      Log.w(TAG, "Unable to schedule periodic WorkManager sync: ${e.message}")
    }
  }

  fun observePeriodicWorkStatus(context: Context): Flow<BackupWorkStatus> {
    return try {
      WorkManager.getInstance(context.applicationContext)
        .getWorkInfosForUniqueWorkFlow(UNIQUE_PERIODIC_WORK_NAME)
        .map { infos ->
          val active =
            infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
              ?: infos.firstOrNull { it.state == WorkInfo.State.ENQUEUED }
              ?: infos.firstOrNull { it.state == WorkInfo.State.BLOCKED }
              ?: infos.firstOrNull()
          if (active == null) {
            BackupWorkStatus(stateLabelBn = "শিডিউল বন্ধ", isEnqueued = false, isRunning = false)
          } else {
            val stateLabel =
              when (active.state) {
                WorkInfo.State.ENQUEUED -> "শিডিউল সক্রিয়"
                WorkInfo.State.RUNNING -> "ব্যাকআপ চলছে..."
                WorkInfo.State.BLOCKED -> "শর্ত অপেক্ষমাণ"
                WorkInfo.State.SUCCEEDED -> "সম্পন্ন"
                WorkInfo.State.FAILED -> "ব্যর্থ (রিট্রাই)"
                WorkInfo.State.CANCELLED -> "বাতিল"
              }
            val nextMs =
              if (active.state == WorkInfo.State.ENQUEUED && active.nextScheduleTimeMillis != Long.MAX_VALUE) {
                active.nextScheduleTimeMillis.coerceAtLeast(0L)
              } else {
                0L
              }
            BackupWorkStatus(
              stateLabelBn = stateLabel,
              isEnqueued = active.state == WorkInfo.State.ENQUEUED || active.state == WorkInfo.State.RUNNING,
              isRunning = active.state == WorkInfo.State.RUNNING,
              nextRunAtEpochMs = nextMs,
              runAttemptCount = active.runAttemptCount,
            )
          }
        }
    } catch (e: Exception) {
      Log.w(TAG, "Unable to observe WorkManager status: ${e.message}")
      flowOf(BackupWorkStatus(stateLabelBn = "অজানা"))
    }
  }
}
