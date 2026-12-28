package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.model.AudioQuality
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.DevicePlatform
import com.example.model.RegisteredDevice
import com.example.model.UploadStatus
import com.example.model.UserConfig
import com.example.model.WebhookLog
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import android.util.Base64
import com.example.recording.HiddenVaultStorage
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

class CallSyncRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("Firestore ব্যবহারের আগে Google দিয়ে সাইন ইন করুন।")

  fun observeUserConfig(userId: String): Flow<UserConfig?> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val docRef = db.collection("users").document(userId)
    emitAll(
      docRef
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(
              UserConfig::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          } else {
            null
          }
        }
        .catch { error ->
          logListenerError(error, OperationType.GET, docRef.path, userId)
          throw error
        }
    )
  }

  suspend fun ensureDefaultConfig(
    userId: String,
    email: String,
    displayName: String,
  ): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val docRef = db.collection("users").document(userId)
      val existing = docRef.get().await()
      if (!existing.exists()) {
        val payload =
          mapOf(
            "userId" to uid,
            "email" to email.take(150),
            "displayName" to displayName.take(100),
            "webhookUrl" to "https://callsync-ten.vercel.app/api/call-recordings",
            "webhookAuthToken" to "",
            "autoRecordCalls" to true,
            "autoUploadToWebsite" to true,
            "audioQuality" to AudioQuality.HIGH.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun saveWebhookSettings(
    userId: String,
    webhookUrl: String,
    authToken: String,
    autoRecordCalls: Boolean,
    autoUploadToWebsite: Boolean,
    audioQuality: AudioQuality,
  ): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val cleanUrl = webhookUrl.trim().take(500)
      val cleanToken = authToken.trim().take(300)
      val docRef = db.collection("users").document(userId)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        val payload =
          mapOf(
            "userId" to uid,
            "email" to (auth.currentUser?.email ?: "").take(150),
            "displayName" to (auth.currentUser?.displayName ?: "").take(100),
            "webhookUrl" to cleanUrl,
            "webhookAuthToken" to cleanToken,
            "autoRecordCalls" to autoRecordCalls,
            "autoUploadToWebsite" to autoUploadToWebsite,
            "audioQuality" to audioQuality.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        docRef.set(payload).await()
      } else {
        docRef
          .update(
            mapOf(
              "webhookUrl" to cleanUrl,
              "webhookAuthToken" to cleanToken,
              "autoRecordCalls" to autoRecordCalls,
              "autoUploadToWebsite" to autoUploadToWebsite,
              "audioQuality" to audioQuality.name,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateRemoteSyncState(
    userId: String,
    folderLabel: String? = null,
    status: String? = null,
    deviceId: String = "",
    pendingBackupCount: Long? = null,
  ): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
      if (uid != userId) return Result.failure(IllegalStateException("Cross-user write blocked"))
      val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
      if (folderLabel != null) {
        updates["remoteSyncFolderLabel"] = folderLabel.trim().take(160)
      }
      if (status != null) {
        updates["remoteSyncStatus"] = status.trim().take(200)
      }
      val docRef = db.collection("users").document(userId)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        val payload =
          mutableMapOf<String, Any>(
            "userId" to uid,
            "email" to (auth.currentUser?.email ?: "").take(150),
            "displayName" to (auth.currentUser?.displayName ?: "").take(100),
            "webhookUrl" to "https://callsync-ten.vercel.app/api/call-recordings",
            "webhookAuthToken" to "",
            "autoRecordCalls" to true,
            "autoUploadToWebsite" to true,
            "audioQuality" to AudioQuality.HIGH.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (folderLabel != null) payload["remoteSyncFolderLabel"] = folderLabel.trim().take(160)
        if (status != null) payload["remoteSyncStatus"] = status.trim().take(200)
        docRef.set(payload).await()
      } else {
        docRef.update(updates).await()
      }

      val safeDevId = deviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
      if (safeDevId.isNotBlank()) {
        val devRef = docRef.collection("devices").document(safeDevId)
        val devSnap = devRef.get().await()
        if (devSnap.exists()) {
          val devUpdates =
            mutableMapOf<String, Any>(
              "active" to true,
              "lastSeenAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          if (folderLabel != null) devUpdates["folderLabel"] = folderLabel.trim().take(160)
          if (status != null) devUpdates["remoteSyncStatus"] = status.trim().take(200)
          if (pendingBackupCount != null) {
            devUpdates["pendingBackupCount"] = pendingBackupCount.coerceIn(0L, 100_000L)
          }
          devRef.update(devUpdates).await()
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun saveVaultFilterPreferences(
    userId: String,
    savedSearches: List<String>? = null,
    savedTags: List<String>? = null,
  ): Result<Unit> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val cleanSearches =
        savedSearches?.let { list ->
          val seen = HashSet<String>()
          list.mapNotNull { raw ->
            val v = raw.trim().take(80)
            if (v.isNotEmpty() && seen.add(v.lowercase())) v else null
          }.take(15)
        }
      val cleanTags =
        savedTags?.let { list ->
          val seen = HashSet<String>()
          list.mapNotNull { raw ->
            val v = raw.trim().removePrefix("#").trim().take(32)
            if (v.isNotEmpty() && seen.add(v.lowercase())) v else null
          }.take(20)
        }
      if (cleanSearches == null && cleanTags == null) return Result.success(Unit)

      val docRef = db.collection("users").document(userId)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        val payload =
          mutableMapOf<String, Any>(
            "userId" to uid,
            "email" to (auth.currentUser?.email ?: "").take(150),
            "displayName" to (auth.currentUser?.displayName ?: "").take(100),
            "webhookUrl" to "https://callsync-ten.vercel.app/api/call-recordings",
            "webhookAuthToken" to "",
            "autoRecordCalls" to true,
            "autoUploadToWebsite" to true,
            "audioQuality" to AudioQuality.HIGH.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (cleanSearches != null) payload["savedSearches"] = cleanSearches
        if (cleanTags != null) payload["savedTags"] = cleanTags
        docRef.set(payload).await()
      } else {
        val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        if (cleanSearches != null) updates["savedSearches"] = cleanSearches
        if (cleanTags != null) updates["savedTags"] = cleanTags
        docRef.update(updates).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  fun observeRecordings(userId: String): Flow<List<CallRecording>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val path = "users/$userId/recordings"
    val col = db.collection("users").document(userId).collection("recordings")
    val indexedQuery =
      col.orderBy("createdAt", Query.Direction.DESCENDING).limit(RECORDINGS_SYNC_LIMIT)
    val fallbackQuery = col.limit(RECORDINGS_SYNC_LIMIT)

    fun mapSorted(docs: List<CallRecording>): List<CallRecording> =
      docs.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }

    val primaryFlow =
      if (FirestoreIndexVerifier.shouldUseFallback(FirestoreIndexVerifier.KEY_RECORDINGS_TIMELINE)) {
        fallbackQuery.snapshots().map { snapshot ->
          mapSorted(
            snapshot.toObjects(
              CallRecording::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          )
        }
      } else {
        indexedQuery
          .snapshots()
          .map { snapshot ->
            snapshot.toObjects(
              CallRecording::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          }
          .catch { error ->
            if (FirestoreIndexVerifier.isMissingIndexError(error)) {
              FirestoreIndexVerifier.markFallbackRequired(
                FirestoreIndexVerifier.KEY_RECORDINGS_TIMELINE,
                error.message,
              )
              emitAll(
                fallbackQuery.snapshots().map { snapshot ->
                  mapSorted(
                    snapshot.toObjects(
                      CallRecording::class.java,
                      DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                  )
                }
              )
            } else {
              throw error
            }
          }
      }

    emitAll(
      primaryFlow.catch { error ->
        logListenerError(error, OperationType.LIST, path, userId)
        throw error
      }
    )
  }

  /**
   * Streams call records within an inclusive local-epoch date window directly from Firestore
   * using the automatically indexed single `createdAt` field (no composite index required).
   */
  fun observeRecordingsByDateRange(
    userId: String,
    startEpochMs: Long?,
    endEpochMs: Long?,
    limitCount: Long = RECORDINGS_SYNC_LIMIT,
  ): Flow<List<CallRecording>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val path = "users/$userId/recordings"
    var query: Query = db.collection("users").document(userId).collection("recordings")
    if (startEpochMs != null) {
      query = query.whereGreaterThanOrEqualTo("createdAt", Timestamp(Date(startEpochMs)))
    }
    if (endEpochMs != null) {
      query = query.whereLessThanOrEqualTo("createdAt", Timestamp(Date(endEpochMs)))
    }
    val boundedQuery =
      query
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(limitCount.coerceIn(1L, RECORDINGS_SYNC_LIMIT))

    emitAll(
      boundedQuery
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            CallRecording::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          logListenerError(error, OperationType.LIST, path, userId)
          throw error
        }
    )
  }

  suspend fun createRecordingRecord(
    userId: String,
    recording: CallRecording,
    preferredRecordingId: String = "",
    checkExistingOnServer: Boolean = false,
  ): Result<String> {
    var docPath = "users/$userId/recordings"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val recCol = db.collection("users").document(userId).collection("recordings")
      val cleanPreferred =
        preferredRecordingId.trim().takeIf {
          it.length in 1..64 && it.matches(Regex("^[a-zA-Z0-9_\\-]+$"))
        }
      val docRef = if (cleanPreferred != null) recCol.document(cleanPreferred) else recCol.document()
      docPath = docRef.path

      if (cleanPreferred != null) {
        val cachedDoc =
          try {
            docRef.get(Source.CACHE).await()
          } catch (_: Exception) {
            null
          }
        if (cachedDoc != null && cachedDoc.exists()) {
          return Result.success(docRef.id)
        }
        if (checkExistingOnServer) {
          val existingServer =
            try {
              withTimeoutOrNull(18_000L) {
                docRef.get(Source.SERVER).await()
              }
            } catch (e: CancellationException) {
              throw e
            } catch (e: FirebaseFirestoreException) {
              if (
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                  e.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
              ) {
                throw e
              }
              Log.w("CallSyncRepository", "Server existence check failed for $docPath: ${e.message}")
              null
            }
          if (existingServer != null && existingServer.exists()) {
            return Result.success(docRef.id)
          }
        }
      }

      val cleanPhone = recording.phoneNumber.trim().ifBlank { "অজানা নম্বর" }.take(60)
      val cleanContact = recording.contactName.trim().take(100)
      val cleanFileName = recording.fileName.trim().ifBlank { "recording.m4a" }.take(120)
      val safeDuration = recording.durationSeconds.coerceIn(0L, 86_400L)
      val safeBytes = recording.fileSizeBytes.coerceIn(0L, 524_288_000L)

      val payload =
        mapOf(
          "userId" to uid,
          "phoneNumber" to cleanPhone,
          "contactName" to cleanContact,
          "callDirection" to CallDirection.safeValueOf(recording.callDirection).name,
          "durationSeconds" to safeDuration,
          "fileSizeBytes" to safeBytes,
          "localFilePath" to recording.localFilePath.take(500),
          "fileName" to cleanFileName,
          "notes" to recording.notes.take(500),
          "tags" to sanitizeTags(recording.tags),
          "uploadStatus" to UploadStatus.safeValueOf(recording.uploadStatus).name,
          "webhookEndpoint" to recording.webhookEndpoint.take(500),
          "httpResponseCode" to recording.httpResponseCode.coerceIn(0L, 599L),
          "serverResponse" to recording.serverResponse.take(500),
          "uploadedAtEpochMs" to recording.uploadedAtEpochMs.coerceAtLeast(0L),
          "audioUrl" to recording.audioUrl.take(1000),
          "audioChunkCount" to recording.audioChunkCount.coerceIn(0L, 100L),
          "audioMimeType" to recording.audioMimeType.ifBlank { "audio/mp4" }.take(60),
          "deviceId" to recording.deviceId.trim().take(128),
          "deviceName" to recording.deviceName.trim().take(80),
          "starred" to recording.starred,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      try {
        withTimeout(45_000L) {
          docRef.set(payload).await()
        }
      } catch (setErr: FirebaseFirestoreException) {
        if (cleanPreferred != null && setErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
          // A previous timed-out create may have succeeded; allow update rule rejects changing createdAt.
          val serverCheck =
            try {
              withTimeoutOrNull(15_000L) { docRef.get(Source.SERVER).await() }
            } catch (_: Exception) {
              null
            }
          if (serverCheck != null && serverCheck.exists()) {
            return Result.success(docRef.id)
          }
        }
        throw setErr
      }
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateRecordingMetadata(
    userId: String,
    recordingId: String,
    contactName: String,
    notes: String,
    tags: List<String> = emptyList(),
    phoneNumber: String? = null,
  ): Result<Unit> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      val updates =
        mutableMapOf<String, Any>(
          "contactName" to contactName.trim().take(100),
          "notes" to notes.trim().take(500),
          "tags" to sanitizeTags(tags),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      val cleanPhone = phoneNumber?.trim()?.take(60)
      if (!cleanPhone.isNullOrEmpty()) {
        updates["phoneNumber"] = cleanPhone
      }
      db.collection("users")
        .document(userId)
        .collection("recordings")
        .document(recordingId)
        .update(updates)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateRecordingStarred(
    userId: String,
    recordingId: String,
    starred: Boolean,
  ): Result<Unit> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      db.collection("users")
        .document(userId)
        .collection("recordings")
        .document(recordingId)
        .update(
          mapOf(
            "starred" to starred,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  private fun sanitizeTags(rawTags: List<String>): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>()
    for (raw in rawTags) {
      val clean = raw.trim().removePrefix("#").replace(Regex("\\s+"), " ").take(32)
      if (clean.isEmpty()) continue
      val key = clean.lowercase()
      if (seen.add(key)) {
        out.add(clean)
        if (out.size >= 10) break
      }
    }
    return out
  }

  suspend fun updateRecordingUploadStatus(
    userId: String,
    recordingId: String,
    status: UploadStatus,
    endpoint: String,
    httpCode: Int,
    serverResponse: String,
    uploadedAtEpochMs: Long,
    audioUrl: String = "",
  ): Result<Unit> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      val updates =
        mutableMapOf<String, Any>(
          "uploadStatus" to status.name,
          "webhookEndpoint" to endpoint.trim().take(500),
          "httpResponseCode" to httpCode.toLong().coerceIn(0L, 599L),
          "serverResponse" to serverResponse.trim().take(500),
          "uploadedAtEpochMs" to uploadedAtEpochMs.coerceAtLeast(0L),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      if (audioUrl.isNotBlank()) {
        updates["audioUrl"] = audioUrl.trim().take(1000)
      }
      db.collection("users")
        .document(userId)
        .collection("recordings")
        .document(recordingId)
        .update(updates)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun syncRecordingAudioChunks(
    userId: String,
    recordingId: String,
    file: File,
    blobUrl: String = "",
    mimeType: String = "audio/mp4",
    skipExistingChunkScan: Boolean = false,
  ): Result<Int> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      if (!file.exists() || file.length() <= 0L) {
        return Result.failure(IllegalArgumentException("Audio file not found"))
      }

      val cleanMime = mimeType.trim().ifBlank { "audio/mp4" }.take(60)
      // Use 256 KB raw (~342 KB Base64) for <=25 MB files for fast ACKs on slow mobile networks,
      // and 540 KB raw for larger files to stay safely under firestore.rules maxChunks=100.
      val maxChunks = 100
      val chunkSize = if (file.length() <= 25_000_000L) 256_000 else 540_000
      val totalChunks = ((file.length() + chunkSize - 1L) / chunkSize.toLong()).toInt()
      if (totalChunks !in 1..maxChunks) {
        if (blobUrl.isNotBlank()) {
          withTimeout(20_000L) {
            db.collection("users")
              .document(userId)
              .collection("recordings")
              .document(recordingId)
              .update(
                mapOf(
                  "audioUrl" to blobUrl.trim().take(1000),
                  "audioMimeType" to cleanMime,
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              )
              .await()
          }
          return Result.success(0)
        }
        return Result.failure(
          IllegalArgumentException(
            "অডিও ফাইলটি ৫৪ MB-এর বেশি — Firestore চ্যাঙ্ক সীমা অতিক্রম করেছে (ওয়েবহুক ব্যবহার করুন)"
          )
        )
      }

      val chunks =
        withContext(Dispatchers.IO) {
          val list = ArrayList<String>(totalChunks)
          FileInputStream(file).use { input ->
            val buffer = ByteArray(chunkSize)
            while (true) {
              var offset = 0
              while (offset < buffer.size) {
                val read = input.read(buffer, offset, buffer.size - offset)
                if (read <= 0) break
                offset += read
              }
              if (offset <= 0) break
              list.add(Base64.encodeToString(buffer, 0, offset, Base64.NO_WRAP))
            }
          }
          list
        }

      val recRef =
        db.collection("users").document(userId).collection("recordings").document(recordingId)
      val actualTotal = chunks.size.coerceAtMost(maxChunks)
      val existingDocs =
        if (skipExistingChunkScan) {
          emptyList()
        } else {
          try {
            val chunksQuery =
              if (FirestoreIndexVerifier.shouldUseFallback(FirestoreIndexVerifier.KEY_AUDIO_CHUNKS_ORDER)) {
                recRef.collection("audio_chunks").limit(MAX_AUDIO_CHUNKS_LIMIT)
              } else {
                recRef
                  .collection("audio_chunks")
                  .orderBy("chunkIndex", Query.Direction.ASCENDING)
                  .limit(MAX_AUDIO_CHUNKS_LIMIT)
              }
            withTimeoutOrNull(20_000L) {
              chunksQuery.get(Source.SERVER).await().documents
            }.orEmpty()
          } catch (listErr: Exception) {
            if (FirestoreIndexVerifier.isMissingIndexError(listErr)) {
              FirestoreIndexVerifier.markFallbackRequired(
                FirestoreIndexVerifier.KEY_AUDIO_CHUNKS_ORDER,
                listErr.message,
              )
              try {
                withTimeoutOrNull(15_000L) {
                  recRef.collection("audio_chunks").limit(MAX_AUDIO_CHUNKS_LIMIT).get(Source.SERVER).await().documents
                }.orEmpty()
              } catch (_: Exception) {
                emptyList()
              }
            } else {
              Log.w("CallSyncRepository", "Could not list existing audio chunks for $recordingId: ${listErr.message}")
              emptyList()
            }
          }
        }

      // If an older APK left partial chunks with a different chunk count/size, clear them first
      // so we never mix bytes from two different chunk sizes (and allow clean create under rules).
      val hasMismatchedChunks =
        existingDocs.any { doc ->
          val docTotal = doc.getLong("totalChunks")?.toInt() ?: -1
          docTotal != actualTotal
        }
      val existingChunkIds =
        if (hasMismatchedChunks) {
          for (staleDoc in existingDocs) {
            try {
              withTimeoutOrNull(15_000L) { staleDoc.reference.delete().await() }
            } catch (delErr: Exception) {
              Log.w("CallSyncRepository", "Failed deleting stale chunk ${staleDoc.id}: ${delErr.message}")
            }
          }
          emptySet()
        } else {
          existingDocs.map { it.id }.toSet()
        }

      for (idx in 0 until actualTotal) {
        val chunkDocId = "chunk_$idx"
        if (chunkDocId in existingChunkIds) continue
        val chunkRef = recRef.collection("audio_chunks").document(chunkDocId)
        val chunkPayload =
          mapOf(
            "userId" to uid,
            "recordingId" to recordingId,
            "chunkIndex" to idx,
            "totalChunks" to actualTotal,
            "dataBase64" to chunks[idx],
            "mimeType" to cleanMime,
            "createdAt" to FieldValue.serverTimestamp(),
          )
        var chunkWritten = false
        var lastChunkError: Exception? = null
        for (attempt in 1..2) {
          try {
            withTimeout(45_000L) {
              chunkRef.set(chunkPayload).await()
            }
            chunkWritten = true
            break
          } catch (ce: CancellationException) {
            throw ce
          } catch (chunkErr: Exception) {
            lastChunkError = chunkErr
            val alreadyExistsOnServer =
              try {
                withTimeoutOrNull(12_000L) { chunkRef.get(Source.SERVER).await().exists() } ?: false
              } catch (_: Exception) {
                false
              }
            if (alreadyExistsOnServer) {
              Log.i("CallSyncRepository", "Chunk $chunkDocId for $recordingId already exists on server; continuing")
              chunkWritten = true
              break
            }
            if (attempt == 1) {
              Log.w("CallSyncRepository", "Chunk $chunkDocId timeout/error (attempt 1); retrying: ${chunkErr.message}")
            }
          }
        }
        if (!chunkWritten) {
          throw (lastChunkError ?: IllegalStateException("টাইমআউট (ইন্টারনেট ধীর বা ব্যাকগ্রাউন্ড সীমা)"))
        }
      }

      val updatePayload =
        mutableMapOf<String, Any>(
          "audioChunkCount" to actualTotal.toLong(),
          "audioMimeType" to cleanMime,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      if (blobUrl.isNotBlank()) {
        updatePayload["audioUrl"] = blobUrl.trim().take(1000)
      }
      var lastUpdateErr: Exception? = null
      var updatedParent = false
      for (attempt in 1..2) {
        try {
          withTimeout(20_000L) {
            recRef.update(updatePayload).await()
          }
          updatedParent = true
          break
        } catch (ce: CancellationException) {
          throw ce
        } catch (updateErr: Exception) {
          lastUpdateErr = updateErr
          if (attempt == 1) {
            Log.w(
              "CallSyncRepository",
              "Retrying parent audioChunkCount update for $recordingId: ${updateErr.message}",
            )
          }
        }
      }
      if (!updatedParent) {
        throw (lastUpdateErr ?: IllegalStateException("রেকর্ডিং মেটাডেটা আপডেট টাইমআউট"))
      }
      Result.success(actualTotal)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun downloadCloudAudioToVault(
    context: Context,
    userId: String,
    recording: CallRecording,
  ): Result<File> {
    val docPath = "users/$userId/recordings/${recording.id}/audio_chunks"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user read blocked" }
      val targetFile =
        HiddenVaultStorage.createCloudCacheVaultFile(context, recording.id, recording.fileName)
      if (targetFile.exists() && targetFile.length() > 0L) {
        return Result.success(targetFile)
      }

      val chunksCol =
        db.collection("users")
          .document(userId)
          .collection("recordings")
          .document(recording.id)
          .collection("audio_chunks")

      suspend fun tryDownloadFromHttpUrl(): Boolean {
        if (recording.audioUrl.isBlank()) return false
        return withContext(Dispatchers.IO) {
          try {
            val conn =
              (URL(recording.audioUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 15_000
                instanceFollowRedirects = true
              }
            val code = conn.responseCode
            val contentType = conn.contentType.orEmpty().lowercase()
            val isAudioLike =
              code in 200..299 &&
                !contentType.startsWith("text/") &&
                !contentType.contains("json")
            if (!isAudioLike) {
              conn.disconnect()
              return@withContext false
            }
            conn.inputStream.use { input ->
              FileOutputStream(targetFile).use { out -> input.copyTo(out) }
            }
            conn.disconnect()
            targetFile.exists() && targetFile.length() > 0L
          } catch (_: Exception) {
            targetFile.delete()
            false
          }
        }
      }

      // If Firestore chunks are not known to exist yet, try a direct audioUrl first.
      if (recording.audioChunkCount <= 0L && tryDownloadFromHttpUrl()) {
        return Result.success(targetFile)
      }

      // Prefer Source.SERVER with bounded timeouts so another device never gets trapped
      // by an empty cached lookup or hangs indefinitely on a slow VPN/network.
      var serverChunkError: Exception? = null
      val orderedChunksQuery =
        if (FirestoreIndexVerifier.shouldUseFallback(FirestoreIndexVerifier.KEY_AUDIO_CHUNKS_ORDER)) {
          chunksCol.limit(MAX_AUDIO_CHUNKS_LIMIT)
        } else {
          chunksCol.orderBy("chunkIndex", Query.Direction.ASCENDING).limit(MAX_AUDIO_CHUNKS_LIMIT)
        }
      val rawDocs =
        try {
          withTimeout(20_000L) { orderedChunksQuery.get(Source.SERVER).await().documents }
        } catch (ce: CancellationException) {
          throw ce
        } catch (serverErr: Exception) {
          if (FirestoreIndexVerifier.isMissingIndexError(serverErr)) {
            FirestoreIndexVerifier.markFallbackRequired(
              FirestoreIndexVerifier.KEY_AUDIO_CHUNKS_ORDER,
              serverErr.message,
            )
            try {
              withTimeout(15_000L) { chunksCol.limit(MAX_AUDIO_CHUNKS_LIMIT).get(Source.SERVER).await().documents }
            } catch (ce: CancellationException) {
              throw ce
            } catch (fallbackErr: Exception) {
              serverChunkError = fallbackErr
              try {
                withTimeoutOrNull(8_000L) { chunksCol.limit(MAX_AUDIO_CHUNKS_LIMIT).get(Source.CACHE).await().documents }.orEmpty()
              } catch (_: Exception) {
                emptyList()
              }
            }
          } else {
            serverChunkError = serverErr
            Log.w("CallSyncRepository", "Server chunk fetch failed for ${recording.id}, trying cache: ${serverErr.message}")
            try {
              withTimeoutOrNull(8_000L) { chunksCol.limit(MAX_AUDIO_CHUNKS_LIMIT).get(Source.CACHE).await().documents }.orEmpty()
            } catch (_: Exception) {
              emptyList()
            }
          }
        }

      val chunkDocs = rawDocs.sortedBy { (it.getLong("chunkIndex") ?: 0L) }

      if (chunkDocs.isEmpty()) {
        // Fallback to HTTP audioUrl when chunks were empty/unavailable.
        if (recording.audioChunkCount > 0L && tryDownloadFromHttpUrl()) {
          return Result.success(targetFile)
        }
        if (serverChunkError != null) {
          return Result.failure(serverChunkError)
        }
        val hint =
          if (recording.deviceName.isNotBlank()) {
            "${recording.deviceName} থেকে অডিও এখনো ক্লাউডে আপলোড হয়নি"
          } else {
            "ক্লাউডে এই রেকর্ডিংয়ের অডিও এখনো আপলোড হয়নি"
          }
        return Result.failure(IllegalStateException(hint))
      }

      val expectedTotal = chunkDocs.firstNotNullOfOrNull { it.getLong("totalChunks")?.toInt() } ?: chunkDocs.size
      if (expectedTotal > 0 && chunkDocs.size < expectedTotal) {
        return Result.failure(
          IllegalStateException(
            "অন্য ফোন থেকে অডিও এখনো আপলোড হচ্ছে (${chunkDocs.size}/$expectedTotal) — একটু পর আবার শুনুন"
          )
        )
      }

      withContext(Dispatchers.IO) {
        FileOutputStream(targetFile).use { out ->
          for (chunk in chunkDocs) {
            val b64 = chunk.getString("dataBase64").orEmpty()
            if (b64.isNotEmpty()) {
              out.write(Base64.decode(b64, Base64.DEFAULT))
            }
          }
        }
      }

      if (!targetFile.exists() || targetFile.length() <= 0L) {
        targetFile.delete()
        return Result.failure(IllegalStateException("অডিও ফাইল ডিকোড করা যায়নি"))
      }

      // Self-heal missing audioChunkCount on the parent document so all synced devices see it immediately.
      if (recording.audioChunkCount == 0L) {
        try {
          val mimeFromChunk =
            chunkDocs.firstNotNullOfOrNull { it.getString("mimeType")?.takeIf { m -> m.isNotBlank() } }
              ?: recording.audioMimeType.ifBlank { "audio/mp4" }
          withTimeoutOrNull(10_000L) {
            db.collection("users")
              .document(userId)
              .collection("recordings")
              .document(recording.id)
              .update(
                mapOf(
                  "audioChunkCount" to chunkDocs.size.toLong(),
                  "audioMimeType" to mimeFromChunk.take(60),
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              )
              .await()
          }
        } catch (_: Exception) {}
      }

      Result.success(targetFile)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteRecording(userId: String, recordingId: String): Result<Unit> {
    val docPath = "users/$userId/recordings/$recordingId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user delete blocked" }
      require(recordingId.isNotBlank()) { "Recording ID required" }
      val recRef =
        db.collection("users").document(userId).collection("recordings").document(recordingId)
      val chunkDocs =
        withTimeoutOrNull(15_000L) {
          recRef.collection("audio_chunks").limit(MAX_AUDIO_CHUNKS_LIMIT).get().await().documents
        } ?: emptyList()
      for (doc in chunkDocs) {
        doc.reference.delete().await()
      }
      recRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun batchAddTagsToRecordings(
    userId: String,
    recordings: List<CallRecording>,
    tagsToAdd: List<String>,
  ): Result<Int> {
    val cleanTags = sanitizeTags(tagsToAdd)
    if (cleanTags.isEmpty() || recordings.isEmpty()) return Result.success(0)
    val docPath = "users/$userId/recordings"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val recCol = db.collection("users").document(userId).collection("recordings")
      var batch = db.batch()
      var opCount = 0
      for (rec in recordings) {
        if (rec.id.isBlank()) continue
        val merged = sanitizeTags(rec.tags + cleanTags)
        batch.update(
          recCol.document(rec.id),
          mapOf("tags" to merged, "updatedAt" to FieldValue.serverTimestamp()),
        )
        opCount += 1
        if (opCount >= 400) {
          batch.commit().await()
          batch = db.batch()
          opCount = 0
        }
      }
      if (opCount > 0) {
        batch.commit().await()
      }
      Result.success(recordings.size)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun batchDeleteRecordings(
    userId: String,
    recordingIds: List<String>,
  ): Result<Int> {
    if (recordingIds.isEmpty()) return Result.success(0)
    val docPath = "users/$userId/recordings"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user delete blocked" }
      val recCol = db.collection("users").document(userId).collection("recordings")
      var batch = db.batch()
      var opCount = 0
      for (recordingId in recordingIds) {
        if (recordingId.isBlank()) continue
        val recRef = recCol.document(recordingId)
        val chunkDocs =
          withTimeoutOrNull(15_000L) {
            recRef.collection("audio_chunks").limit(MAX_AUDIO_CHUNKS_LIMIT).get().await().documents
          } ?: emptyList()
        for (doc in chunkDocs) {
          batch.delete(doc.reference)
          opCount += 1
          if (opCount >= 400) {
            batch.commit().await()
            batch = db.batch()
            opCount = 0
          }
        }
        batch.delete(recRef)
        opCount += 1
        if (opCount >= 400) {
          batch.commit().await()
          batch = db.batch()
          opCount = 0
        }
      }
      if (opCount > 0) {
        batch.commit().await()
      }
      Result.success(recordingIds.size)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  fun observeUploadLogs(userId: String): Flow<List<WebhookLog>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val path = "users/$userId/upload_logs"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("upload_logs")
        .orderBy("createdAt", Query.Direction.DESCENDING)
        .limit(40)
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(
              WebhookLog::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          logListenerError(error, OperationType.LIST, path, userId)
          throw error
        }
    )
  }

  suspend fun addUploadLog(userId: String, log: WebhookLog): Result<Unit> {
    var docPath = "users/$userId/upload_logs"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val docRef = db.collection("users").document(userId).collection("upload_logs").document()
      docPath = docRef.path
      val payload =
        mapOf(
          "userId" to uid,
          "recordingId" to log.recordingId.ifBlank { "TEST_PING" }.take(128),
          "fileName" to log.fileName.take(120),
          "targetUrl" to log.targetUrl.take(500),
          "httpStatus" to log.httpStatus.coerceIn(0L, 599L),
          "success" to log.success,
          "responseMessage" to log.responseMessage.take(500),
          "durationMs" to log.durationMs.coerceIn(0L, 600_000L),
          "createdAt" to FieldValue.serverTimestamp(),
        )
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  fun observeDevices(userId: String): Flow<List<RegisteredDevice>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    val path = "users/$userId/devices"
    val col = db.collection("users").document(userId).collection("devices")
    val indexedQuery =
      col.orderBy("lastSeenAt", Query.Direction.DESCENDING).limit(DEVICES_SYNC_LIMIT)
    val fallbackQuery = col.limit(DEVICES_SYNC_LIMIT)

    fun mapSorted(docs: List<RegisteredDevice>): List<RegisteredDevice> =
      docs.sortedByDescending { it.lastSeenAt ?: it.updatedAt ?: Timestamp(0, 0) }

    val primaryFlow =
      if (FirestoreIndexVerifier.shouldUseFallback(FirestoreIndexVerifier.KEY_DEVICES_ACTIVE)) {
        fallbackQuery.snapshots().map { snapshot ->
          mapSorted(
            snapshot.toObjects(
              RegisteredDevice::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          )
        }
      } else {
        indexedQuery
          .snapshots()
          .map { snapshot ->
            snapshot.toObjects(
              RegisteredDevice::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
          }
          .catch { error ->
            if (FirestoreIndexVerifier.isMissingIndexError(error)) {
              FirestoreIndexVerifier.markFallbackRequired(
                FirestoreIndexVerifier.KEY_DEVICES_ACTIVE,
                error.message,
              )
              emitAll(
                fallbackQuery.snapshots().map { snapshot ->
                  mapSorted(
                    snapshot.toObjects(
                      RegisteredDevice::class.java,
                      DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    )
                  )
                }
              )
            } else {
              throw error
            }
          }
      }

    emitAll(
      primaryFlow.catch { error ->
        logListenerError(error, OperationType.LIST, path, userId)
        throw error
      }
    )
  }

  suspend fun upsertCurrentDevice(
    userId: String,
    deviceId: String,
    localDeviceName: String,
    deviceModel: String,
    osVersion: String,
    autoRecordEnabled: Boolean,
    folderLabel: String? = null,
    pendingBackupCount: Long? = null,
    remoteSyncStatus: String? = null,
  ): Result<String> {
    val safeId = deviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
    val docPath = "users/$userId/devices/$safeId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(safeId.isNotBlank()) { "Device ID required" }

      val cleanModel = deviceModel.trim().ifBlank { "Android Phone" }.take(80)
      val cleanName = localDeviceName.trim().ifBlank { cleanModel }.take(80)
      val cleanOs = osVersion.trim().ifBlank { "Android" }.take(60)

      val docRef = db.collection("users").document(userId).collection("devices").document(safeId)
      val existing =
        withTimeout(15_000L) {
          docRef.get().await()
        }
      if (!existing.exists()) {
        val payload =
          mutableMapOf<String, Any>(
            "userId" to uid,
            "deviceId" to safeId,
            "deviceName" to cleanName,
            "deviceModel" to cleanModel,
            "osVersion" to cleanOs,
            "platform" to DevicePlatform.ANDROID.name,
            "autoRecordEnabled" to autoRecordEnabled,
            "active" to true,
            "createdAt" to FieldValue.serverTimestamp(),
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (folderLabel != null) payload["folderLabel"] = folderLabel.trim().take(160)
        if (pendingBackupCount != null) {
          payload["pendingBackupCount"] = pendingBackupCount.coerceIn(0L, 100_000L)
        }
        if (remoteSyncStatus != null) payload["remoteSyncStatus"] = remoteSyncStatus.trim().take(200)
        withTimeout(15_000L) { docRef.set(payload).await() }
        Result.success(cleanName)
      } else {
        val remoteName = existing.getString("deviceName")?.trim().orEmpty()
        val updates =
          mutableMapOf<String, Any>(
            "deviceModel" to cleanModel,
            "osVersion" to cleanOs,
            "platform" to DevicePlatform.ANDROID.name,
            "autoRecordEnabled" to autoRecordEnabled,
            "active" to true,
            "lastSeenAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        if (folderLabel != null) updates["folderLabel"] = folderLabel.trim().take(160)
        if (pendingBackupCount != null) {
          updates["pendingBackupCount"] = pendingBackupCount.coerceIn(0L, 100_000L)
        }
        if (remoteSyncStatus != null) updates["remoteSyncStatus"] = remoteSyncStatus.trim().take(200)
        withTimeout(15_000L) { docRef.update(updates).await() }
        Result.success(remoteName.ifBlank { cleanName })
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun toggleDeviceAutoRecord(
    userId: String,
    deviceId: String,
    enabled: Boolean,
  ): Result<Unit> {
    val safeId = deviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
    val docPath = "users/$userId/devices/$safeId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(safeId.isNotBlank()) { "Device ID required" }
      db.collection("users")
        .document(userId)
        .collection("devices")
        .document(safeId)
        .update(
          mapOf(
            "autoRecordEnabled" to enabled,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun triggerRemoteDeviceSync(
    userId: String,
    deviceId: String,
  ): Result<Unit> {
    val safeId = deviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
    val docPath = "users/$userId/devices/$safeId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      require(safeId.isNotBlank()) { "Device ID required" }
      db.collection("users")
        .document(userId)
        .collection("devices")
        .document(safeId)
        .update(
          mapOf(
            "remoteSyncNonce" to System.currentTimeMillis(),
            "remoteSyncStatus" to "অন্য ডিভাইস থেকে রিমোট সিঙ্ক অনুরোধ পাঠানো হয়েছে...",
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun triggerAllDevicesSync(
    userId: String,
    deviceIds: List<String>,
  ): Result<Int> {
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val nonce = System.currentTimeMillis()
      val msg = "সব ফোনে রিমোট সিঙ্ক সিগন্যাল পাঠানো হয়েছে..."
      db.collection("users")
        .document(userId)
        .update(
          mapOf(
            "remoteSyncNonce" to nonce,
            "remoteSyncStatus" to msg,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()

      val devicesCol = db.collection("users").document(userId).collection("devices")
      var notified = 0
      for (rawId in deviceIds.distinct()) {
        val safeId = rawId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
        if (safeId.isBlank()) continue
        try {
          devicesCol.document(safeId)
            .update(
              mapOf(
                "remoteSyncNonce" to nonce,
                "remoteSyncStatus" to msg,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
            .await()
          notified += 1
        } catch (_: Exception) {}
      }
      Result.success(notified)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun renameDevice(
    userId: String,
    deviceId: String,
    newName: String,
  ): Result<Unit> {
    val safeId = deviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
    val docPath = "users/$userId/devices/$safeId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val cleanName = newName.trim().take(80)
      require(safeId.isNotBlank() && cleanName.isNotEmpty()) { "Valid device name required" }

      db.collection("users")
        .document(userId)
        .collection("devices")
        .document(safeId)
        .update(
          mapOf(
            "deviceName" to cleanName,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun removeDevice(userId: String, deviceId: String): Result<Unit> {
    val safeId = deviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128)
    val docPath = "users/$userId/devices/$safeId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user delete blocked" }
      require(safeId.isNotBlank()) { "Device ID required" }
      db.collection("users").document(userId).collection("devices").document(safeId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun getActiveDeviceCount(userId: String): Int {
    return try {
      val uid = auth.currentUser?.uid ?: return 0
      if (uid != userId) return 0
      val col = db.collection("users").document(userId).collection("devices").limit(DEVICES_SYNC_LIMIT)
      withTimeoutOrNull(10_000L) { col.get(Source.SERVER).await().size() }
        ?: withTimeoutOrNull(4_000L) { col.get(Source.CACHE).await().size() }
        ?: 0
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      0
    }
  }

  suspend fun createSyncBatchNotification(
    userId: String,
    batchId: String,
    sourceDeviceId: String,
    sourceDeviceName: String,
    recordingIds: List<String>,
    recordingCount: Long,
    totalDurationSeconds: Long,
    latestCallerLabel: String,
    viaWebhook: Boolean,
    targetDeviceCount: Long = 0L,
    isTest: Boolean = false,
  ): Result<Unit> {
    val safeBatchId =
      batchId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128).ifBlank {
        "batch_${System.currentTimeMillis()}"
      }
    val docPath = "users/$userId/sync_batches/$safeBatchId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Cross-user write blocked" }
      val cleanIds =
        recordingIds.map { it.trim().take(128) }.filter { it.isNotBlank() }.distinct().take(100)
      if (cleanIds.isEmpty()) return Result.success(Unit)

      val safeSourceDeviceId =
        sourceDeviceId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(128).ifBlank {
          "android_device"
        }
      val safeCount = recordingCount.coerceIn(cleanIds.size.toLong(), 1000L)
      val payload =
        mapOf(
          "userId" to uid,
          "batchId" to safeBatchId,
          "sourceDeviceId" to safeSourceDeviceId,
          "sourceDeviceName" to sourceDeviceName.trim().take(80),
          "recordingIds" to cleanIds,
          "recordingCount" to safeCount,
          "totalDurationSeconds" to totalDurationSeconds.coerceIn(0L, 8_640_000L),
          "latestCallerLabel" to latestCallerLabel.trim().take(120),
          "viaWebhook" to viaWebhook,
          "targetDeviceCount" to targetDeviceCount.coerceIn(0L, 1000L),
          "isTest" to isTest,
          "createdAt" to FieldValue.serverTimestamp(),
        )
      db.collection("users")
        .document(userId)
        .collection("sync_batches")
        .document(safeBatchId)
        .set(payload)
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  private fun logListenerError(
    error: Throwable,
    op: OperationType,
    path: String,
    expectedUid: String,
  ) {
    val firestoreError =
      generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
    if (firestoreError == null && error is CancellationException) throw error
    val exceptionToLog = firestoreError ?: (error as? Exception)
    if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
      handleFirestoreError(exceptionToLog, op, path)
    }
  }

  suspend fun probeFirestoreHealth(userId: String): FirestoreDiagnosticsState {
    val startNs = System.nanoTime()
    val nowMs = System.currentTimeMillis()
    val docPath = "users/$userId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user mismatch" }
      withTimeout(15_000L) {
        db.collection("users").document(userId).get(Source.SERVER).await()
      }
      val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
      FirestoreDiagnosticsState(
        isProbing = false,
        lastProbeLatencyMs = latencyMs,
        lastProbeEpochMs = nowMs,
        lastProbeOk = true,
        lastProbeErrorCode = null,
        lastProbeMessage = "Firestore সার্ভার সংযোগ স্বাভাবিক (${latencyMs} ms) ✓",
      )
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: Exception) {
      val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
      val fsErr =
        generateSequence(e as Throwable) { it.cause }
          .filterIsInstance<FirebaseFirestoreException>()
          .firstOrNull()
      handleFirestoreError(e, OperationType.GET, docPath)
      FirestoreDiagnosticsState(
        isProbing = false,
        lastProbeLatencyMs = latencyMs,
        lastProbeEpochMs = nowMs,
        lastProbeOk = false,
        lastProbeErrorCode = fsErr?.code?.name ?: e.javaClass.simpleName,
        lastProbeMessage = describeFirestoreErrorBn(e),
      )
    }
  }
  suspend fun verifyCompositeIndexes(
    userId: String,
    currentDeviceId: String,
  ): FirestoreIndexVerificationReport {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user mismatch" }
    return FirestoreIndexVerifier.verifyAllCriticalIndexes(
      db = db,
      userId = userId,
      currentDeviceId = currentDeviceId,
    )
  }

  private companion object {
    const val RECORDINGS_SYNC_LIMIT = 500L
    const val DEVICES_SYNC_LIMIT = 50L
    const val MAX_AUDIO_CHUNKS_LIMIT = 100L
  }
}

data class FirestoreDiagnosticsState(
  val isProbing: Boolean = false,
  val lastProbeLatencyMs: Long? = null,
  val lastProbeEpochMs: Long = 0L,
  val lastProbeOk: Boolean? = null,
  val lastProbeErrorCode: String? = null,
  val lastProbeMessage: String? = null,
  val indexReport: FirestoreIndexVerificationReport = FirestoreIndexVerificationReport(),
)

