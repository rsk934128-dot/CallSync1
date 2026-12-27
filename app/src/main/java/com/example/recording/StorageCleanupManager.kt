package com.example.recording

import android.content.Context
import com.example.data.LocalPrefsStore
import com.example.model.CallRecording
import java.io.File

data class StorageCleanupSummary(
  val localFileCount: Int = 0,
  val totalLocalBytes: Long = 0L,
  val starredCount: Int = 0,
  val eligibleCount: Int = 0,
  val eligibleBytes: Long = 0L,
  val queuedProtectedCount: Int = 0,
  val lastCleanupEpochMs: Long = 0L,
  val lastCleanupDeletedCount: Int = 0,
  val lastCleanupFreedBytes: Long = 0L,
)

data class StorageCleanupResult(
  val deletedCount: Int,
  val freedBytes: Long,
)

/**
 * Manages local phone vault retention safely: protects starred/favorite calls and unsynced
 * offline backup queue items, and cleans up only unstarred local audio files older than the
 * configured retention period (default 30 days) without removing cloud records.
 */
object StorageCleanupManager {
  const val DEFAULT_RETENTION_DAYS = 30
  const val DAY_MS = 24L * 60L * 60L * 1000L

  /**
   * Persists the local vault paths belonging to starred recordings so headless background
   * WorkManager sweeps never accidentally purge a starred file even when offline.
   */
  fun syncProtectedStarredPaths(
    context: Context,
    userId: String,
    recordings: List<CallRecording>,
  ) {
    if (userId.isBlank()) return
    val prefs = LocalPrefsStore(context)
    val starredIds = prefs.getStarredRecordingIds(userId)
    val protectedPaths = LinkedHashSet<String>()
    for (rec in recordings) {
      if (!rec.starred && rec.id !in starredIds) continue
      if (rec.localFilePath.isNotBlank()) {
        protectedPaths.add(rec.localFilePath)
        val direct = File(rec.localFilePath)
        if (direct.exists()) {
          protectedPaths.add(direct.canonicalPathSafe())
        }
      }
      val resolved =
        HiddenVaultStorage.resolvePlayableFile(
          context = context,
          localFilePath = rec.localFilePath,
          recordingId = rec.id,
          fileName = rec.fileName,
        )
      if (resolved != null) {
        protectedPaths.add(resolved.absolutePath)
        protectedPaths.add(resolved.canonicalPathSafe())
      }
    }
    prefs.setProtectedStarredPaths(userId, protectedPaths)
  }

  fun computeSummary(
    context: Context,
    userId: String,
    recordings: List<CallRecording>,
    retentionDays: Int = DEFAULT_RETENTION_DAYS,
    nowEpochMs: Long = System.currentTimeMillis(),
  ): StorageCleanupSummary {
    val prefs = LocalPrefsStore(context)
    val starredIds = prefs.getStarredRecordingIds(userId)
    val protectedStarredPaths = prefs.getProtectedStarredPaths(userId)
    val vaultFiles = HiddenVaultStorage.listLocalVaultFiles(context)
    val cutoffMs = nowEpochMs - retentionDays.toLong().coerceAtLeast(1L) * DAY_MS

    val matchedPaths = HashSet<String>()
    var eligibleCount = 0
    var eligibleBytes = 0L
    var queuedProtectedCount = 0

    for (rec in recordings) {
      val resolved =
        HiddenVaultStorage.resolvePlayableFile(
          context = context,
          localFilePath = rec.localFilePath,
          recordingId = rec.id,
          fileName = rec.fileName,
        ) ?: continue
      val path = resolved.canonicalPathSafe()
      if (!matchedPaths.add(path)) continue

      val isQueued = PendingCloudUploadManager.isRecordingQueued(rec.id)
      if (isQueued) {
        queuedProtectedCount += 1
        continue
      }
      if (rec.starred || rec.id in starredIds || path in protectedStarredPaths || resolved.absolutePath in protectedStarredPaths) {
        continue
      }

      val ageTimestampMs = recordingTimestampMs(rec, resolved)
      if (ageTimestampMs <= cutoffMs) {
        eligibleCount += 1
        eligibleBytes += resolved.length()
      }
    }

    // Also inspect any orphaned vault files not linked to a loaded recording.
    for (file in vaultFiles) {
      val path = file.canonicalPathSafe()
      if (path in matchedPaths) continue
      if (isFileProtected(file, recordings, starredIds, protectedStarredPaths)) continue
      if (file.lastModified() in 1L..cutoffMs) {
        eligibleCount += 1
        eligibleBytes += file.length()
      }
    }

    return StorageCleanupSummary(
      localFileCount = vaultFiles.size,
      totalLocalBytes = vaultFiles.sumOf { it.length() },
      starredCount = recordings.count { it.starred || it.id in starredIds },
      eligibleCount = eligibleCount,
      eligibleBytes = eligibleBytes,
      queuedProtectedCount = queuedProtectedCount,
      lastCleanupEpochMs = prefs.lastAutoCleanupEpochMs,
      lastCleanupDeletedCount = prefs.lastAutoCleanupDeletedCount,
      lastCleanupFreedBytes = prefs.lastAutoCleanupFreedBytes,
    )
  }

