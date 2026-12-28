package com.example.recording

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import com.example.data.AppCheckInitializer
import com.example.data.CallSyncRepository
import com.example.data.LocalPrefsStore
import com.example.data.WebsiteWebhookUploader
import com.example.data.describeFirestoreErrorBn
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.model.WebhookLog
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class PendingCloudUploadItem(
  val id: String = UUID.randomUUID().toString(),
  val targetRecordingId: String = "rec_${UUID.randomUUID().toString().replace("-", "").take(20)}",
  val ownerUserId: String = "",
  val signatureKey: String = "",
  val localVaultPath: String,
  val displayFileName: String,
  val phoneNumber: String,
  val contactName: String,
  val callDirection: String,
  val durationSeconds: Long,
  val fileSizeBytes: Long,
  val notes: String = "",
  val tags: List<String> = emptyList(),
  val audioMimeType: String = "audio/mp4",
  val serverInfo: String = "অফলাইন ভল্টে সংরক্ষিত — ইন্টারনেট এলেই ওয়েবসাইটে যাবে",
  val createdAtEpochMs: Long = System.currentTimeMillis(),
  val recordCreated: Boolean = false,
  val chunksUploaded: Boolean = false,
  val webhookCompleted: Boolean = false,
  val webhookAttempts: Int = 0,
  val syncAttempts: Int = 0,
  val lastAttemptEpochMs: Long = 0L,
  val starred: Boolean = false,
) {
  fun toJson(): JSONObject =
    JSONObject().apply {
      put("id", id)
      put("targetRecordingId", targetRecordingId)
      put("ownerUserId", ownerUserId)
      put("signatureKey", signatureKey)
      put("localVaultPath", localVaultPath)
      put("displayFileName", displayFileName)
      put("phoneNumber", phoneNumber)
      put("contactName", contactName)
      put("callDirection", callDirection)
      put("durationSeconds", durationSeconds)
      put("fileSizeBytes", fileSizeBytes)
      put("notes", notes)
      put("tags", JSONArray(tags))
      put("audioMimeType", audioMimeType)
      put("serverInfo", serverInfo)
      put("createdAtEpochMs", createdAtEpochMs)
      put("recordCreated", recordCreated)
      put("chunksUploaded", chunksUploaded)
      put("webhookCompleted", webhookCompleted)
      put("webhookAttempts", webhookAttempts)
      put("syncAttempts", syncAttempts)
      put("lastAttemptEpochMs", lastAttemptEpochMs)
      put("starred", starred)
    }

  companion object {
    fun fromJson(obj: JSONObject): PendingCloudUploadItem? {
      val path = obj.optString("localVaultPath", "").trim()
      val fileName = obj.optString("displayFileName", "").trim()
      if (path.isEmpty() || fileName.isEmpty()) return null

      val tagsList = mutableListOf<String>()
      val tagsArr = obj.optJSONArray("tags")
      if (tagsArr != null) {
        for (i in 0 until tagsArr.length()) {
          val t = tagsArr.optString(i, "").trim()
          if (t.isNotEmpty()) tagsList += t
        }
      }

      return PendingCloudUploadItem(
        id = obj.optString("id", UUID.randomUUID().toString()),
        targetRecordingId =
          obj.optString("targetRecordingId", "").ifBlank {
            "rec_${UUID.randomUUID().toString().replace("-", "").take(20)}"
          },
        ownerUserId = obj.optString("ownerUserId", "").trim(),
        signatureKey = obj.optString("signatureKey", ""),
        localVaultPath = path,
        displayFileName = fileName,
        phoneNumber = obj.optString("phoneNumber", "অজানা নম্বর"),
        contactName = obj.optString("contactName", ""),
        callDirection = obj.optString("callDirection", CallDirection.MANUAL.name),
        durationSeconds = obj.optLong("durationSeconds", 1L).coerceAtLeast(1L),
        fileSizeBytes = obj.optLong("fileSizeBytes", 0L).coerceAtLeast(0L),
        notes = obj.optString("notes", ""),
        tags = tagsList,
        audioMimeType = obj.optString("audioMimeType", "audio/mp4").ifBlank { "audio/mp4" },
        serverInfo = obj.optString("serverInfo", "গোপন ভল্টে সংরক্ষিত ✓"),
        createdAtEpochMs = obj.optLong("createdAtEpochMs", System.currentTimeMillis()),
        recordCreated = obj.optBoolean("recordCreated", false),
        chunksUploaded = obj.optBoolean("chunksUploaded", false),
        webhookCompleted = obj.optBoolean("webhookCompleted", false),
        webhookAttempts = obj.optInt("webhookAttempts", 0),
        syncAttempts = obj.optInt("syncAttempts", 0),
        lastAttemptEpochMs = obj.optLong("lastAttemptEpochMs", 0L),
        starred = obj.optBoolean("starred", false),
      )
    }
  }
}

