package com.example.recording

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.AppCheckInitializer
import com.example.data.FirestoreIndexVerifier
import com.example.data.LocalPrefsStore
import com.example.model.CallRecording
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Policy-compliant daily background storage cleanup worker powered by Jetpack WorkManager.
 * Automatically purges unstarred local call recording files older than 30 days to free up
 * device storage while strictly protecting starred calls, unsynced upload queue items, and
 * cloud backups.
 */
class StorageCleanupWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val ctx = applicationContext
    return try {
      val prefs = LocalPrefsStore(ctx)
      if (!prefs.autoDeleteUnstarredAfter30Days) {
        Log.d(TAG, "Auto 30-day storage cleanup is disabled; skipping sweep")
        return Result.success()
      }

      // Always hydrate pending upload queue from disk so unsynced files are protected.
      PendingCloudUploadManager.refreshState(ctx)

      var userId = ""
      var recordings: List<CallRecording> = emptyList()
      var loadedFromFirestore = false

      if (AppCheckInitializer.isFirebaseInitialized(ctx)) {
        AppCheckInitializer.configureAppCheck(ctx)
        val user =
          try {
            Firebase.auth.currentUser
          } catch (_: Exception) {
            null
          }
        if (user != null) {
          userId = user.uid
          val fetched = fetchRecordingsForSafety(ctx, user.uid)
          if (fetched != null) {
            recordings = fetched
            loadedFromFirestore = true
          }
        }
      }

      val res =
        StorageCleanupManager.cleanupExpiredUnstarredLocalFiles(
          context = ctx,
          userId = userId,
          recordings = recordings,
          retentionDays = StorageCleanupManager.DEFAULT_RETENTION_DAYS,
          activeRecordingId = null,
          allowOrphanVaultPurge = loadedFromFirestore,
        )
      Log.i(
        TAG,
        "Daily 30-day storage cleanup finished: deleted=${res.deletedCount} freedBytes=${res.freedBytes} firestoreLoaded=$loadedFromFirestore",
      )
      Result.success()
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: Exception) {
      Log.w(TAG, "StorageCleanupWorker failed: ${e.message}")
      Result.success()
    }
  }

  private suspend fun fetchRecordingsForSafety(
    context: Context,
    userId: String,
  ): List<CallRecording>? {
    return try {
      val db =
        FirebaseFirestore.getInstance(
          context.applicationContext.getString(R.string.firestore_database_id)
        )
      val col = db.collection("users").document(userId).collection("recordings")
      val primaryQuery =
        if (FirestoreIndexVerifier.shouldUseFallback(FirestoreIndexVerifier.KEY_RECORDINGS_TIMELINE)) {
          col.limit(MAX_SAFETY_FETCH_DOCS)
        } else {
          col.orderBy("createdAt", Query.Direction.DESCENDING).limit(MAX_SAFETY_FETCH_DOCS)
        }
      val snap =
        try {
          withTimeoutOrNull(12_000L) { primaryQuery.get(Source.SERVER).await() }
        } catch (ce: CancellationException) {
          throw ce
        } catch (queryErr: Exception) {
          if (FirestoreIndexVerifier.isMissingIndexError(queryErr)) {
            FirestoreIndexVerifier.markFallbackRequired(
              FirestoreIndexVerifier.KEY_RECORDINGS_TIMELINE,
              queryErr.message,
            )
            withTimeoutOrNull(10_000L) { col.limit(MAX_SAFETY_FETCH_DOCS).get(Source.SERVER).await() }
          } else {
            throw queryErr
          }
        }
          ?: withTimeoutOrNull(5_000L) { col.limit(MAX_SAFETY_FETCH_DOCS).get(Source.CACHE).await() }
      snap?.toObjects(
        CallRecording::class.java,
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
      )
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: Exception) {
      Log.d(TAG, "Could not load recordings for headless cleanup: ${e.message}")
      null
    }
  }

  companion object {
    const val TAG = "StorageCleanupWorker"
    private const val MAX_SAFETY_FETCH_DOCS = 500L
  }
}

object StorageCleanupScheduler {
  private const val TAG = "StorageCleanupScheduler"
  const val UNIQUE_DAILY_WORK_NAME = "callsync_storage_cleanup_daily"

  /**
   * Aligns the WorkManager periodic schedule with the user's 30-day auto-cleanup preference.
   */
  fun syncSchedule(context: Context) {
    val enabled = LocalPrefsStore(context).autoDeleteUnstarredAfter30Days
    setEnabled(context, enabled)
  }

  /**
   * Schedules or cancels the durable 24-hour periodic cleanup worker.
   * Respects battery health (`requiresBatteryNotLow = true`) and survives process death & reboot.
   */
  fun setEnabled(context: Context, enabled: Boolean) {
    try {
      val wm = WorkManager.getInstance(context.applicationContext)
      if (!enabled) {
        wm.cancelUniqueWork(UNIQUE_DAILY_WORK_NAME)
        return
      }
      val constraints =
        Constraints.Builder()
          .setRequiresBatteryNotLow(true)
          .build()
      val request =
        PeriodicWorkRequestBuilder<StorageCleanupWorker>(24L, TimeUnit.HOURS)
          .setConstraints(constraints)
          .addTag(UNIQUE_DAILY_WORK_NAME)
          .build()
      wm.enqueueUniquePeriodicWork(
        UNIQUE_DAILY_WORK_NAME,
        ExistingPeriodicWorkPolicy.KEEP,
        request,
      )
    } catch (e: Exception) {
      Log.w(TAG, "Unable to update daily storage cleanup schedule: ${e.message}")
    }
  }
}
