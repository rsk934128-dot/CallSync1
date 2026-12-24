package com.example.recording

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HiddenVaultSummary(
  val fileCount: Int,
  val totalBytes: Long,
)

/**
 * Stores call recordings inside an app-private hidden vault directory with a .nomedia marker and
 * non-media extension so Android media scanners, Gallery, and File Manager audio tabs keep files
 * hidden on phone memory while CallSync and the Cloud Vault can access them seamlessly.
 */
object HiddenVaultStorage {
  private const val HIDDEN_DIR_NAME = ".callsync_hidden_vault"
  private const val LEGACY_DIR_NAME = "recordings"
  private const val NOMEDIA_FILE = ".nomedia"

  fun getHiddenVaultDir(context: Context): File {
    val dir = File(context.applicationContext.filesDir, HIDDEN_DIR_NAME).apply { mkdirs() }
    ensureNoMediaMarker(dir)
    val legacyDir = File(context.applicationContext.filesDir, LEGACY_DIR_NAME)
    if (legacyDir.exists()) {
      ensureNoMediaMarker(legacyDir)
    }
    return dir
  }

  private fun ensureNoMediaMarker(dir: File) {
    try {
      val marker = File(dir, NOMEDIA_FILE)
      if (!marker.exists()) {
        marker.createNewFile()
      }
    } catch (_: Exception) {}
  }

  fun createHiddenRecordingFile(context: Context): Pair<File, String> {
    val dir = getHiddenVaultDir(context)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val uniqueSuffix = (System.nanoTime() and 0xFFFF).toString(16)
    val hiddenFile = File(dir, ".cs_${stamp}_$uniqueSuffix.vault")
    val displayFileName = "call_${stamp}_$uniqueSuffix.m4a"
    return hiddenFile to displayFileName
  }

  fun createHiddenImportedFile(
    context: Context,
    originalExtension: String,
    timestampMs: Long,
  ): Pair<File, String> {
    val dir = getHiddenVaultDir(context)
    val safeExt =
      originalExtension
        .lowercase(Locale.US)
        .replace(Regex("[^a-z0-9]"), "")
        .ifBlank { "m4a" }
    val stamp =
      SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        .format(Date(if (timestampMs > 0L) timestampMs else System.currentTimeMillis()))
    val uniqueSuffix = (System.nanoTime() and 0xFFFF).toString(16)
    val hiddenFile = File(dir, ".cs_imp_${stamp}_$uniqueSuffix.vault")
    val displayFileName = "sys_call_${stamp}_$uniqueSuffix.$safeExt"
    return hiddenFile to displayFileName
  }

  fun createCloudCacheVaultFile(context: Context, recordingId: String, fileName: String): File {
    val dir = getHiddenVaultDir(context)
    val safeId = recordingId.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank {
      fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }
    return File(dir, ".cloud_$safeId.vault")
  }

  fun resolvePlayableFile(
    context: Context,
    localFilePath: String,
    recordingId: String = "",
    fileName: String = "",
  ): File? {
    if (localFilePath.isNotBlank()) {
      val direct = File(localFilePath)
      if (direct.exists() && direct.length() > 0L) return direct
    }

    val dir = getHiddenVaultDir(context)
    if (recordingId.isNotBlank()) {
      val cachedCloud = createCloudCacheVaultFile(context, recordingId, fileName)
      if (cachedCloud.exists() && cachedCloud.length() > 0L) return cachedCloud
    }

    if (fileName.isNotBlank()) {
      val vaultMatch = File(dir, fileName)
      if (vaultMatch.exists() && vaultMatch.length() > 0L) return vaultMatch

      val legacyMatch = File(File(context.applicationContext.filesDir, LEGACY_DIR_NAME), fileName)
      if (legacyMatch.exists() && legacyMatch.length() > 0L) return legacyMatch
    }
    return null
  }

  fun listLocalVaultFiles(context: Context): List<File> {
    val hiddenDir = getHiddenVaultDir(context)
    val hiddenFiles =
      hiddenDir.listFiles()?.filter { it.isFile && it.name != NOMEDIA_FILE && it.length() > 0L }.orEmpty()
    val legacyDir = File(context.applicationContext.filesDir, LEGACY_DIR_NAME)
    val legacyFiles =
      if (legacyDir.exists()) {
        legacyDir.listFiles()?.filter { it.isFile && it.name != NOMEDIA_FILE && it.length() > 0L }.orEmpty()
      } else {
        emptyList()
      }
    return hiddenFiles + legacyFiles
  }

  fun getHiddenVaultSummary(context: Context): HiddenVaultSummary {
    val allFiles = listLocalVaultFiles(context)
    return HiddenVaultSummary(
      fileCount = allFiles.size,
      totalBytes = allFiles.sumOf { it.length() },
    )
  }

  fun clearAllHiddenFiles(context: Context): Int {
    var deletedCount = 0
    val dirs =
      listOf(
        File(context.applicationContext.filesDir, HIDDEN_DIR_NAME),
        File(context.applicationContext.filesDir, LEGACY_DIR_NAME),
      )
    for (dir in dirs) {
      if (!dir.exists()) continue
      dir.listFiles()?.forEach { file ->
        if (file.isFile && file.name != NOMEDIA_FILE && file.delete()) {
          deletedCount += 1
        }
      }
    }
    return deletedCount
  }
}
