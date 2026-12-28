package com.example.data

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

enum class IndexProbeStatus {
  CHECKING,
  READY,
  MISSING_INDEX,
  FALLBACK_LOCAL,
  ERROR,
}

data class FirestoreIndexSpec(
  val id: String,
  val collectionName: String,
  val fieldsSpec: String,
  val purposeBn: String,
  val isComposite: Boolean,
)

data class IndexCheckResult(
  val spec: FirestoreIndexSpec,
  val status: IndexProbeStatus,
  val latencyMs: Long? = null,
  val errorCode: String? = null,
  val consoleIndexUrl: String? = null,
  val messageBn: String = "",
)

data class FirestoreIndexVerificationReport(
  val isVerifying: Boolean = false,
  val checkedAtEpochMs: Long = 0L,
  val readyCount: Int = 0,
  val missingIndexCount: Int = 0,
  val fallbackActiveKeys: Set<String> = emptySet(),
  val results: List<IndexCheckResult> = emptyList(),
  val summaryMessageBn: String? = null,
) {
  val totalCount: Int
    get() = results.size
}

/**
 * Automatic composite index verification & runtime fallback coordinator.
 *
 * Each probe performs a real, lightweight `limit(1)` query against `Source.SERVER` with a bounded
 * timeout. If Firestore returns `FAILED_PRECONDITION` ("requires an index"), the verifier
 * extracts the direct Firebase Console index-creation URL and records a session-scoped fallback
 * key so high-frequency sync loops automatically switch to single-field / client-sorted queries
 * instead of stalling or timing out.
 */
object FirestoreIndexVerifier {
  private const val TAG = "FirestoreIndexVerifier"
  private const val PROBE_TIMEOUT_MS = 8_000L

  const val KEY_RECORDINGS_TIMELINE = "recordings_createdAt"
  const val KEY_RECORDINGS_STARRED = "recordings_starred_createdAt"
  const val KEY_RECORDINGS_FAILED = "recordings_uploadStatus_updatedAt"
  const val KEY_RECORDINGS_DEVICE = "recordings_deviceId_createdAt"
  const val KEY_DEVICES_ACTIVE = "devices_active_lastSeenAt"
  const val KEY_UPLOAD_LOGS_ERRORS = "upload_logs_success_createdAt"
  const val KEY_SYNC_BATCHES_TIMELINE = "sync_batches_createdAt"
  const val KEY_AUDIO_CHUNKS_ORDER = "audio_chunks_chunkIndex"

  private val fallbackKeys = ConcurrentHashMap.newKeySet<String>()
  private val consoleUrlRegex =
    Regex("""https://console\.firebase\.google\.com/[^\s"'<>]+""")

  val CRITICAL_INDEX_SPECS: List<FirestoreIndexSpec> =
    listOf(
      FirestoreIndexSpec(
        id = KEY_RECORDINGS_TIMELINE,
        collectionName = "recordings",
        fieldsSpec = "createdAt DESC",
        purposeBn = "মূল কল তালিকা দ্রুত লোড",
        isComposite = false,
      ),
      FirestoreIndexSpec(
        id = KEY_RECORDINGS_STARRED,
        collectionName = "recordings",
        fieldsSpec = "starred ASC, createdAt DESC",
        purposeBn = "স্টার্ড কল ও ৩০-দিন ক্লিনআপ সুরক্ষা",
        isComposite = true,
      ),
      FirestoreIndexSpec(
        id = KEY_RECORDINGS_FAILED,
        collectionName = "recordings",
        fieldsSpec = "uploadStatus ASC, updatedAt DESC",
        purposeBn = "ব্যর্থ সিঙ্ক ও রিট্রাই কিউ খোঁজা",
        isComposite = true,
      ),
      FirestoreIndexSpec(
        id = KEY_RECORDINGS_DEVICE,
        collectionName = "recordings",
        fieldsSpec = "deviceId ASC, createdAt DESC",
        purposeBn = "ডিভাইস-ভিত্তিক কল সিঙ্ক",
        isComposite = true,
      ),
      FirestoreIndexSpec(
        id = KEY_DEVICES_ACTIVE,
        collectionName = "devices",
        fieldsSpec = "active ASC, lastSeenAt DESC",
        purposeBn = "সক্রিয় মাল্টি-ডিভাইস তালিকা",
        isComposite = true,
      ),
      FirestoreIndexSpec(
        id = KEY_UPLOAD_LOGS_ERRORS,
        collectionName = "upload_logs",
        fieldsSpec = "success ASC, createdAt DESC",
        purposeBn = "ওয়েবহুক ত্রুটি লগ বিশ্লেষণ",
        isComposite = true,
      ),
      FirestoreIndexSpec(
        id = KEY_SYNC_BATCHES_TIMELINE,
        collectionName = "sync_batches",
        fieldsSpec = "createdAt DESC",
        purposeBn = "ব্যাচ নোটিফিকেশন লিসেনার",
        isComposite = false,
      ),
    )

  fun shouldUseFallback(queryKey: String): Boolean = fallbackKeys.contains(queryKey)

  fun markFallbackRequired(queryKey: String, reason: String? = null) {
    if (fallbackKeys.add(queryKey)) {
      Log.w(TAG, "Enabling unindexed fallback for queryKey=$queryKey reason=${reason.orEmpty()}")
    }
  }

  fun clearFallback(queryKey: String) {
    fallbackKeys.remove(queryKey)
  }

  fun activeFallbackKeys(): Set<String> = fallbackKeys.toSet()

  fun extractConsoleIndexUrl(throwable: Throwable?): String? {
    if (throwable == null) return null
    val combined =
      generateSequence(throwable) { it.cause }
        .mapNotNull { it.message }
        .joinToString(" ")
    return consoleUrlRegex.find(combined)?.value?.trimEnd('.', ',', ')')
  }