  /**
   * Deletes unstarred local audio files older than [retentionDays].
   * Always protects starred recordings, queued offline backups, and active playback.
   * When [allowOrphanVaultPurge] is false (e.g. headless offline run without a loaded
   * recordings list), only unstarred cloud-cache files and stale .tmp exports are purged
   * so unverified local `.cs_*.vault` originals are never deleted by mistake.
   */
  fun cleanupExpiredUnstarredLocalFiles(
    context: Context,
    userId: String,
    recordings: List<CallRecording>,
    retentionDays: Int = DEFAULT_RETENTION_DAYS,
    activeRecordingId: String? = null,
    allowOrphanVaultPurge: Boolean = true,
    nowEpochMs: Long = System.currentTimeMillis(),
  ): StorageCleanupResult {
    val prefs = LocalPrefsStore(context)
    val starredIds = prefs.getStarredRecordingIds(userId)
    val protectedStarredPaths = LinkedHashSet(prefs.getProtectedStarredPaths(userId))
    if (recordings.isNotEmpty() && userId.isNotBlank()) {
      syncProtectedStarredPaths(context, userId, recordings)
      protectedStarredPaths.addAll(prefs.getProtectedStarredPaths(userId))
    }
    val cutoffMs = nowEpochMs - retentionDays.toLong().coerceAtLeast(1L) * DAY_MS

    val protectedPaths = HashSet<String>()
    val handledPaths = HashSet<String>()
    var deletedCount = 0
    var freedBytes = 0L

    for (rec in recordings) {
      val resolved =
        HiddenVaultStorage.resolvePlayableFile(
          context = context,
          localFilePath = rec.localFilePath,
          recordingId = rec.id,
          fileName = rec.fileName,
        ) ?: continue
      val path = resolved.canonicalPathSafe()
      if (!handledPaths.add(path)) continue

      val isProtected =
        rec.id == activeRecordingId ||
          rec.starred ||
          rec.id in starredIds ||
          path in protectedStarredPaths ||
          resolved.absolutePath in protectedStarredPaths ||
          PendingCloudUploadManager.isRecordingQueued(rec.id)
      if (isProtected) {
        protectedPaths.add(path)
        continue
      }

      val ageTimestampMs = recordingTimestampMs(rec, resolved)
      if (ageTimestampMs <= cutoffMs) {
        val bytes = resolved.length()
        if (resolved.delete()) {
          deletedCount += 1
          freedBytes += bytes
        }
        val cloudCache =
          HiddenVaultStorage.createCloudCacheVaultFile(context, rec.id, rec.fileName)
        if (cloudCache.exists() && cloudCache.canonicalPathSafe() != path) {
          val cacheBytes = cloudCache.length()
          if (cloudCache.delete()) {
            deletedCount += 1
            freedBytes += cacheBytes
          }
        }
      }
    }

    // Remove expired orphaned vault files that are neither starred, queued, nor currently playing.
    val vaultFiles = HiddenVaultStorage.listLocalVaultFiles(context)
    for (file in vaultFiles) {
      val path = file.canonicalPathSafe()
      if (path in handledPaths || path in protectedPaths) continue
      if (isFileProtected(file, recordings, starredIds, protectedStarredPaths)) continue
      val isCloudCache = file.name.startsWith(".cloud_") && file.name.endsWith(".vault")
      if (!allowOrphanVaultPurge && !isCloudCache) continue
      if (isCloudCache && isStarredCloudCache(file.name, starredIds)) continue
      if (file.lastModified() in 1L..cutoffMs) {
        val bytes = file.length()
        if (file.delete()) {
          deletedCount += 1
          freedBytes += bytes
        }
      }
    }

    // Clear stale temporary shared audio exports (>24h).
    AudioShareHelper.pruneOldSharedFiles(context)

    // Prune orphaned .tmp files older than 24h created during interrupted atomic writes.
    val tmpCutoffMs = nowEpochMs - DAY_MS
    try {
      context.applicationContext.filesDir.listFiles()?.forEach { file ->
        if (file.isFile && file.name.endsWith(".tmp") && file.lastModified() in 1L..tmpCutoffMs) {
          val bytes = file.length()
          if (file.delete()) {
            deletedCount += 1
            freedBytes += bytes
          }
        }
      }
    } catch (_: Exception) {}

    prefs.lastAutoCleanupEpochMs = nowEpochMs
    prefs.lastAutoCleanupDeletedCount = deletedCount
    prefs.lastAutoCleanupFreedBytes = freedBytes
    return StorageCleanupResult(deletedCount = deletedCount, freedBytes = freedBytes)
  }