data class FlushProgress(
  val completed: Int,
  val total: Int,
  val currentFileName: String,
  val phaseLabel: String = "",
)

/**
 * Durable offline-first backup queue + idempotent Cloud Vault / Website uploader.
 * Recordings are stored locally in the hidden vault and persisted to disk immediately
 * even with zero internet, then uploaded sequentially as soon as connectivity returns.
 */
object PendingCloudUploadManager {
  private const val TAG = "PendingCloudUploadMgr"
  private const val QUEUE_FILE_NAME = ".callsync_pending_queue.json"
  private const val NETWORK_OP_TIMEOUT_MS = 60_000L
  private const val MISSING_FILE_GRACE_MS = 30_000L
  private const val BASE_RETRY_BACKOFF_MS = 15_000L
  private const val MAX_RETRY_BACKOFF_MS = 5 * 60_000L
  private const val MAX_POISON_RETRY_BACKOFF_MS = 15 * 60_000L

  private val queueMutex = Mutex()
  private val flushMutex = Mutex()
  private val appFlushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var cacheLoaded = false
  private val queueItems = mutableListOf<PendingCloudUploadItem>()
  @Volatile private var queuedRecordingIds: Set<String> = emptySet()

  private val _pendingCountFlow = MutableStateFlow(0)
  val pendingCountFlow: StateFlow<Int> = _pendingCountFlow.asStateFlow()

  private val _pendingItemsFlow = MutableStateFlow<List<PendingCloudUploadItem>>(emptyList())
  val pendingItemsFlow: StateFlow<List<PendingCloudUploadItem>> = _pendingItemsFlow.asStateFlow()

  private val _isFlushingFlow = MutableStateFlow(false)
  val isFlushingFlow: StateFlow<Boolean> = _isFlushingFlow.asStateFlow()

  private val _flushProgressFlow = MutableStateFlow<FlushProgress?>(null)
  val flushProgressFlow: StateFlow<FlushProgress?> = _flushProgressFlow.asStateFlow()

  private val _isOnlineFlow = MutableStateFlow(true)
  val isOnlineFlow: StateFlow<Boolean> = _isOnlineFlow.asStateFlow()

  private val _lastErrorFlow = MutableStateFlow<String?>(null)
  val lastErrorFlow: StateFlow<String?> = _lastErrorFlow.asStateFlow()

  private val _lastSyncedEpochMsFlow = MutableStateFlow(0L)
  val lastSyncedEpochMsFlow: StateFlow<Long> = _lastSyncedEpochMsFlow.asStateFlow()

  fun recordSuccessfulSync(context: Context, epochMs: Long = System.currentTimeMillis()) {
    if (epochMs <= 0L) return
    val prefs = LocalPrefsStore(context.applicationContext)
    val current = maxOf(_lastSyncedEpochMsFlow.value, prefs.lastSuccessfulSyncEpochMs)
    if (epochMs > current) {
      prefs.lastSuccessfulSyncEpochMs = epochMs
      _lastSyncedEpochMsFlow.value = epochMs
    } else if (_lastSyncedEpochMsFlow.value < current) {
      _lastSyncedEpochMsFlow.value = current
    }
  }

  fun reportError(message: String?) {
    _lastErrorFlow.value = message?.trim()?.takeIf { it.isNotEmpty() }
  }

  fun clearError() {
    _lastErrorFlow.value = null
  }

  fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return false
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val notSuspended =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
      } else {
        true
      }
    val online = hasInternet && notSuspended
    _isOnlineFlow.value = online
    return online
  }

  fun updateNetworkState(online: Boolean) {
    _isOnlineFlow.value = online
  }

  suspend fun refreshState(context: Context) {
    val appCtx = context.applicationContext
    queueMutex.withLock {
      ensureLoadedLocked(appCtx)
      syncSnapshotLocked()
    }
    val persistedSyncMs = LocalPrefsStore(appCtx).lastSuccessfulSyncEpochMs
    if (persistedSyncMs > _lastSyncedEpochMsFlow.value) {
      _lastSyncedEpochMsFlow.value = persistedSyncMs
    }
    isNetworkAvailable(appCtx)
  }

  fun hasPendingItems(context: Context): Boolean {
    if (_pendingCountFlow.value > 0) return true
    val file = File(context.applicationContext.filesDir, QUEUE_FILE_NAME)
    return file.exists() && file.length() > 4L
  }

  fun isRecordingQueued(recordingId: String): Boolean {
    if (recordingId.isBlank()) return false
    return queuedRecordingIds.contains(recordingId)
  }

  suspend fun enqueue(context: Context, item: PendingCloudUploadItem) {
    val appCtx = context.applicationContext
    val minDurationSec = LocalPrefsStore(appCtx).minRecordingDurationSeconds
    if (
      minDurationSec > 0 &&
        item.callDirection != CallDirection.MANUAL.name &&
        item.durationSeconds in 1L until minDurationSec.toLong()
    ) {
      try {
        File(item.localVaultPath).takeIf { it.exists() }?.delete()
      } catch (_: Exception) {}
      Log.i(TAG, "Skipped short queued recording (${item.durationSeconds}s < ${minDurationSec}s): ${item.displayFileName}")
      return
    }
    queueMutex.withLock {
      ensureLoadedLocked(appCtx)
      val duplicate =
        queueItems.any { existing ->
          existing.localVaultPath == item.localVaultPath ||
            (item.signatureKey.isNotBlank() && existing.signatureKey == item.signatureKey)
        }
      if (!duplicate) {
        queueItems.add(item)
        persistLocked(appCtx)
      }
      syncSnapshotLocked()
    }
    PendingUploadSyncScheduler.enqueueImmediateSync(appCtx, forceRetry = !_isFlushingFlow.value)
    PendingUploadSyncScheduler.ensurePeriodicSync(appCtx)
  }

  suspend fun pruneShortQueuedItems(context: Context, minDurationSec: Int): Int {
    if (minDurationSec <= 0) return 0
    val appCtx = context.applicationContext
    return queueMutex.withLock {
      ensureLoadedLocked(appCtx)
      val toRemove =
        queueItems.filter { item ->
          !item.recordCreated &&
            item.callDirection != CallDirection.MANUAL.name &&
            item.durationSeconds in 1L until minDurationSec.toLong()
        }
      if (toRemove.isEmpty()) return@withLock 0
      val removeIds = toRemove.map { it.id }.toSet()
      queueItems.removeAll { it.id in removeIds }
      persistLocked(appCtx)
      syncSnapshotLocked()
      toRemove.forEach { item ->
        try {
          File(item.localVaultPath).takeIf { it.exists() }?.delete()
        } catch (_: Exception) {}
      }
      toRemove.size
    }
  }

  private fun retryBackoffMs(syncAttempts: Int): Long {
    if (syncAttempts <= 0) return 0L
    val baseMs =
      if (syncAttempts >= 6) MAX_POISON_RETRY_BACKOFF_MS
      else (BASE_RETRY_BACKOFF_MS * (1L shl (syncAttempts - 1).coerceIn(0, 5)))
        .coerceAtMost(MAX_RETRY_BACKOFF_MS)
    // Add 0–25% jitter so multiple failed records do not retry simultaneously.
    val jitterMs = kotlin.random.Random.nextLong(0L, (baseMs / 4L).coerceAtLeast(1L))
    return baseMs + jitterMs
  }

  fun triggerImmediateFlushAsync(
    context: Context,
    forceRetry: Boolean = false,
    prioritizeRecordingId: String? = null,
  ) {
    val appCtx = context.applicationContext
    appFlushScope.launch {
      try {
        flushPendingUploads(
          context = appCtx,
          forceRetry = forceRetry,
          prioritizeRecordingId = prioritizeRecordingId,
        )
      } catch (e: Exception) {
        Log.w(TAG, "Background immediate flush interrupted: ${e.message}")
      }
    }
  }

  suspend fun flushPendingUploads(
    context: Context,
    forceRetry: Boolean = false,
    prioritizeRecordingId: String? = null,
  ): Int =
    withContext(Dispatchers.IO) {
      val appCtx = context.applicationContext
      if (!isNetworkAvailable(appCtx)) {
        refreshState(appCtx)
        return@withContext 0
      }

      val uid =
        try {
          Firebase.auth.currentUser?.uid
        } catch (_: Exception) {
          null
        } ?: return@withContext 0

      flushMutex.withLock {
        val snapshot =
          queueMutex.withLock {
            ensureLoadedLocked(appCtx)
            _pendingCountFlow.value = queueItems.size
            queueItems.toList()
          }
        if (snapshot.isEmpty()) return@withContext 0

        _isFlushingFlow.value = true
        var uploadedNow = 0
        val completedForNotif = mutableListOf<Triple<PendingCloudUploadItem, Boolean, String>>()
        try {
          AppCheckInitializer.configureAppCheck(appCtx)
          val repository = CallSyncRepository(appCtx)
          val webhookUploader = WebsiteWebhookUploader()
          val prefs = LocalPrefsStore(appCtx)
          val deviceId = DeviceIdentityManager.getDeviceId(appCtx)
          val deviceName = DeviceIdentityManager.getDeviceName(appCtx)
          val isBatchFlush = snapshot.size > 1
          val batchId =
            if (isBatchFlush) "batch_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            else ""

          // Upload fresh and smallest recordings first so a single stuck/large file
          // can never block newer real-time calls behind it in the queue.
          val eligibleSnapshot =
            snapshot
              .filter { it.ownerUserId.isBlank() || it.ownerUserId == uid }
              .sortedWith(
                compareByDescending<PendingCloudUploadItem> {
                  !prioritizeRecordingId.isNullOrBlank() && it.targetRecordingId == prioritizeRecordingId
                }
                  .thenBy { it.chunksUploaded }
                  .thenBy { it.syncAttempts }
                  .thenBy { it.fileSizeBytes }
                  .thenByDescending { it.createdAtEpochMs }
              )
          val totalEligible = eligibleSnapshot.size
          var processedIndex = 0
          val nowEpochMs = System.currentTimeMillis()
          for (initialItem in eligibleSnapshot) {
            if (!isNetworkAvailable(appCtx)) break
            _flushProgressFlow.value =
              FlushProgress(
                completed = processedIndex,
                total = totalEligible,
                currentFileName = initialItem.displayFileName,
              )

            var item = initialItem
            if (!forceRetry && item.syncAttempts > 0 && item.lastAttemptEpochMs > 0L) {
              val waitMs = retryBackoffMs(item.syncAttempts)
              if (nowEpochMs - item.lastAttemptEpochMs < waitMs) {
                processedIndex += 1
                continue
              }
            }

            val localFile =
              HiddenVaultStorage.resolvePlayableFile(
                context = appCtx,
                localFilePath = item.localVaultPath,
                recordingId = item.targetRecordingId,
                fileName = item.displayFileName,
              )

            if (localFile == null || !localFile.exists() || localFile.length() <= 0L) {
              val ageMs = nowEpochMs - item.createdAtEpochMs
              if (ageMs >= MISSING_FILE_GRACE_MS) {
                Log.w(TAG, "Removing missing offline queue item: ${item.displayFileName}")
                removeItem(appCtx, item.id)
              }
              continue
            }

            val autoUpload = prefs.autoUploadToWebsite
            val targetUrl = prefs.webhookUrl.trim()
            val authToken = prefs.webhookAuthToken.trim()
            val shouldSendWebhook = autoUpload && WebsiteWebhookUploader.isValidHttpUrl(targetUrl)

            val initialUploadStatus =
              if (shouldSendWebhook) UploadStatus.UPLOADING else UploadStatus.PENDING

            val recordModel =
              CallRecording(
                id = item.targetRecordingId,
                userId = uid,
                phoneNumber = item.phoneNumber,
                contactName = item.contactName,
                callDirection = item.callDirection,
                durationSeconds = item.durationSeconds,
                fileSizeBytes = localFile.length(),
                localFilePath = localFile.absolutePath,
                fileName = item.displayFileName,
                notes = item.notes,
                tags = item.tags,
                uploadStatus = initialUploadStatus.name,
                webhookEndpoint = targetUrl,
                httpResponseCode = 0L,
                serverResponse = item.serverInfo,
                uploadedAtEpochMs = 0L,
                audioMimeType = item.audioMimeType,
                deviceId = deviceId,
                deviceName = deviceName,
                starred = item.starred,
              )

            var freshlyCreatedDoc = false
            if (!item.recordCreated) {
              _flushProgressFlow.value =
                FlushProgress(
                  completed = processedIndex,
                  total = totalEligible,
                  currentFileName = item.displayFileName,
                  phaseLabel = "Firestore রেকর্ড তৈরি হচ্ছে...",
                )
              val createRes =
                withTimeoutOrNull(NETWORK_OP_TIMEOUT_MS) {
                  repository.createRecordingRecord(
                    userId = uid,
                    recording = recordModel,
                    preferredRecordingId = item.targetRecordingId,
                    checkExistingOnServer = item.syncAttempts > 0,
                  )
                }
              if (createRes == null || createRes.isFailure) {
                val nextAttempts = item.syncAttempts + 1
                val rawErr = describeFirestoreErrorBn(createRes?.exceptionOrNull())
                val friendlyErr = "Firestore রেকর্ড তৈরি ব্যর্থ (চেষ্টা $nextAttempts): $rawErr"
                Log.w(TAG, "Offline/transient delay creating record ${item.displayFileName}: $friendlyErr")
                _lastErrorFlow.value = friendlyErr
                item =
                  item.copy(
                    syncAttempts = nextAttempts,
                    lastAttemptEpochMs = System.currentTimeMillis(),
                  )
                updateItem(appCtx, item)
                if (!isNetworkAvailable(appCtx)) break
                continue
              }
              freshlyCreatedDoc = true
              item = item.copy(recordCreated = true, syncAttempts = 0, lastAttemptEpochMs = 0L)
              updateItem(appCtx, item)
            }

            if (!item.chunksUploaded) {
              _flushProgressFlow.value =
                FlushProgress(
                  completed = processedIndex,
                  total = totalEligible,
                  currentFileName = item.displayFileName,
                  phaseLabel = "Firestore অডিও চ্যাঙ্ক আপলোড হচ্ছে...",
                )
              val chunkSizeBytes = if (localFile.length() <= 25_000_000L) 256_000L else 540_000L
              val estimatedChunks = ((localFile.length() + chunkSizeBytes - 1L) / chunkSizeBytes).coerceIn(1L, 100L)
              val adaptiveTimeoutMs = (estimatedChunks * 45_000L).coerceIn(90_000L, 480_000L)
              val chunkRes =
                withTimeoutOrNull(adaptiveTimeoutMs) {
                  repository.syncRecordingAudioChunks(
                    userId = uid,
                    recordingId = item.targetRecordingId,
                    file = localFile,
                    mimeType = item.audioMimeType,
                    skipExistingChunkScan = freshlyCreatedDoc,
                  )
                }
              if (chunkRes == null || chunkRes.isFailure) {
                val nextSyncAttempts = item.syncAttempts + 1
                val rawErr =
                  if (chunkRes == null) "টাইমআউট (ইন্টারনেট ধীর বা ব্যাকগ্রাউন্ড সীমা)"
                  else describeFirestoreErrorBn(chunkRes.exceptionOrNull())
                val friendlyErr = "অডিও সিঙ্ক ব্যর্থ (চেষ্টা $nextSyncAttempts): $rawErr"
                Log.w(TAG, "Chunk upload interrupted for ${item.displayFileName}: $friendlyErr")
                _lastErrorFlow.value = friendlyErr
                if (item.recordCreated && isNetworkAvailable(appCtx)) {
                  withTimeoutOrNull(10_000L) {
                    repository.updateRecordingUploadStatus(
                      userId = uid,
                      recordingId = item.targetRecordingId,
                      status =
                        if (nextSyncAttempts >= 4) UploadStatus.FAILED else UploadStatus.PENDING,
                      endpoint = targetUrl,
                      httpCode = 0,
                      serverResponse = friendlyErr.take(450),
                      uploadedAtEpochMs = 0L,
                    )
                  }
                }
                item =
                  item.copy(
                    syncAttempts = nextSyncAttempts,
                    lastAttemptEpochMs = System.currentTimeMillis(),
                  )
                updateItem(appCtx, item)
                if (!isNetworkAvailable(appCtx)) break
                continue
              }
              _lastErrorFlow.value = null
              recordSuccessfulSync(appCtx)
              item = item.copy(chunksUploaded = true, syncAttempts = 0, lastAttemptEpochMs = 0L)
              updateItem(appCtx, item)
            }

            if (shouldSendWebhook && !item.webhookCompleted) {
              _flushProgressFlow.value =
                FlushProgress(
                  completed = processedIndex,
                  total = totalEligible,
                  currentFileName = item.displayFileName,
                  phaseLabel = "ওয়েবসাইট ওয়েবহুকে পাঠানো হচ্ছে...",
                )
              val outcome =
                withTimeoutOrNull(NETWORK_OP_TIMEOUT_MS) {
                  webhookUploader.uploadRecording(
                    file = localFile,
                    recording = recordModel,
                    recordingId = item.targetRecordingId,
                    webhookUrl = targetUrl,
                    authToken = authToken,
                    suppressIndividualPush = isBatchFlush,
                    batchId = batchId,
                  )
                }
              if (outcome == null) {
                item =
                  item.copy(
                    syncAttempts = item.syncAttempts + 1,
                    lastAttemptEpochMs = System.currentTimeMillis(),
                  )
                updateItem(appCtx, item)
                if (!isNetworkAvailable(appCtx)) break
                continue
              }

              val nextAttempts = item.webhookAttempts + 1
              val giveUpOnWebhook = !outcome.success && nextAttempts >= 3 && isNetworkAvailable(appCtx)

              if (outcome.success || giveUpOnWebhook) {
                val finalStatus =
                  if (outcome.success) UploadStatus.UPLOADED else UploadStatus.FAILED
                val uploadedAt = if (outcome.success) System.currentTimeMillis() else 0L
                val statusMsg =
                  if (outcome.success) outcome.message
                  else "ওয়েবসাইট ওয়েবহুক ব্যর্থ (Firestore ✓): ${outcome.message}"
                withTimeoutOrNull(NETWORK_OP_TIMEOUT_MS) {
                  repository.updateRecordingUploadStatus(
                    userId = uid,
                    recordingId = item.targetRecordingId,
                    status = finalStatus,
                    endpoint = targetUrl,
                    httpCode = outcome.httpCode,
                    serverResponse = statusMsg,
                    uploadedAtEpochMs = uploadedAt,
                    audioUrl = outcome.blobUrl,
                  )
                  repository.addUploadLog(
                    uid,
                    WebhookLog(
                      userId = uid,
                      recordingId = item.targetRecordingId,
                      fileName = item.displayFileName,
                      targetUrl = targetUrl,
                      httpStatus = outcome.httpCode.toLong(),
                      success = outcome.success,
                      responseMessage = outcome.message,
                      durationMs = outcome.durationMs,
                    ),
                  )
                }
                item =
                  item.copy(
                    webhookCompleted = true,
                    webhookAttempts = nextAttempts,
                    syncAttempts = 0,
                    lastAttemptEpochMs = 0L,
                  )
                updateItem(appCtx, item)
              } else {
                val webhookWarn = "ওয়েবসাইট ওয়েবহুক ব্যর্থ (Firestore ✓, চেষ্টা $nextAttempts): ${outcome.message}"
                Log.w(TAG, "Webhook attempt $nextAttempts failed for ${item.displayFileName}: ${outcome.message}")
                _lastErrorFlow.value = webhookWarn
                item =
                  item.copy(
                    webhookAttempts = nextAttempts,
                    syncAttempts = item.syncAttempts + 1,
                    lastAttemptEpochMs = System.currentTimeMillis(),
                  )
                updateItem(appCtx, item)
                if (!isNetworkAvailable(appCtx)) break
                continue
              }
            }

            if (item.recordCreated && item.chunksUploaded && !shouldSendWebhook) {
              // Ensure Cloud-Vault-only uploads clear the stale offline PENDING text & badge.
              withTimeoutOrNull(NETWORK_OP_TIMEOUT_MS) {
                repository.updateRecordingUploadStatus(
                  userId = uid,
                  recordingId = item.targetRecordingId,
                  status = UploadStatus.UPLOADED,
                  endpoint = targetUrl,
                  httpCode = 200,
                  serverResponse = "ক্লাউড ভল্টে অডিও সিঙ্ক সম্পন্ন ✓",
                  uploadedAtEpochMs = System.currentTimeMillis(),
                )
              }
            }

            if (item.recordCreated && item.chunksUploaded && (!shouldSendWebhook || item.webhookCompleted)) {
              removeItem(appCtx, item.id)
              uploadedNow += 1
              recordSuccessfulSync(appCtx)
              val viaWebhook = shouldSendWebhook && item.webhookCompleted
              completedForNotif += Triple(item, viaWebhook, deviceName)
            }
            processedIndex += 1
            _flushProgressFlow.value =
              FlushProgress(
                completed = processedIndex,
                total = totalEligible,
                currentFileName = item.displayFileName,
              )
          }

          if (completedForNotif.size == 1) {
            val (onlyItem, viaWebhook, devName) = completedForNotif.first()
            SyncNotificationHelper.notifyRecordingReachedWebsite(
              context = appCtx,
              recordingId = onlyItem.targetRecordingId,
              contactName = onlyItem.contactName,
              phoneNumber = onlyItem.phoneNumber,
              callDirection = onlyItem.callDirection,
              durationSeconds = onlyItem.durationSeconds,
              deviceName = devName,
              viaWebhook = viaWebhook,
            )
            if (isBatchFlush && viaWebhook) {
              val singleCaller =
                onlyItem.contactName.ifBlank { onlyItem.phoneNumber.ifBlank { "কল রেকর্ডিং" } }
              withTimeoutOrNull(15_000L) {
                webhookUploader.sendBatchPushNotification(
                  webhookUrl = prefs.webhookUrl,
                  authToken = prefs.webhookAuthToken,
                  userId = uid,
                  batchId = batchId,
                  recordingIds = listOf(onlyItem.targetRecordingId),
                  recordingCount = 1,
                  totalDurationSeconds = onlyItem.durationSeconds,
                  latestCallerLabel = singleCaller,
                  sourceDeviceId = deviceId,
                  sourceDeviceName = devName,
                  viaWebhook = true,
                )
              }
            }
          } else if (completedForNotif.size > 1) {
            val completedIds = completedForNotif.map { it.first.targetRecordingId }
            val totalDuration = completedForNotif.sumOf { it.first.durationSeconds }
            val latest = completedForNotif.last().first
            val latestLabel = latest.contactName.ifBlank { latest.phoneNumber.ifBlank { "কল রেকর্ডিং" } }
            val anyViaWebhook = completedForNotif.any { it.second }
            val connectedCount =
              withTimeoutOrNull(8_000L) { repository.getActiveDeviceCount(uid) } ?: 0

            SyncNotificationHelper.notifyBatchUploadedToWebsite(
              context = appCtx,
              recordingIds = completedIds,
              latestCallerLabel = latestLabel,
              viaWebhook = anyViaWebhook,
              batchId = batchId,
              totalDurationSeconds = totalDuration,
              sourceDeviceName = deviceName,
              targetDeviceCount = connectedCount,
            )

            withTimeoutOrNull(15_000L) {
              repository.createSyncBatchNotification(
                userId = uid,
                batchId = batchId,
                sourceDeviceId = deviceId,
                sourceDeviceName = deviceName,
                recordingIds = completedIds,
                recordingCount = completedIds.size.toLong(),
                totalDurationSeconds = totalDuration,
                latestCallerLabel = latestLabel,
                viaWebhook = anyViaWebhook,
                targetDeviceCount = connectedCount.toLong(),
              )
            }

            withTimeoutOrNull(15_000L) {
              webhookUploader.sendBatchPushNotification(
                webhookUrl = prefs.webhookUrl,
                authToken = prefs.webhookAuthToken,
                userId = uid,
                batchId = batchId,
                recordingIds = completedIds,
                recordingCount = completedIds.size,
                totalDurationSeconds = totalDuration,
                latestCallerLabel = latestLabel,
                sourceDeviceId = deviceId,
                sourceDeviceName = deviceName,
                viaWebhook = anyViaWebhook,
              )
            }
          }

          val remainingAfterFlush = _pendingCountFlow.value
          if (uploadedNow > 0 && remainingAfterFlush == 0) {
            _lastErrorFlow.value = null
          }
          if (remainingAfterFlush > 0) {
            PendingUploadSyncScheduler.enqueueImmediateSync(appCtx)
            PendingUploadSyncScheduler.ensurePeriodicSync(appCtx)
          }
          if (uploadedNow > 0) {
            val statusText =
              if (remainingAfterFlush == 0) {
                "${uploadedNow}টি নতুন ব্যাকআপ রেকর্ডিং ওয়েবসাইটে আপলোড সম্পন্ন ✓"
              } else {
                "${uploadedNow}টি আপলোড হয়েছে (${remainingAfterFlush}টি ব্যাকআপ অপেক্ষমাণ)"
              }
            withTimeoutOrNull(15_000L) {
              repository.updateRemoteSyncState(
                userId = uid,
                folderLabel = prefs.deviceCallFolderLabel,
                status = statusText,
                deviceId = deviceId,
                pendingBackupCount = remainingAfterFlush.toLong(),
              )
            }
          } else if (remainingAfterFlush > 0) {
            val latestErr = _lastErrorFlow.value?.trim().orEmpty()
            val statusText =
              if (latestErr.isNotEmpty()) {
                "${remainingAfterFlush}টি অপেক্ষমাণ • $latestErr".take(195)
              } else {
                "${remainingAfterFlush}টি ব্যাকআপ আপলোডের অপেক্ষায় আছে..."
              }
            withTimeoutOrNull(15_000L) {
              repository.updateRemoteSyncState(
                userId = uid,
                folderLabel = prefs.deviceCallFolderLabel,
                status = statusText,
                deviceId = deviceId,
                pendingBackupCount = remainingAfterFlush.toLong(),
              )
            }
          }
        } finally {
          _isFlushingFlow.value = false
          _flushProgressFlow.value = null
          refreshState(appCtx)
        }
        uploadedNow
      }
    }

  private suspend fun updateItem(context: Context, updated: PendingCloudUploadItem) {
    queueMutex.withLock {
      ensureLoadedLocked(context)
      val idx = queueItems.indexOfFirst { it.id == updated.id }
      if (idx >= 0) {
        queueItems[idx] = updated
        persistLocked(context)
      }
      syncSnapshotLocked()
    }
  }

  private suspend fun removeItem(context: Context, itemId: String) {
    queueMutex.withLock {
      ensureLoadedLocked(context)
      queueItems.removeAll { it.id == itemId }
      persistLocked(context)
      syncSnapshotLocked()
    }
  }

  suspend fun updateMetadataByRecordingId(
    context: Context,
    recordingId: String,
    contactName: String,
    notes: String,
    tags: List<String>,
    phoneNumber: String? = null,
  ): Boolean {
    if (recordingId.isBlank()) return false
    val appCtx = context.applicationContext
    return queueMutex.withLock {
      ensureLoadedLocked(appCtx)
      val idx = queueItems.indexOfFirst { it.targetRecordingId == recordingId }
      if (idx < 0) return@withLock false
      val cleanPhone =
        phoneNumber?.trim()?.take(60)?.takeIf { it.isNotEmpty() } ?: queueItems[idx].phoneNumber
      queueItems[idx] =
        queueItems[idx].copy(
          phoneNumber = cleanPhone,
          contactName = contactName.trim().take(100),
          notes = notes.trim().take(500),
          tags = tags.map { it.trim().removePrefix("#").trim() }.filter { it.isNotEmpty() }.take(10),
        )
      persistLocked(appCtx)
      syncSnapshotLocked()
      true
    }
  }

  suspend fun updateStarredByRecordingId(
    context: Context,
    recordingId: String,
    starred: Boolean,
  ): Boolean {
    if (recordingId.isBlank()) return false
    val appCtx = context.applicationContext
    return queueMutex.withLock {
      ensureLoadedLocked(appCtx)
      val idx = queueItems.indexOfFirst { it.targetRecordingId == recordingId }
      if (idx < 0) return@withLock false
      queueItems[idx] = queueItems[idx].copy(starred = starred)
      persistLocked(appCtx)
      syncSnapshotLocked()
      true
    }
  }

  suspend fun removeByRecordingId(context: Context, recordingId: String): Boolean {
    if (recordingId.isBlank()) return false
    val appCtx = context.applicationContext
    return queueMutex.withLock {
      ensureLoadedLocked(appCtx)
      val removed = queueItems.removeAll { it.targetRecordingId == recordingId }
      if (removed) {
        persistLocked(appCtx)
        syncSnapshotLocked()
      }
      removed
    }
  }

  private fun syncSnapshotLocked() {
    queuedRecordingIds = queueItems.mapTo(HashSet(queueItems.size)) { it.targetRecordingId }
    _pendingItemsFlow.value = queueItems.toList()
    _pendingCountFlow.value = queueItems.size
  }

  private fun ensureLoadedLocked(context: Context) {
    if (cacheLoaded) return
    cacheLoaded = true
    queueItems.clear()
    val file = File(context.filesDir, QUEUE_FILE_NAME)
    if (!file.exists()) return
    try {
      val raw = file.readText(StandardCharsets.UTF_8).trim()
      if (raw.isEmpty()) return
      val arr = JSONArray(raw)
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        PendingCloudUploadItem.fromJson(obj)?.let { queueItems += it }
      }
      syncSnapshotLocked()
    } catch (e: Exception) {
      Log.w(TAG, "Could not parse offline queue file: ${e.message}")
    }
  }

  private fun persistLocked(context: Context) {
    try {
      val file = File(context.filesDir, QUEUE_FILE_NAME)
      val tmpFile = File(context.filesDir, "$QUEUE_FILE_NAME.tmp")
      val arr = JSONArray()
      for (item in queueItems) {
        arr.put(item.toJson())
      }
      val payload = arr.toString()
      tmpFile.writeText(payload, StandardCharsets.UTF_8)
      if (!tmpFile.renameTo(file)) {
        file.writeText(payload, StandardCharsets.UTF_8)
        tmpFile.delete()
      }
    } catch (e: Exception) {
      Log.w(TAG, "Could not persist offline queue: ${e.message}")
    }
  }
}
