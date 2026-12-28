package com.example.recording

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Log
import com.example.data.AppCheckInitializer
import com.example.data.CallSyncRepository
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import com.example.model.CallRecordingFilterEvaluator
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class FolderImportOutcome(
  val importedCount: Int,
  val hiddenOriginalsCount: Int,
  val noMediaProtected: Boolean,
  val summaryMessage: String,
)

/**
 * Reads call & voice recordings saved by the phone's built-in Recorder / Call Recorder
 * (including `Music/Recordings` subfolders: Call Recordings, Interview Recordings,
 * Meeting Recordings, Standard Recordings) via Play-compliant Storage Access Framework
 * (`OpenDocumentTree`), converts OEM-only formats (.amr/.awb/.3gp) to browser-playable AAC (.m4a),
 * copies them into CallSync's hidden .nomedia vault + Cloud Vault, and supports hiding public files
 * plus on-demand remote sync triggered from the Website Vault.
 */
object DeviceCallFolderImporter {
  private const val TAG = "DeviceFolderImporter"
  private const val NOMEDIA_NAME = ".nomedia"
  private const val MAX_SUBFOLDER_DEPTH = 3

  private val SUPPORTED_EXTENSIONS =
    setOf("mp3", "m4a", "mp4", "amr", "aac", "wav", "3gp", "3ga", "ogg", "opus", "flac", "awb")

  private val importMutex = Mutex()
  private val remoteCommandMutex = Mutex()
  private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var pendingPostCallJob: Job? = null
  @Volatile private var lastNoMediaEnsureKey: String = ""
  private const val MIN_SETTLED_AGE_MS = 2_500L

