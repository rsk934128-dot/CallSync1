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
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.AppCheckInitializer
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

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
        Log.d(TAG, "No signed-in user; deferring pending uploads until authentication")
        return Result.success()
      }

      if (!PendingCloudUploadManager.isNetworkAvailable(ctx)) {
        Log.d(TAG, "Network unavailable; asking WorkManager to retry when connected")
        return Result.retry()
      }

      val forceRetry = inputData.getBoolean(KEY_FORCE_RETRY, false)
      val uploadedCount = PendingCloudUploadManager.flushPendingUploads(ctx, forceRetry = forceRetry)
      val stillPending = PendingCloudUploadManager.hasPendingItems(ctx)
      Log.i(TAG, "WorkManager sync pass finished: uploaded=$uploadedCount stillPending=$stillPending attempt=$runAttemptCount")

      if (stillPending && runAttemptCount < MAX_ONE_TIME_RETRIES) {
        Result.retry()
      } else {
        // Periodic 15-minute worker remains scheduled as a continuous safety net.
        Result.success()
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: Exception) {
      Log.w(TAG, "PendingUploadSyncWorker encountered transient error: ${e.message}")
      if (runAttemptCount < MAX_ONE_TIME_RETRIES) Result.retry() else Result.success()
    }
  }

  companion object {
    const val TAG = "PendingUploadSyncWorker"
    const val KEY_FORCE_RETRY = "force_retry"
    private const val MAX_ONE_TIME_RETRIES = 8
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
      val request =
        OneTimeWorkRequestBuilder<PendingUploadSyncWorker>()
          .setConstraints(connectedConstraints())
          .setInputData(workDataOf(PendingUploadSyncWorker.KEY_FORCE_RETRY to forceRetry))
          .setBackoffCriteria(
            BackoffPolicy.EXPONENTIAL,
            30L,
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

  /**
   * Ensures a durable 15-minute periodic sweep is scheduled with WorkManager whenever
   * the device has network connectivity, surviving app kills and device reboots.
   */
  fun ensurePeriodicSync(context: Context) {
    try {
      val appCtx = context.applicationContext
      val request =
        PeriodicWorkRequestBuilder<PendingUploadSyncWorker>(15L, TimeUnit.MINUTES)
          .setConstraints(connectedConstraints())
          .setBackoffCriteria(
            BackoffPolicy.EXPONENTIAL,
            1L,
            TimeUnit.MINUTES,
          )
          .addTag(UNIQUE_PERIODIC_WORK_NAME)
          .build()

      WorkManager.getInstance(appCtx)
        .enqueueUniquePeriodicWork(
          UNIQUE_PERIODIC_WORK_NAME,
          ExistingPeriodicWorkPolicy.KEEP,
          request,
        )
    } catch (e: Exception) {
      Log.w(TAG, "Unable to schedule periodic WorkManager sync: ${e.message}")
    }
  }
}
