package com.example.recording

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.ui.security.AppLockController
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Generates an Excel-friendly UTF-8 (with BOM) CSV report for call recordings,
 * protects against spreadsheet formula injection, and launches Android's FileProvider
 * share chooser without requiring broad storage permissions.
 */
object CsvReportExporter {
  const val SHARED_REPORTS_DIR_NAME = "shared_reports"
  private const val MAX_TEMP_AGE_MS = 24L * 60L * 60L * 1000L
  private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')

  private fun getReportsDir(context: Context): File =
    File(context.applicationContext.cacheDir, SHARED_REPORTS_DIR_NAME).apply { mkdirs() }

  fun pruneOldReports(context: Context, maxAgeMs: Long = MAX_TEMP_AGE_MS): Int {
    val dir = File(context.applicationContext.cacheDir, SHARED_REPORTS_DIR_NAME)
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

  fun buildCsvContent(
    recordings: List<CallRecording>,
    deviceNameResolver: (CallRecording) -> String = { it.deviceName },
    starredIds: Set<String> = emptySet(),
  ): String {
    val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    val sb = StringBuilder()
    // UTF-8 BOM so Microsoft Excel and Google Sheets render Bengali cleanly.
    sb.append('\uFEFF')
    sb.append(
      listOf(
        "তারিখ ও সময়",
        "ফোন নম্বর",
        "নাম",
        "দিক",
        "স্থায়িত্ব (সেকেন্ড)",
        "সাইজ (KB)",
        "স্ট্যাটাস",
        "ডিভাইস",
        "ট্যাগ",
        "স্টার্ড",
        "নোট",
        "ফাইলের নাম",
      ).joinToString(",") { csvCell(it) }
    )
    sb.append("\r\n")

    for (rec in recordings) {
      val dateText =
        (rec.createdAt?.toDate() ?: rec.updatedAt?.toDate())?.let { dateFmt.format(it) }.orEmpty()
      val directionLabel =
        when (CallDirection.safeValueOf(rec.callDirection)) {
          CallDirection.INCOMING -> "ইনকামিং"
          CallDirection.OUTGOING -> "আউটগোয়িং"
          CallDirection.MANUAL -> "সরাসরি"
        }
      val statusLabel =
        when (UploadStatus.safeValueOf(rec.uploadStatus)) {
          UploadStatus.UPLOADED -> "সিঙ্কড"
          UploadStatus.UPLOADING -> "আপলোড হচ্ছে"
          UploadStatus.PENDING -> "অপেক্ষমাণ"
          UploadStatus.FAILED -> "ব্যর্থ"
        }
      val sizeKb = String.format(Locale.US, "%.1f", rec.fileSizeBytes.coerceAtLeast(0L) / 1024.0)
      val tagsText = rec.tags.joinToString(" | ") { "#$it" }
      val starredLabel = if (rec.id in starredIds) "হ্যাঁ" else "না"
      val row =
        listOf(
          dateText,
          rec.phoneNumber,
          rec.contactName,
          directionLabel,
          rec.durationSeconds.coerceAtLeast(0L).toString(),
          sizeKb,
          statusLabel,
          deviceNameResolver(rec),
          tagsText,
          starredLabel,
          rec.notes,
          rec.fileName,
        )
      sb.append(row.joinToString(",") { csvCell(it) })
      sb.append("\r\n")
    }
    return sb.toString()
  }

  suspend fun writeReportFile(
    context: Context,
    recordings: List<CallRecording>,
    deviceNameResolver: (CallRecording) -> String = { it.deviceName },
  ): File =
    withContext(Dispatchers.IO) {
      pruneOldReports(context)
      val dir = getReportsDir(context)
      val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
      val file = File(dir, "callsync_report_$stamp.csv")
      val content = buildCsvContent(recordings, deviceNameResolver)
      file.writeText(content, StandardCharsets.UTF_8)
      file
    }

  fun launchShareChooser(
    activityContext: Context,
    reportFile: File,
    recordCount: Int,
  ): Result<Unit> =
    runCatching {
      val authority = "${activityContext.packageName}.fileprovider"
      val contentUri = FileProvider.getUriForFile(activityContext, authority, reportFile)
      val shareIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/csv"
          putExtra(Intent.EXTRA_STREAM, contentUri)
          putExtra(Intent.EXTRA_SUBJECT, "CallSync কল রিপোর্ট ($recordCount টি)")
          putExtra(Intent.EXTRA_TEXT, "CallSync থেকে এক্সপোর্টকৃত $recordCount টি কল রেকর্ডিংয়ের CSV রিপোর্ট।")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      val chooser =
        Intent.createChooser(shareIntent, "CSV রিপোর্ট শেয়ার / সেভ করুন").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      AppLockController.suppressNextBackgroundLock()
      activityContext.startActivity(chooser)
    }

  private fun csvCell(raw: String): String {
    val normalized = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
    val trimmedStart = normalized.trimStart()
    val safe =
      if (trimmedStart.isNotEmpty() && trimmedStart[0] in FORMULA_PREFIXES) {
        "'$normalized"
      } else {
        normalized
      }
    val escaped = safe.replace("\"", "\"\"")
    return "\"$escaped\""
  }

  suspend fun writeBackupFile(
    context: Context,
    fileName: String,
    content: String,
  ): File =
    withContext(Dispatchers.IO) {
      pruneOldReports(context)
      val dir = getReportsDir(context)
      val safeName =
        fileName
          .replace(Regex("[^A-Za-z0-9._-]"), "_")
          .trim('_')
          .ifBlank { "callsync_backup.txt" }
      val file = File(dir, safeName)
      file.writeText(content, StandardCharsets.UTF_8)
      file
    }

  suspend fun writeBackupToUri(
    context: Context,
    uri: android.net.Uri,
    content: String,
  ): Result<Long> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        val out =
          context.applicationContext.contentResolver.openOutputStream(uri)
            ?: error("নির্বাচিত লোকেশনে ফাইল খোলা যায়নি")
        out.use { stream ->
          stream.write(bytes)
          stream.flush()
        }
        bytes.size.toLong()
      }
    }

  fun launchBackupShareChooser(
    activityContext: Context,
    backupFile: File,
    format: BackupExportFormat,
    recordCount: Int,
    scopeLabelBn: String,
  ): Result<Unit> =
    runCatching {
      val authority = "${activityContext.packageName}.fileprovider"
      val contentUri = FileProvider.getUriForFile(activityContext, authority, backupFile)
      val shareIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = format.mimeType
          putExtra(Intent.EXTRA_STREAM, contentUri)
          putExtra(
            Intent.EXTRA_SUBJECT,
            "CallSync ব্যাকআপ — $scopeLabelBn (${recordCount}টি, ${format.labelBn})",
          )
          putExtra(
            Intent.EXTRA_TEXT,
            "CallSync থেকে এক্সপোর্টকৃত $scopeLabelBn ($recordCount টি কল রেকর্ডিং) এর ${format.labelBn} ব্যাকআপ ফাইল।",
          )
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      val chooser =
        Intent.createChooser(shareIntent, "${format.labelBn} ব্যাকআপ শেয়ার / সেভ করুন").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      AppLockController.suppressNextBackgroundLock()
      activityContext.startActivity(chooser)
    }
}

enum class BackupExportFormat(
  val extension: String,
  val mimeType: String,
  val labelBn: String,
) {
  CSV(extension = "csv", mimeType = "text/csv", labelBn = "CSV"),
  JSON(extension = "json", mimeType = "application/json", labelBn = "JSON"),
  EXCEL(
    extension = "xls",
    mimeType = "application/vnd.ms-excel",
    labelBn = "Excel",
  ),
}
