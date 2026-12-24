package com.example.recording

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.model.CallRecording
import com.example.ui.security.AppLockController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copies a playable vault recording into cacheDir/shared_audio with a clean readable filename
 * and shares it via Android's FileProvider (ACTION_SEND) without requesting broad storage access.
 */
object AudioShareHelper {
  const val SHARED_AUDIO_DIR_NAME = "shared_audio"
  private const val MAX_TEMP_AGE_MS = 24L * 60L * 60L * 1000L

  fun getSharedCacheDir(context: Context): File =
    File(context.applicationContext.cacheDir, SHARED_AUDIO_DIR_NAME).apply { mkdirs() }

  fun pruneOldSharedFiles(context: Context, maxAgeMs: Long = MAX_TEMP_AGE_MS): Int {
    val dir = File(context.applicationContext.cacheDir, SHARED_AUDIO_DIR_NAME)
    if (!dir.exists()) return 0
    val now = System.currentTimeMillis()
    var removed = 0
    dir.listFiles()?.forEach { file ->
      if (file.isFile && (maxAgeMs <= 0L || now - file.lastModified() >= maxAgeMs)) {
        if (file.delete()) removed += 1
      }
    }
    return removed
  }

  suspend fun prepareShareFile(
    context: Context,
    sourceFile: File,
    recording: CallRecording,
  ): File =
    withContext(Dispatchers.IO) {
      pruneOldSharedFiles(context)
      val dir = getSharedCacheDir(context)
      val extension = resolveFileExtension(recording.fileName, recording.audioMimeType)
      val safePhone =
        recording.contactName
          .ifBlank { recording.phoneNumber }
          .replace(Regex("[^a-zA-Z0-9\\u0980-\\u09FF_-]+"), "_")
          .trim('_')
          .take(32)
          .ifBlank { "call" }
      val recDate = recording.createdAt?.toDate() ?: recording.updatedAt?.toDate() ?: Date()
      val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(recDate)
      val targetFile = File(dir, "callsync_${safePhone}_$stamp.$extension")
      sourceFile.copyTo(targetFile, overwrite = true)
      targetFile
    }

  fun launchShareSheet(
    activityContext: Context,
    sharedFile: File,
    recording: CallRecording,
  ): Result<Unit> =
    runCatching {
      val authority = "${activityContext.packageName}.fileprovider"
      val contentUri = FileProvider.getUriForFile(activityContext, authority, sharedFile)
      val mimeType = recording.audioMimeType.ifBlank { "audio/mp4" }
      val titleLabel = recording.contactName.ifBlank { recording.phoneNumber.ifBlank { "কল রেকর্ডিং" } }
      val shareIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = mimeType
          putExtra(Intent.EXTRA_STREAM, contentUri)
          putExtra(Intent.EXTRA_SUBJECT, "CallSync: $titleLabel")
          putExtra(Intent.EXTRA_TEXT, "কল রেকর্ডিং — $titleLabel")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      val chooser =
        Intent.createChooser(shareIntent, "অডিও শেয়ার করুন").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      AppLockController.suppressNextBackgroundLock()
      activityContext.startActivity(chooser)
    }

  private fun resolveFileExtension(fileName: String, mimeType: String): String {
    val extFromName =
      fileName
        .substringAfterLast('.', missingDelimiterValue = "")
        .lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]"), "")
    if (extFromName in setOf("m4a", "mp3", "wav", "aac", "amr", "ogg", "3gp")) {
      return extFromName
    }
    return when {
      mimeType.contains("mpeg", ignoreCase = true) -> "mp3"
      mimeType.contains("wav", ignoreCase = true) -> "wav"
      mimeType.contains("amr", ignoreCase = true) -> "amr"
      mimeType.contains("ogg", ignoreCase = true) -> "ogg"
      mimeType.contains("3gpp", ignoreCase = true) -> "3gp"
      else -> "m4a"
    }
  }
}