  private fun isStarredCloudCache(fileName: String, starredIds: Set<String>): Boolean {
    if (!fileName.startsWith(".cloud_") || !fileName.endsWith(".vault")) return false
    val rawId = fileName.removePrefix(".cloud_").removeSuffix(".vault")
    return starredIds.any { id ->
      val safeId = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
      safeId.isNotBlank() && safeId == rawId
    }
  }

  private fun recordingTimestampMs(recording: CallRecording, file: File): Long {
    val recMs = recording.createdAt?.toDate()?.time ?: recording.updatedAt?.toDate()?.time ?: 0L
    return if (recMs > 0L) recMs else file.lastModified()
  }

  private fun isFileProtected(
    file: File,
    recordings: List<CallRecording>,
    starredIds: Set<String>,
    protectedStarredPaths: Set<String>,
  ): Boolean {
    val fileName = file.name
    val canonical = file.canonicalPathSafe()
    if (canonical in protectedStarredPaths || file.absolutePath in protectedStarredPaths) {
      return true
    }
    if (isStarredCloudCache(fileName, starredIds)) {
      return true
    }
    return PendingCloudUploadManager.pendingItemsFlow.value.any { item ->
      item.localVaultPath == file.absolutePath ||
        item.localVaultPath == canonical ||
        (item.targetRecordingId.isNotBlank() && fileName.contains(item.targetRecordingId)) ||
        (item.displayFileName.isNotBlank() && fileName == item.displayFileName)
    } ||
      recordings.any { rec ->
        (rec.starred || rec.id in starredIds || PendingCloudUploadManager.isRecordingQueued(rec.id)) &&
          (rec.localFilePath == file.absolutePath ||
            rec.localFilePath == canonical ||
            (rec.id.isNotBlank() && fileName.contains(rec.id)) ||
            (rec.fileName.isNotBlank() && fileName == rec.fileName))
      }
  }

  private fun File.canonicalPathSafe(): String =
    try {
      canonicalPath
    } catch (_: Exception) {
      absolutePath
    }
}
