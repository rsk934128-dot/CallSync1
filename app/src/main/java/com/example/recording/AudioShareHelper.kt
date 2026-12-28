package com.example.recording

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.CallRecording
import com.example.ui.security.AppLockController
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copies a playable vault recording into cacheDir/shared_audio for FileProvider sharing,
 * or saves it directly to Downloads/CallSync via zero-permission MediaStore.Downloads (API 29+).
 */
object AudioShareHelper {
  const val SHARED_AUDIO_DIR_NAME = "shared_audio"
  const val DOWNLOADS_SUBDIR = "CallSync"
  private const val MAX_TEMP_AGE_MS = 24L * 60L * 60L * 1000L

  sealed interface DownloadOutcome {
    data class SavedToDownloads(val fileName: String, val folderLabel: String) : DownloadOutcome

    data class NeedsDocumentPicker(
      val sourceFile: File,
      val fileName: String,
      val mimeType: String,
    ) : DownloadOutcome
  }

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

  fun buildExportFileName(recording: CallRecording): String {
    val extension = resolveFileExtension(recording.fileName, recording.audioMimeType)
    val safeLabel =
      recording.contactName
        .ifBlank { recording.phoneNumber }
        .replace(Regex("[^a-zA-Z0-9\\u0980-\\u09FF_-]+"), "_")
        .trim('_')
        .take(32)
        .ifBlank { "call" }
    val recDate = recording.createdAt?.toDate() ?: recording.updatedAt?.toDate() ?: Date()
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(recDate)
    return "callsync_${safeLabel}_$stamp.$extension"
  }

  fun resolveMimeType(recording: CallRecording): String {
    val explicit = recording.audioMimeType.trim()
    if (explicit.startsWith("audio/", ignoreCase = true)) return explicit
    return when (resolveFileExtension(recording.fileName, explicit)) {
      "mp3" -> "audio/mpeg"
      "wav" -> "audio/wav"
      "amr" -> "audio/amr"
      "ogg" -> "audio/ogg"
      "3gp" -> "audio/3gpp"
      "aac" -> "audio/aac"
      else -> "audio/mp4"
    }
  }

  suspend fun prepareShareFile(
    context: Context,
    sourceFile: File,
    recording: CallRecording,
  ): File =
    withContext(Dispatchers.IO) {
      pruneOldSharedFiles(context)
      val dir = getSharedCacheDir(context)
      val targetFile = File(dir, buildExportFileName(recording))
      sourceFile.copyTo(targetFile, overwrite = true)
      targetFile
    }

  suspend fun saveToDeviceDownloads(
    context: Context,
    sourceFile: File,
    recording: CallRecording,
  ): Result<DownloadOutcome> =
    withContext(Dispatchers.IO) {
      runCatching {
        val exportName = buildExportFileName(recording)
        val mimeType = resolveMimeType(recording)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
          return@runCatching DownloadOutcome.NeedsDocumentPicker(
            sourceFile = sourceFile,
            fileName = exportName,
            mimeType = mimeType,
          )
        }
        val resolver = context.applicationContext.contentResolver
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBDIR"
        val values =
          ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, exportName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
          }
        val insertedUri: Uri =
          resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Downloads ফোল্ডারে ফাইল তৈরি করা যায়নি")
        try {
          val out =
            resolver.openOutputStream(insertedUri)
              ?: throw IOException("অডিও ফাইল লেখার অনুমতি পাওয়া যায়নি")
          out.use { output ->
            sourceFile.inputStream().use { input -> input.copyTo(output) }
          }
          val finalize = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
          resolver.update(insertedUri, finalize, null, null)
          DownloadOutcome.SavedToDownloads(
            fileName = exportName,
            folderLabel = "Downloads/$DOWNLOADS_SUBDIR",
          )
        } catch (t: Throwable) {
          runCatching { resolver.delete(insertedUri, null, null) }
          throw t
        }
      }
    }

  suspend fun copyFileToUri(
    context: Context,
    sourceFile: File,
    targetUri: Uri,
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        val out =
          context.applicationContext.contentResolver.openOutputStream(targetUri)
            ?: throw IOException("নির্বাচিত লোকেশনে ফাইল লেখা যায়নি")
        out.use { output ->
          sourceFile.inputStream().use { input -> input.copyTo(output) }
        }
        Unit
      }
    }

  fun launchShareSheet(
    activityContext: Context,
    sharedFile: File,
    recording: CallRecording,
  ): Result<Unit> =
    runCatching {
      val authority = "${activityContext.packageName}.fileprovider"
      val contentUri = FileProvider.getUriForFile(activityContext, authority, sharedFile)
      val mimeType = resolveMimeType(recording)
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
      mimeType.contains("aac", ignoreCase = true) -> "aac"
      else -> "m4a"
    }
  }
}