  fun suggestedInitialUri(): Uri? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      try {
        DocumentsContract.buildDocumentUri(
          "com.android.externalstorage.documents",
          "primary:Music/Recordings",
        )
      } catch (_: Exception) {
        null
      }
    } else {
      null
    }

  fun extractFolderLabel(treeUri: Uri): String {
    return try {
      val docId = DocumentsContract.getTreeDocumentId(treeUri)
      val clean = docId.substringAfter(':', docId).trim().trim('/')
      clean.ifBlank { treeUri.lastPathSegment.orEmpty().substringAfter(':', "Recordings") }
    } catch (_: Exception) {
      "Device Recordings"
    }
  }

  fun persistTreePermissionAndSave(context: Context, treeUri: Uri): String {
    val ctx = context.applicationContext
    val cr = ctx.contentResolver
    val takeFlags =
      Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    try {
      cr.takePersistableUriPermission(treeUri, takeFlags)
    } catch (_: Exception) {
      try {
        cr.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      } catch (e: Exception) {
        Log.w(TAG, "Could not persist SAF permission: ${e.message}")
      }
    }

    val label = extractFolderLabel(treeUri)
    val prefs = LocalPrefsStore(ctx)
    prefs.deviceCallFolderUri = treeUri.toString()
    prefs.deviceCallFolderLabel = label
    prefs.autoImportDeviceCallFolder = true

    if (prefs.hideDeviceCallFolderNomedia) {
      ensureNoMediaInSafFolder(ctx, treeUri)
    }
    CallMonitorService.start(ctx)
    return label
  }

  fun listAllDirectoryIds(context: Context, treeUri: Uri): List<String> {
    val result = mutableListOf<String>()
    try {
      val cr = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val visited = HashSet<String>()
      val queue = ArrayDeque<Pair<String, Int>>()
      queue.add(rootDocId to 0)
      visited.add(rootDocId)
      result += rootDocId

      while (queue.isNotEmpty()) {
        val (parentId, depth) = queue.removeFirst()
        if (depth >= MAX_SUBFOLDER_DEPTH) continue
        for (childId in listChildDirectoryIds(cr, treeUri, parentId)) {
          if (visited.add(childId)) {
            result += childId
            queue.add(childId to (depth + 1))
          }
        }
      }
    } catch (_: Exception) {}
    return result
  }

  fun hasPersistedReadGrant(context: Context, treeUri: Uri): Boolean {
    return try {
      context.contentResolver.persistedUriPermissions.any { perm ->
        perm.uri == treeUri && perm.isReadPermission
      }
    } catch (_: Exception) {
      false
    }
  }

  fun hasPersistedWriteGrant(context: Context, treeUri: Uri): Boolean {
    return try {
      context.contentResolver.persistedUriPermissions.any { perm ->
        perm.uri == treeUri && perm.isWritePermission
      }
    } catch (_: Exception) {
      false
    }
  }

  fun ensureNoMediaInSafFolder(context: Context, treeUri: Uri): Boolean {
    return try {
      val cr = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      var rootProtected = ensureNoMediaInSingleDocFolder(cr, treeUri, rootDocId)

      val queue = ArrayDeque<Pair<String, Int>>()
      queue.add(rootDocId to 0)
      while (queue.isNotEmpty()) {
        val (parentId, depth) = queue.removeFirst()
        if (depth >= 2) continue
        for (subDocId in listChildDirectoryIds(cr, treeUri, parentId)) {
          if (ensureNoMediaInSingleDocFolder(cr, treeUri, subDocId)) {
            rootProtected = true
          }
          queue.add(subDocId to (depth + 1))
        }
      }
      rootProtected
    } catch (e: Exception) {
      Log.w(TAG, "Could not create .nomedia in SAF folder tree: ${e.message}")
      false
    }
  }

  private fun ensureNoMediaInSingleDocFolder(
    cr: ContentResolver,
    treeUri: Uri,
    folderDocId: String,
  ): Boolean {
    return try {
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
      var alreadyExists = false
      cr.query(
        childrenUri,
        arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val name = cursor.getString(0).orEmpty()
          if (name.equals(NOMEDIA_NAME, ignoreCase = true)) {
            alreadyExists = true
            break
          }
        }
      }
      if (alreadyExists) return true

      val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, folderDocId)
      DocumentsContract.createDocument(
        cr,
        parentDocUri,
        "application/octet-stream",
        NOMEDIA_NAME,
      ) != null
    } catch (_: Exception) {
      false
    }
  }

  fun removeNoMediaFromSafFolder(context: Context, treeUri: Uri): Boolean {
    return try {
      val cr = context.contentResolver
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      var deletedAny = removeNoMediaInSingleDocFolder(cr, treeUri, rootDocId)

      val queue = ArrayDeque<Pair<String, Int>>()
      queue.add(rootDocId to 0)
      while (queue.isNotEmpty()) {
        val (parentId, depth) = queue.removeFirst()
        if (depth >= 2) continue
        for (subDocId in listChildDirectoryIds(cr, treeUri, parentId)) {
          if (removeNoMediaInSingleDocFolder(cr, treeUri, subDocId)) {
            deletedAny = true
          }
          queue.add(subDocId to (depth + 1))
        }
      }
      deletedAny
    } catch (_: Exception) {
      false
    }
  }

  private fun removeNoMediaInSingleDocFolder(
    cr: ContentResolver,
    treeUri: Uri,
    folderDocId: String,
  ): Boolean {
    return try {
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderDocId)
      var deleted = false
      cr.query(
        childrenUri,
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val docId = cursor.getString(0).orEmpty()
          val name = cursor.getString(1).orEmpty()
          if (name.equals(NOMEDIA_NAME, ignoreCase = true) && docId.isNotBlank()) {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            if (DocumentsContract.deleteDocument(cr, docUri)) {
              deleted = true
            }
          }
        }
      }
      deleted
    } catch (_: Exception) {
      false
    }
  }

  private fun listChildDirectoryIds(
    cr: ContentResolver,
    treeUri: Uri,
    parentDocId: String,
  ): List<String> {
    val result = mutableListOf<String>()
    try {
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
      cr.query(
        childrenUri,
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val docId = cursor.getString(0).orEmpty()
          val name = cursor.getString(1).orEmpty()
          val mime = cursor.getString(2).orEmpty()
          if (docId.isNotBlank() &&
            !name.startsWith(".") &&
            mime == DocumentsContract.Document.MIME_TYPE_DIR
          ) {
            result += docId
          }
        }
      }
    } catch (_: Exception) {}
    return result
  }

  fun scheduleImportAfterCallEnd(context: Context) {
    val appCtx = context.applicationContext
    val prefs = LocalPrefsStore(appCtx)
    if (prefs.deviceCallFolderUri.isBlank() || !prefs.autoImportDeviceCallFolder) return

    pendingPostCallJob?.cancel()
    pendingPostCallJob =
      backgroundScope.launch {
        // Two-stage post-call scan: catch fast recorders at 3.5s and slower OEM flushes at 12s.
        delay(3_500L)
        importNewRecordings(
          context = appCtx,
          maxFiles = 15,
          onlyModifiedWithinMs = 15 * 60_000L,
          refreshNoMedia = false,
        )
        delay(8_500L)
        importNewRecordings(
          context = appCtx,
          maxFiles = 15,
          onlyModifiedWithinMs = 15 * 60_000L,
          refreshNoMedia = false,
        )
      }
  }

  suspend fun publishConnectedFolderState(context: Context, statusText: String? = null) {
    val appCtx = context.applicationContext
    val uid = Firebase.auth.currentUser?.uid ?: return
    val prefs = LocalPrefsStore(appCtx)
    val label = prefs.deviceCallFolderLabel
    val repository = CallSyncRepository(appCtx)
    repository.updateRemoteSyncState(
      userId = uid,
      folderLabel = label,
      status = statusText,
      deviceId = DeviceIdentityManager.getDeviceId(appCtx),
      pendingBackupCount = PendingCloudUploadManager.pendingCountFlow.value.toLong(),
    )
  }

  fun handleRemoteSyncRequestIfNeeded(context: Context, remoteNonce: Long) {
    if (remoteNonce <= 0L) return
    val appCtx = context.applicationContext
    backgroundScope.launch {
      remoteCommandMutex.withLock {
        val prefs = LocalPrefsStore(appCtx)
        if (remoteNonce <= prefs.lastHandledRemoteSyncNonce) return@withLock
        prefs.lastHandledRemoteSyncNonce = remoteNonce

        val uid = Firebase.auth.currentUser?.uid ?: return@withLock
        AppCheckInitializer.configureAppCheck(appCtx)
        val repository = CallSyncRepository(appCtx)
        val myDeviceId = DeviceIdentityManager.getDeviceId(appCtx)

        if (prefs.deviceCallFolderUri.isBlank()) {
          repository.updateRemoteSyncState(
            userId = uid,
            folderLabel = "",
            status = "ফোনে এখনো Music/Recordings ফোল্ডার নির্বাচন করা হয়নি",
            deviceId = myDeviceId,
            pendingBackupCount = PendingCloudUploadManager.pendingCountFlow.value.toLong(),
          )
          return@withLock
        }

        repository.updateRemoteSyncState(
          userId = uid,
          folderLabel = prefs.deviceCallFolderLabel,
          status = "ফোনের ফোল্ডার স্ক্যান ও আপলোড চলছে...",
          deviceId = myDeviceId,
          pendingBackupCount = PendingCloudUploadManager.pendingCountFlow.value.toLong(),
        )

        val outcome =
          importNewRecordings(
            context = appCtx,
            maxFiles = 50,
            onlyModifiedWithinMs = null,
          )
        repository.updateRemoteSyncState(
          userId = uid,
          folderLabel = prefs.deviceCallFolderLabel,
          status = outcome.summaryMessage.take(195),
          deviceId = myDeviceId,
          pendingBackupCount = PendingCloudUploadManager.pendingCountFlow.value.toLong(),
        )
      }
    }
  }

  private data class FolderVisitNode(
    val docId: String,
    val folderCategory: String,
    val depth: Int,
  )

  private data class SafAudioCandidate(
    val docId: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val folderCategory: String,
  ) {
    val signatureKey: String
      get() = "$folderCategory|$displayName|$sizeBytes|$lastModifiedMs"
  }

  suspend fun importNewRecordings(
    context: Context,
    maxFiles: Int = 50,
    onlyModifiedWithinMs: Long? = null,
    refreshNoMedia: Boolean = true,
  ): FolderImportOutcome =
    withContext(Dispatchers.IO) {
      importMutex.withLock {
        val appCtx = context.applicationContext
        val prefs = LocalPrefsStore(appCtx)
        val rawUri = prefs.deviceCallFolderUri
        if (rawUri.isBlank()) {
          return@withLock FolderImportOutcome(
            importedCount = 0,
            hiddenOriginalsCount = 0,
            noMediaProtected = false,
            summaryMessage = "কোনো ডিভাইস রেকর্ডিং ফোল্ডার নির্বাচন করা হয়নি",
          )
        }

        val treeUri =
          try {
            Uri.parse(rawUri)
          } catch (_: Exception) {
            return@withLock FolderImportOutcome(
              importedCount = 0,
              hiddenOriginalsCount = 0,
              noMediaProtected = false,
              summaryMessage = "নির্বাচিত ফোল্ডারের পাথ সঠিক নয় — পুনরায় নির্বাচন করুন",
            )
          }

        val noMediaOk =
          if (prefs.hideDeviceCallFolderNomedia && (refreshNoMedia || lastNoMediaEnsureKey != rawUri)) {
            val protected = ensureNoMediaInSafFolder(appCtx, treeUri)
            if (protected) lastNoMediaEnsureKey = rawUri
            protected
          } else {
            prefs.hideDeviceCallFolderNomedia && lastNoMediaEnsureKey == rawUri
          }

        val rootShortLabel =
          prefs.deviceCallFolderLabel
            .trim('/')
            .substringAfterLast('/', prefs.deviceCallFolderLabel)
            .ifBlank { "Recordings" }

        val nowMs = System.currentTimeMillis()
        val allAudioFiles = queryAudioCandidates(appCtx.contentResolver, treeUri, rootShortLabel)
        val unimported =
          allAudioFiles
            .asSequence()
            .filter { item ->
              // Wait briefly until OEM Recorder finishes writing & flushing headers
              item.lastModifiedMs <= 0L || (nowMs - item.lastModifiedMs) >= MIN_SETTLED_AGE_MS
            }
            .filter { item ->
              onlyModifiedWithinMs == null ||
                (nowMs - item.lastModifiedMs) <= onlyModifiedWithinMs
            }
            .filter { !prefs.isDeviceFileImported(it.signatureKey) }
            .sortedBy { it.lastModifiedMs }
            .toList()

        val candidates = unimported.take(maxFiles)
        val remainingCount = (unimported.size - candidates.size).coerceAtLeast(0)

        if (candidates.isEmpty()) {
          val pendingCount = PendingCloudUploadManager.pendingCountFlow.value
          val msg =
            when {
              pendingCount > 0 && PendingCloudUploadManager.isNetworkAvailable(appCtx) -> {
                val flushed = PendingCloudUploadManager.flushPendingUploads(appCtx)
                if (flushed > 0) {
                  "অফলাইনে থাকা ${flushed}টি ব্যাকআপ রেকর্ডিং ওয়েবসাইটে পাঠানো হয়েছে ✓"
                } else {
                  "অফলাইন ব্যাকআপ ভল্টে ${pendingCount}টি রেকর্ডিং অপেক্ষমাণ আছে"
                }
              }
              pendingCount > 0 ->
                "অফলাইন ভল্টে ${pendingCount}টি নতুন রেকর্ডিং ব্যাকআপ আছে — ইন্টারনেট এলেই ওয়েবসাইটে যাবে"
              allAudioFiles.isNotEmpty() ->
                "সকল ফোল্ডারের ${allAudioFiles.size}টি রেকর্ডিং ইতিমধ্যে ক্লাউড ভল্টে সিঙ্ক করা আছে ✓"
              else ->
                "নির্বাচিত ফোল্ডার ও সাব-ফোল্ডারে কোনো অডিও ফাইল পাওয়া যায়নি"
            }
          return@withLock FolderImportOutcome(
            importedCount = 0,
            hiddenOriginalsCount = 0,
            noMediaProtected = noMediaOk,
            summaryMessage = msg,
          )
        }

        val canDeleteOriginals =
          prefs.moveAndHideImportedFiles && hasPersistedWriteGrant(appCtx, treeUri)
        val isOnlineNow = PendingCloudUploadManager.isNetworkAvailable(appCtx)

        var importedCount = 0
        var hiddenOriginalsCount = 0
        var skippedShortCount = 0
        var skippedFilteredCount = 0
        val minDurationSec = prefs.minRecordingDurationSeconds
        val callFilterConfig = prefs.getCallRecordingFilterConfig()

        for (candidate in candidates) {
          val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, candidate.docId)
          val ext = candidate.displayName.substringAfterLast('.', "m4a").lowercase(Locale.US)
          val (rawVaultFile, rawDisplayFileName) =
            HiddenVaultStorage.createHiddenImportedFile(
              context = appCtx,
              originalExtension = ext,
              timestampMs = candidate.lastModifiedMs,
            )

          val copied = copyUriToFile(appCtx.contentResolver, docUri, rawVaultFile)
          if (!copied || !rawVaultFile.exists() || rawVaultFile.length() <= 0L) {
            rawVaultFile.delete()
            continue
          }

          val compatTarget =
            HiddenVaultStorage.createHiddenImportedFile(
              context = appCtx,
              originalExtension = "m4a",
              timestampMs = candidate.lastModifiedMs,
            ).first
          val compatResult =
            AudioWebCompatConverter.ensureBrowserPlayableFile(
              sourceFile = rawVaultFile,
              originalExtension = ext,
              rawMime = candidate.mimeType,
              transcodedOutputFile = compatTarget,
            )
          val finalVaultFile = compatResult.file
          val finalDisplayFileName =
            if (compatResult.transcodedForWeb) {
              rawDisplayFileName.substringBeforeLast('.') + ".m4a"
            } else {
              rawDisplayFileName
            }
          val finalMimeType = compatResult.mimeType

          val durationSec = extractDurationSeconds(finalVaultFile)
          if (minDurationSec > 0 && durationSec in 1L until minDurationSec.toLong()) {
            try {
              finalVaultFile.delete()
              if (rawVaultFile.absolutePath != finalVaultFile.absolutePath) {
                rawVaultFile.delete()
              }
            } catch (_: Exception) {}
            prefs.markDeviceFileImported(candidate.signatureKey)
            skippedShortCount += 1
            continue
          }
          val parsed = parsePhoneAndContactFromFilename(candidate.displayName)
          val folderCategory = candidate.folderCategory.trim().take(32)
          val folderLower = folderCategory.lowercase(Locale.US)
          val isNonCallFolder =
            folderLower.contains("interview") ||
              folderLower.contains("meeting") ||
              folderLower.contains("standard") ||
              folderLower.contains("voice") ||
              folderLower.contains("memo")

          val finalPhone: String
          val finalContact: String
          val finalDirection: CallDirection

          if (isNonCallFolder) {
            finalDirection = CallDirection.MANUAL
            finalPhone = folderCategory.ifBlank { "ভয়েস রেকর্ডিং" }.take(60)
            finalContact =
              cleanTitleFromFilename(candidate.displayName)
                .ifBlank { parsed.second.ifBlank { candidate.displayName.substringBeforeLast('.') } }
                .take(100)
          } else {
            val resolved =
              CallDetailsResolver.enrichFromCallLog(
                context = appCtx,
                currentPhone = parsed.first.ifBlank { folderCategory.ifBlank { "সিস্টেম কল" } },
                currentContact = parsed.second,
                currentDirection = CallDirection.INCOMING,
                callStartEpochMs = candidate.lastModifiedMs,
              )
            finalPhone = resolved.phoneNumber
            finalContact = resolved.contactName
            finalDirection = resolved.direction
          }

          if (finalDirection != CallDirection.MANUAL) {
            val filterDecision =
              CallRecordingFilterEvaluator.shouldRecordCall(
                config = callFilterConfig,
                direction = finalDirection,
                phoneNumber = finalPhone,
                contactName = finalContact,
              )
            if (!filterDecision.allowed) {
              try {
                finalVaultFile.delete()
                if (rawVaultFile.absolutePath != finalVaultFile.absolutePath) {
                  rawVaultFile.delete()
                }
              } catch (_: Exception) {}
              prefs.markDeviceFileImported(candidate.signatureKey)
              skippedFilteredCount += 1
              continue
            }
          }

          val tags =
            if (folderCategory.isNotBlank()) listOf(folderCategory) else emptyList()

          val ownerUid =
            try {
              Firebase.auth.currentUser?.uid
            } catch (_: Exception) {
              null
            }
              ?.takeIf { it.isNotBlank() }
              ?: prefs.lastSignedInUserId

          PendingCloudUploadManager.enqueue(
            context = appCtx,
            item =
              PendingCloudUploadItem(
                targetRecordingId =
                  "rec_${UUID.randomUUID().toString().replace("-", "").take(20)}",
                ownerUserId = ownerUid,
                signatureKey = candidate.signatureKey,
                localVaultPath = finalVaultFile.absolutePath,
                displayFileName = finalDisplayFileName,
                phoneNumber = finalPhone,
                contactName = finalContact,
                callDirection = finalDirection.name,
                durationSeconds = durationSec,
                fileSizeBytes = finalVaultFile.length(),
                notes =
                  "${folderCategory.ifBlank { "সিস্টেম ফোল্ডার" }} থেকে সংগৃহীত (${candidate.displayName})",
                tags = tags,
                audioMimeType = finalMimeType,
                serverInfo =
                  if (isOnlineNow) {
                    "ডিভাইস রেকর্ডিং থেকে গোপন ভল্টে ও ওয়েবসাইটে সিঙ্কড ✓"
                  } else {
                    "অফলাইন ভল্টে ব্যাকআপ সম্পন্ন — ইন্টারনেট পেলেই ওয়েবসাইটে যাবে"
                  },
              ),
          )

          // Mark imported only AFTER the item is durably persisted to the upload queue.
          prefs.markDeviceFileImported(candidate.signatureKey)

          importedCount += 1

          if (canDeleteOriginals) {
            try {
              if (DocumentsContract.deleteDocument(appCtx.contentResolver, docUri)) {
                hiddenOriginalsCount += 1
              }
            } catch (e: Exception) {
              Log.w(TAG, "Could not remove original SAF file ${candidate.displayName}: ${e.message}")
            }
          }
        }

        val uploadedNow =
          if (PendingCloudUploadManager.isNetworkAvailable(appCtx)) {
            PendingCloudUploadManager.flushPendingUploads(appCtx)
          } else {
            0
          }
        val queuedRemaining = PendingCloudUploadManager.pendingCountFlow.value

        val remainingNote =
          if (remainingCount > 0) " (আরও ${remainingCount}টি বাকি আছে — স্বয়ংক্রিয়ভাবে চলবে)" else ""
        val skippedNote =
          buildString {
            if (skippedShortCount > 0) append(" • ${skippedShortCount}টি ছোট কল বাদ")
            if (skippedFilteredCount > 0) append(" • ${skippedFilteredCount}টি ফিল্টারে বাদ")
          }
        val summary =
          when {
            importedCount > 0 && uploadedNow > 0 && hiddenOriginalsCount > 0 ->
              "${uploadedNow}টি নতুন রেকর্ডিং ওয়েবসাইটে পাঠানো হয়েছে ও পাবলিক ফাইল লুকানো হয়েছে ✓$skippedNote$remainingNote"
            importedCount > 0 && uploadedNow > 0 ->
              "${uploadedNow}টি নতুন রেকর্ডিং ওয়েবসাইটে স্বয়ংক্রিয়ভাবে আপলোড হয়েছে ✓$skippedNote$remainingNote"
            importedCount > 0 && queuedRemaining > 0 ->
              "${importedCount}টি নতুন রেকর্ডিং অফলাইন ভল্টে ব্যাকআপ হয়েছে (${queuedRemaining}টি অপেক্ষমাণ — ইন্টারনেট চালু হলেই ওয়েবসাইটে যাবে) ✓$skippedNote$remainingNote"
            importedCount > 0 ->
              "${importedCount}টি নতুন রেকর্ডিং গোপন ভল্টে সংরক্ষিত হয়েছে ✓$skippedNote$remainingNote"
            skippedShortCount > 0 ->
              "${skippedShortCount}টি ছোট কল (${minDurationSec}s-এর কম) রুল অনুযায়ী বাদ দেওয়া হয়েছে$remainingNote"
            else ->
              "নতুন রেকর্ডিং ইম্পোর্ট করা যায়নি — ফোল্ডার অনুমতি যাচাই করুন"
          }

        val uid = Firebase.auth.currentUser?.uid
        if (uid != null && uploadedNow > 0) {
          val repository = CallSyncRepository(appCtx)
          withTimeoutOrNull(12_000L) {
            repository.updateRemoteSyncState(
              userId = uid,
              folderLabel = prefs.deviceCallFolderLabel,
              status = summary,
              deviceId = DeviceIdentityManager.getDeviceId(appCtx),
              pendingBackupCount = queuedRemaining.toLong(),
            )
          }
        }

        FolderImportOutcome(
          importedCount = importedCount,
          hiddenOriginalsCount = hiddenOriginalsCount,
          noMediaProtected = noMediaOk,
          summaryMessage = summary,
        )
      }
    }

  private fun queryAudioCandidates(
    cr: ContentResolver,
    treeUri: Uri,
    rootLabel: String,
  ): List<SafAudioCandidate> {
    val result = mutableListOf<SafAudioCandidate>()
    val visitedFolders = HashSet<String>()
    val queue = ArrayDeque<FolderVisitNode>()

    try {
      val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
      queue.add(FolderVisitNode(docId = rootDocId, folderCategory = rootLabel, depth = 0))
      visitedFolders.add(rootDocId)

      val projection =
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE,
          DocumentsContract.Document.COLUMN_SIZE,
          DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

      while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        val childrenUri =
          DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, current.docId)
        try {
          cr.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

            while (cursor.moveToNext()) {
              val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
              val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
              val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
              val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
              val modified = if (modIdx >= 0) cursor.getLong(modIdx) else 0L

              if (docId.isBlank() || name.isBlank()) continue
              if (name.startsWith(".")) continue

              if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                if (current.depth < MAX_SUBFOLDER_DEPTH && visitedFolders.add(docId)) {
                  queue.add(
                    FolderVisitNode(
                      docId = docId,
                      folderCategory = name.trim().ifBlank { current.folderCategory },
                      depth = current.depth + 1,
                    )
                  )
                }
                continue
              }

              if (size <= 256L) continue

              val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
              val isAudio =
                SUPPORTED_EXTENSIONS.contains(ext) ||
                  mime.startsWith("audio/") ||
                  mime == "video/3gpp" ||
                  mime == "application/ogg"
              if (!isAudio) continue

              result +=
                SafAudioCandidate(
                  docId = docId,
                  displayName = name,
                  mimeType = mime,
                  sizeBytes = size,
                  lastModifiedMs = modified,
                  folderCategory = current.folderCategory,
                )
            }
          }
        } catch (inner: Exception) {
          Log.w(TAG, "Error querying SAF subfolder ${current.folderCategory}: ${inner.message}")
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Error querying SAF folder tree: ${e.message}")
    }
    return result
  }

  private fun copyUriToFile(
    cr: ContentResolver,
    docUri: Uri,
    destFile: File,
  ): Boolean {
    return try {
      destFile.parentFile?.mkdirs()
      cr.openInputStream(docUri)?.use { input ->
        FileOutputStream(destFile).use { output ->
          val buffer = ByteArray(16_384)
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
          }
          output.flush()
        }
      } ?: return false
      true
    } catch (e: Exception) {
      Log.w(TAG, "Copy SAF file failed: ${e.message}")
      false
    }
  }

  private fun extractDurationSeconds(file: File): Long {
    val retriever = MediaMetadataRetriever()
    return try {
      retriever.setDataSource(file.absolutePath)
      val ms =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      (ms / 1000L).coerceAtLeast(1L)
    } catch (_: Exception) {
      1L
    } finally {
      try {
        retriever.release()
      } catch (_: Exception) {}
    }
  }

  private fun cleanTitleFromFilename(fileName: String): String {
    return fileName
      .substringBeforeLast('.')
      .replace('_', ' ')
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  private fun parsePhoneAndContactFromFilename(fileName: String): Pair<String, String> {
    val base = fileName.substringBeforeLast('.')
    val parenName =
      Regex("\\(([^()0-9+][^()]{1,40})\\)").find(base)?.groupValues?.getOrNull(1)?.trim() ?: ""
    val atName =
      Regex("Call@([^(@_]+)").find(base)?.groupValues?.getOrNull(1)?.trim() ?: ""
    val contact = parenName.ifBlank { atName }

    // Inspect token-by-token so OPPO/ColorOS names like "01328447970-2612191529" don't merge the
    // hyphen and standalone timestamps like "2612191529" aren't mistaken for phone numbers.
    val tokens = base.split(Regex("[\\s_\\-()]+")).map { it.trim() }.filter { it.isNotEmpty() }
    val validPhones =
      tokens.mapNotNull { token ->
        val cleaned = token.filter { it.isDigit() || it == '+' }
        val digitsOnly = cleaned.filter { it.isDigit() }
        if (digitsOnly.length < 7 || digitsOnly.length > 15) return@mapNotNull null
        if (looksLikeTimestamp(digitsOnly) && !cleaned.startsWith("+")) return@mapNotNull null
        cleaned
      }
    val preferredPhone =
      validPhones.firstOrNull { it.startsWith("+") || it.startsWith("01") || it.startsWith("880") }
        ?: validPhones.firstOrNull()
        ?: ""
    return preferredPhone to contact
  }

  private fun looksLikeTimestamp(digits: String): Boolean {
    // Matches YYMMDDHHMM (10), YYMMDDHHMMSS (12), YYYYMMDDHHMM (12), YYYYMMDDHHMMSS (14)
    if (digits.length == 10 && digits.startsWith("2")) {
      val mm = digits.substring(2, 4).toIntOrNull() ?: 99
      val dd = digits.substring(4, 6).toIntOrNull() ?: 99
      val hh = digits.substring(6, 8).toIntOrNull() ?: 99
      val min = digits.substring(8, 10).toIntOrNull() ?: 99
      return mm in 1..12 && dd in 1..31 && hh in 0..23 && min in 0..59
    }
    if (digits.length == 12 && digits.startsWith("20")) {
      val mm = digits.substring(4, 6).toIntOrNull() ?: 99
      val dd = digits.substring(6, 8).toIntOrNull() ?: 99
      val hh = digits.substring(8, 10).toIntOrNull() ?: 99
      val min = digits.substring(10, 12).toIntOrNull() ?: 99
      return mm in 1..12 && dd in 1..31 && hh in 0..23 && min in 0..59
    }
    if (digits.length == 14 && digits.startsWith("20")) {
      val mm = digits.substring(4, 6).toIntOrNull() ?: 99
      val dd = digits.substring(6, 8).toIntOrNull() ?: 99
      val hh = digits.substring(8, 10).toIntOrNull() ?: 99
      val min = digits.substring(10, 12).toIntOrNull() ?: 99
      val sec = digits.substring(12, 14).toIntOrNull() ?: 99
      return mm in 1..12 && dd in 1..31 && hh in 0..23 && min in 0..59 && sec in 0..59
    }
    return false
  }
}
