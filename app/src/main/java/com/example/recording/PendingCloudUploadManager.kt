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
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.model.WebhookLog
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
      )
    }
  }
}

/**
 * Durable offline-first backup queue + idempotent Cloud Vault / Website uploader.
 * Recordings are stored locally in the hidden vault and persisted to disk immediately
 * even with zero internet, then uploaded sequentially as soon as connectivity returns.
 */
object PendingCloudUploadManager {
  private const val TAG = "PendingCloudUploadMgr"
  private const val QUEUE_FILE_NAME = ".callsync_pending_queue.json"
  private const val NETWORK_OP_TIMEOUT_MS = 35_000L
  private const val MISSING_FILE_GRACE_MS = 30_000L
  private const val BASE_RETRY_BACKOFF_MS = 15_000L
  private const val MAX_RETRY_BACKOFF_MS = 5 * 60_000L

  private val queueMutex = Mutex()
  private val flushMutex = Mutex()
  private var cacheLoaded = false
  private val queueItems = mutableListOf<PendingCloudUploadItem>()
  @Volatile private var queuedRecordingIds: Set<String> = emptySet()

  private val _pendingCountFlow = MutableStateFlow(0)
  val pendingCountFlow: StateFlow<Int> = _pendingCountFlow.asStateFlow()

  private val _pendingItemsFlow = MutableStateFlow<List<PendingCloudUploadItem>>(emptyList())
  val pendingItemsFlow: StateFlow<List<PendingCloudUploadItem>> = _pendingItemsFlow.asStateFlow()

  private val _isFlushingFlow = MutableStateFlow(false)
  val isFlushingFlow: StateFlow<Boolean> = _isFlushingFlow.asStateFlow()

  private val _isOnlineFlow = MutableStateFlow(true)
  val isOnlineFlow: StateFlow<Boolean> = _isOnlineFlow.asStateFlow()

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
  }

  private fun retryBackoffMs(syncAttempts: Int): Long {
    if (syncAttempts <= 0) return 0L
    val shift = (syncAttempts - 1).coerceIn(0, 5)
    return (BASE_RETRY_BACKOFF_MS * (1L shl shift)).coerceAtMost(MAX_RETRY_BACKOFF_MS)
  }

  suspend fun flushPendingUploads(context: Context, forceRetry: Boolean = false): Int =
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

          val nowEpochMs = System.currentTimeMillis()
          for (initialItem in snapshot) {
            if (!isNetworkAvailable(appCtx)) break
            // Never upload one user's locally saved recordings into a different signed-in account.
            if (initialItem.ownerUserId.isNotBlank() && initialItem.ownerUserId != uid) {
              continue
            }

            var item = initialItem
            if (!forceRetry && item.syncAttempts > 0 && item.lastAttemptEpochMs > 0L) {
              val waitMs = retryBackoffMs(item.syncAttempts)
              if (nowEpochMs - item.lastAttemptEpochMs < waitMs) {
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
              )

            if (!item.recordCreated) {
              val createRes =
                withTimeoutOrNull(NETWORK_OP_TIMEOUT_MS) {
                  repository.createRecordingRecord(
                    userId = uid,
                    recording = recordModel,
                    preferredRecordingId = item.targetRecordingId,
                  )
                }
              if (createRes == null || createRes.isFailure) {
                Log.w(TAG, "Offline/transient delay creating record ${item.displayFileName}; backing off")
                item =
                  item.copy(
                    syncAttempts = item.syncAttempts + 1,
                    lastAttemptEpochMs = System.currentTimeMillis(),
                  )
                updateItem(appCtx, item)
                if (!isNetworkAvailable(appCtx)) break
                continue
              }
              item = item.copy(recordCreated = true, syncAttempts = 0, lastAttemptEpochMs = 0L)
              updateItem(appCtx, item)
            }

            if (!item.chunksUploaded) {
              val chunkRes =
                withTimeoutOrNull(NETWORK_OP_TIMEOUT_MS * 2) {
                  repository.syncRecordingAudioChunks(
                    userId = uid,
                    recordingId = item.targetRecordingId,
                    file = localFile,
                    mimeType = item.audioMimeType,
                  )
                }
              if (chunkRes == null || chunkRes.isFailure) {
                Log.w(TAG, "Chunk upload interrupted for ${item.displayFileName}; backing off")
                item =
                  item.copy(
                    syncAttempts = item.syncAttempts + 1,
                    lastAttemptEpochMs = System.currentTimeMillis(),
                  )
                updateItem(appCtx, item)
                if (!isNetworkAvailable(appCtx)) break
                continue
              }
              item = item.copy(chunksUploaded = true, syncAttempts = 0, lastAttemptEpochMs = 0L)
              updateItem(appCtx, item)
            }

            if (shouldSendWebhook && !item.webhookCompleted) {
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
                withTimeoutOrNull(NETWORK_OP_TIMEOUT_MS) {
                  repository.updateRecordingUploadStatus(
                    userId = uid,
                    recordingId = item.targetRecordingId,
                    status = finalStatus,
                    endpoint = targetUrl,
                    httpCode = outcome.httpCode,
                    serverResponse = outcome.message,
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

            if (item.recordCreated && item.chunksUploaded && (!shouldSendWebhook || item.webhookCompleted)) {
              removeItem(appCtx, item.id)
              uploadedNow += 1
              val viaWebhook = shouldSendWebhook && item.webhookCompleted
              completedForNotif += Triple(item, viaWebhook, deviceName)
            }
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

          if (uploadedNow > 0) {
            val remaining = _pendingCountFlow.value
            val statusText =
              if (remaining == 0) {
                "${uploadedNow}টি নতুন ব্যাকআপ রেকর্ডিং ওয়েবসাইটে আপলোড সম্পন্ন ✓"
              } else {
                "${uploadedNow}টি আপলোড হয়েছে (${remaining}টি ব্যাকআপ অপেক্ষমাণ)"
              }
            withTimeoutOrNull(15_000L) {
              repository.updateRemoteSyncState(
                userId = uid,
                folderLabel = prefs.deviceCallFolderLabel,
                status = statusText,
                deviceId = deviceId,
                pendingBackupCount = remaining.toLong(),
              )
            }
          }
        } finally {
          _isFlushingFlow.value = false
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
  ): Boolean {
    if (recordingId.isBlank()) return false
    val appCtx = context.applicationContext
    return queueMutex.withLock {
      ensureLoadedLocked(appCtx)
      val idx = queueItems.indexOfFirst { it.targetRecordingId == recordingId }
      if (idx < 0) return@withLock false
      queueItems[idx] =
        queueItems[idx].copy(
          contactName = contactName.trim().take(100),
          notes = notes.trim().take(500),
          tags = tags.map { it.trim().removePrefix("#").trim() }.filter { it.isNotEmpty() }.take(10),
        )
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