  fun isMissingIndexError(throwable: Throwable?): Boolean {
    if (throwable == null) return false
    val causes = generateSequence(throwable) { it.cause }.toList()
    val fsErr = causes.firstOrNull { it is FirebaseFirestoreException } as? FirebaseFirestoreException
    if (fsErr?.code != FirebaseFirestoreException.Code.FAILED_PRECONDITION) return false
    val msg = (fsErr.message ?: "").lowercase()
    return msg.contains("index") || msg.contains("requires an index")
  }

  suspend fun verifyAllCriticalIndexes(
    db: FirebaseFirestore,
    userId: String,
    currentDeviceId: String,
  ): FirestoreIndexVerificationReport = coroutineScope {
    val nowMs = System.currentTimeMillis()
    val safeDeviceId =
      currentDeviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128).ifBlank { "android_device" }
    val userDoc = db.collection("users").document(userId)

    val queries: Map<String, Query> =
      mapOf(
        KEY_RECORDINGS_TIMELINE to
          userDoc.collection("recordings").orderBy("createdAt", Query.Direction.DESCENDING).limit(1),
        KEY_RECORDINGS_STARRED to
          userDoc
            .collection("recordings")
            .whereEqualTo("starred", true)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(1),
        KEY_RECORDINGS_FAILED to
          userDoc
            .collection("recordings")
            .whereEqualTo("uploadStatus", "FAILED")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(1),
        KEY_RECORDINGS_DEVICE to
          userDoc
            .collection("recordings")
            .whereEqualTo("deviceId", safeDeviceId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(1),
        KEY_DEVICES_ACTIVE to
          userDoc
            .collection("devices")
            .whereEqualTo("active", true)
            .orderBy("lastSeenAt", Query.Direction.DESCENDING)
            .limit(1),
        KEY_UPLOAD_LOGS_ERRORS to
          userDoc
            .collection("upload_logs")
            .whereEqualTo("success", false)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(1),
        KEY_SYNC_BATCHES_TIMELINE to
          userDoc
            .collection("sync_batches")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(1),
      )

    val results =
      CRITICAL_INDEX_SPECS.map { spec ->
        async {
          val query = queries[spec.id]
          if (query == null) {
            return@async IndexCheckResult(
              spec = spec,
              status = IndexProbeStatus.ERROR,
              messageBn = "কোয়েরি পাওয়া যায়নি",
            )
          }
          val startNs = System.nanoTime()
          try {
            withTimeout(PROBE_TIMEOUT_MS) {
              query.get(Source.SERVER).await()
            }
            val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            clearFallback(spec.id)
            IndexCheckResult(
              spec = spec,
              status = IndexProbeStatus.READY,
              latencyMs = ms,
              messageBn = "ইনডেক্স প্রস্তুত ($ms ms) ✓",
            )
          } catch (ce: CancellationException) {
            throw ce
          } catch (e: Exception) {
            val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val fsErr =
              generateSequence(e as Throwable) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            val missingIdx = isMissingIndexError(e)
            val url = extractConsoleIndexUrl(e)
            if (missingIdx) {
              markFallbackRequired(spec.id, fsErr?.message)
              IndexCheckResult(
                spec = spec,
                status = IndexProbeStatus.MISSING_INDEX,
                latencyMs = ms,
                errorCode = fsErr?.code?.name ?: "FAILED_PRECONDITION",
                consoleIndexUrl = url,
                messageBn = "কম্পোজিট ইনডেক্স নেই — অটো ফলব্যাক চালু করা হয়েছে",
              )
            } else if (fsErr?.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ||
              e is kotlinx.coroutines.TimeoutCancellationException
            ) {
              markFallbackRequired(spec.id, "timeout")
              IndexCheckResult(
                spec = spec,
                status = IndexProbeStatus.FALLBACK_LOCAL,
                latencyMs = ms,
                errorCode = fsErr?.code?.name ?: "TIMEOUT",
                messageBn = "টাইমআউট ($ms ms) — নিরাপদ ফলব্যাক চালু",
              )
            } else {
              handleFirestoreError(e, OperationType.LIST, "users/$userId/${spec.collectionName}")
              IndexCheckResult(
                spec = spec,
                status = IndexProbeStatus.ERROR,
                latencyMs = ms,
                errorCode = fsErr?.code?.name ?: e.javaClass.simpleName,
                consoleIndexUrl = url,
                messageBn = describeFirestoreErrorBn(e),
              )
            }
          }
        }
      }.awaitAll()

    val ready = results.count { it.status == IndexProbeStatus.READY }
    val missing = results.count { it.status == IndexProbeStatus.MISSING_INDEX }
    val fallbacks = results.count { it.status == IndexProbeStatus.FALLBACK_LOCAL }
    val summary =
      when {
        missing > 0 ->
          "$ready/${results.size} ইনডেক্স প্রস্তুত • ${missing}টি missing (অটো ফলব্যাক চালু)"
        fallbacks > 0 ->
          "$ready/${results.size} ইনডেক্স প্রস্তুত • ${fallbacks}টি ধীর কোয়েরিতে ফলব্যাক চালু"
        ready == results.size ->
          "সব ${results.size}টি কম্পোজিট ইনডেক্স ও কোয়েরি অপ্টিমাইজড ✓"
        else ->
          "$ready/${results.size} ইনডেক্স প্রস্তুত — কিছু যাচাই ব্যর্থ হয়েছে"
      }

    FirestoreIndexVerificationReport(
      isVerifying = false,
      checkedAtEpochMs = nowMs,
      readyCount = ready,
      missingIndexCount = missing,
      fallbackActiveKeys = activeFallbackKeys(),
      results = results,
      summaryMessageBn = summary,
    )
  }
}
