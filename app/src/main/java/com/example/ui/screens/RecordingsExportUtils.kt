package com.example.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.model.UploadStatus
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

internal fun highlightSearchMatches(
  text: String,
  tokens: List<String>,
  highlightBg: Color,
  highlightFg: Color,
): AnnotatedString {
  if (tokens.isEmpty() || text.isEmpty()) return AnnotatedString(text)
  val lower = text.lowercase()
  val ranges = mutableListOf<IntRange>()
  for (tok in tokens) {
    var startIndex = lower.indexOf(tok)
    while (startIndex >= 0) {
      ranges.add(startIndex until (startIndex + tok.length))
      startIndex = lower.indexOf(tok, startIndex + tok.length)
    }
  }
  if (ranges.isEmpty()) return AnnotatedString(text)

  val sorted = ranges.sortedBy { it.first }
  val merged = mutableListOf<IntRange>()
  for (range in sorted) {
    val last = merged.lastOrNull()
    if (last == null || range.first > last.last + 1) {
      merged.add(range)
    } else {
      merged[merged.lastIndex] = last.first..maxOf(last.last, range.last)
    }
  }

  return buildAnnotatedString {
    append(text)
    for (range in merged) {
      addStyle(
        style =
          SpanStyle(
            background = highlightBg,
            color = highlightFg,
            fontWeight = FontWeight.SemiBold,
          ),
        start = range.first,
        end = range.last + 1,
      )
    }
  }
}

internal fun formatDateSectionLabel(date: Date?): String {
  if (date == null) return "তারিখ অজানা"
  val target = Calendar.getInstance().apply { time = date }
  val today = Calendar.getInstance()
  val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }

  return when {
    isSameDay(target, today) -> "আজ"
    isSameDay(target, yesterday) -> "গতকাল"
    target.get(Calendar.YEAR) == today.get(Calendar.YEAR) ->
      SimpleDateFormat("dd MMMM", Locale.getDefault()).format(date)
    else ->
      SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(date)
  }
}

internal fun formatRecordingTimestamp(date: Date?): String {
  if (date == null) return "সময় অপেক্ষমাণ"
  val target = Calendar.getInstance().apply { time = date }
  val today = Calendar.getInstance()
  val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
  val timeStr = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(date)

  return when {
    isSameDay(target, today) -> "আজ, $timeStr"
    isSameDay(target, yesterday) -> "গতকাল, $timeStr"
    target.get(Calendar.YEAR) == today.get(Calendar.YEAR) ->
      "${SimpleDateFormat("dd MMM", Locale.getDefault()).format(date)}, $timeStr"
    else ->
      "${SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(date)}, $timeStr"
  }
}

private fun isSameDay(a: Calendar, b: Calendar): Boolean =
  a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
    a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

internal fun formatTotalDurationSummary(totalSeconds: Long): String {
  val total = totalSeconds.coerceAtLeast(0L)
  val hrs = total / 3600L
  val mins = (total % 3600L) / 60L
  val secs = total % 60L
  return when {
    hrs > 0L -> String.format(Locale.US, "%dh %02dm", hrs, mins)
    mins > 0L -> String.format(Locale.US, "%02d:%02d", mins, secs)
    else -> String.format(Locale.US, "00:%02d", secs)
  }
}

internal fun formatFileSize(bytes: Long): String {
  val safeBytes = bytes.coerceAtLeast(0L)
  if (safeBytes < 1024L) return "$safeBytes B"
  val kb = safeBytes / 1024.0
  if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
  val mb = kb / 1024.0
  if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
  return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

internal fun formatExportDuration(seconds: Long): String {
  val total = seconds.coerceAtLeast(0L)
  val hrs = total / 3600L
  val mins = (total % 3600L) / 60L
  val secs = total % 60L
  return if (hrs > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
  } else {
    String.format(Locale.US, "%02d:%02d", mins, secs)
  }
}

internal fun buildRecordingsCsv(
  recordings: List<CallRecording>,
  resolveDeviceLabel: (CallRecording) -> String = { it.deviceName },
  starredIds: Set<String> = emptySet(),
): String {
  val formulaPrefixes = charArrayOf('=', '+', '-', '@', '\t', '\r')
  fun esc(v: String): String {
    val normalized = v.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
    val trimmedStart = normalized.trimStart()
    val safe =
      if (trimmedStart.isNotEmpty() && trimmedStart[0] in formulaPrefixes) {
        "'$normalized"
      } else {
        normalized
      }
    return "\"${safe.replace("\"", "\"\"")}\""
  }
  val isoFmt =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
  val localFmt = SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.US)
  val header =
    listOf(
        "id",
        "dateTimeLocal",
        "phoneNumber",
        "contactName",
        "callDirection",
        "deviceId",
        "deviceName",
        "durationSeconds",
        "durationFormatted",
        "fileSizeBytes",
        "fileName",
        "notes",
        "tags",
        "isStarred",
        "uploadStatus",
        "audioAvailable",
        "audioUrl",
        "audioChunkCount",
        "audioMimeType",
        "webhookEndpoint",
        "httpResponseCode",
        "createdAt",
        "updatedAt",
      )
      .joinToString(",")
  val rows =
    recordings.map { rec ->
      val createdDate = rec.createdAt?.toDate()
      val updatedDate = rec.updatedAt?.toDate()
      val createdIso = createdDate?.let { isoFmt.format(it) } ?: ""
      val updatedIso = updatedDate?.let { isoFmt.format(it) } ?: ""
      val dateTimeLocal = createdDate?.let { localFmt.format(it) } ?: ""
      val hasAudio = rec.audioUrl.isNotBlank() || rec.audioChunkCount > 0L
      val isStarred = rec.id in starredIds
      listOf(
          rec.id,
          dateTimeLocal,
          rec.phoneNumber,
          rec.contactName,
          rec.callDirection,
          rec.deviceId,
          resolveDeviceLabel(rec),
          rec.durationSeconds.coerceAtLeast(0L).toString(),
          formatExportDuration(rec.durationSeconds),
          rec.fileSizeBytes.coerceAtLeast(0L).toString(),
          rec.fileName,
          rec.notes,
          rec.tags.joinToString("; "),
          if (isStarred) "Yes" else "No",
          rec.uploadStatus,
          if (hasAudio) "Yes" else "No",
          rec.audioUrl,
          rec.audioChunkCount.coerceAtLeast(0L).toString(),
          rec.audioMimeType,
          rec.webhookEndpoint,
          rec.httpResponseCode.coerceAtLeast(0L).toString(),
          createdIso,
          updatedIso,
        )
        .joinToString(",") { esc(it) }
    }
  return "\uFEFF" + (listOf(header) + rows).joinToString("\r\n")
}

internal fun buildRecordingsExcelXml(
  recordings: List<CallRecording>,
  resolveDeviceLabel: (CallRecording) -> String = { it.deviceName },
): String {
  fun escXml(value: String): String {
    val sb = StringBuilder(value.length)
    for (ch in value) {
      val code = ch.code
      if (code in 0x00..0x08 || code == 0x0B || code == 0x0C || code in 0x0E..0x1F) continue
      when (ch) {
        '&' -> sb.append("&amp;")
        '<' -> sb.append("&lt;")
        '>' -> sb.append("&gt;")
        '"' -> sb.append("&quot;")
        '\'' -> sb.append("&apos;")
        else -> sb.append(ch)
      }
    }
    return sb.toString()
  }

  val isoFmt =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
  val localFmt = SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.US)

  val colWidths =
    listOf(145, 145, 120, 92, 76, 88, 135, 96, 140, 200, 165, 92, 82, 190, 150, 145)
  val headers =
    listOf(
      "Date & Time",
      "Contact Name",
      "Phone Number",
      "Direction",
      "Duration",
      "Duration (Sec)",
      "Device",
      "Upload Status",
      "Tags",
      "Notes",
      "File Name",
      "Size (Bytes)",
      "Audio Ready",
      "Audio URL",
      "Created At (ISO)",
      "Recording ID",
    )

  val colDefsXml =
    colWidths.joinToString("\n") { "      <Column ss:AutoFitWidth=\"0\" ss:Width=\"$it\"/>" }
  val headerCellsXml =
    headers.joinToString("\n") {
      "        <Cell ss:StyleID=\"Header\"><Data ss:Type=\"String\">${escXml(it)}</Data></Cell>"
    }

  fun textCell(v: String): String =
    "        <Cell ss:StyleID=\"TextCell\"><Data ss:Type=\"String\">${escXml(v)}</Data></Cell>"

  fun numCell(v: Long): String =
    "        <Cell ss:StyleID=\"NumCell\"><Data ss:Type=\"Number\">${v.coerceAtLeast(0L)}</Data></Cell>"

  val dataRowsXml =
    recordings.joinToString("\n") { rec ->
      val createdDate = rec.createdAt?.toDate()
      val dateTimeLocal = createdDate?.let { localFmt.format(it) } ?: ""
      val createdIso = createdDate?.let { isoFmt.format(it) } ?: ""
      val durSec = rec.durationSeconds.coerceAtLeast(0L)
      val hasAudio = rec.audioUrl.isNotBlank() || rec.audioChunkCount > 0L
      val cells =
        listOf(
            textCell(dateTimeLocal),
            textCell(rec.contactName),
            textCell(rec.phoneNumber),
            textCell(rec.callDirection),
            textCell(formatExportDuration(durSec)),
            numCell(durSec),
            textCell(resolveDeviceLabel(rec)),
            textCell(rec.uploadStatus),
            textCell(rec.tags.joinToString("; ")),
            textCell(rec.notes),
            textCell(rec.fileName.ifBlank { "recording.m4a" }),
            numCell(rec.fileSizeBytes.coerceAtLeast(0L)),
            textCell(if (hasAudio) "Yes" else "No"),
            textCell(rec.audioUrl),
            textCell(createdIso),
            textCell(rec.id),
          )
          .joinToString("\n")
      "      <Row ss:Height=\"22\">\n$cells\n      </Row>"
    }

  val incomingCount = recordings.count { it.callDirection == CallDirection.INCOMING.name }.toLong()
  val outgoingCount = recordings.count { it.callDirection == CallDirection.OUTGOING.name }.toLong()
  val manualCount = recordings.count { it.callDirection == CallDirection.MANUAL.name }.toLong()
  val totalSec = recordings.sumOf { it.durationSeconds.coerceAtLeast(0L) }
  val uploadedCount = recordings.count { it.uploadStatus == UploadStatus.UPLOADED.name }.toLong()
  val audioReadyCount =
    recordings.count { it.audioUrl.isNotBlank() || it.audioChunkCount > 0L }.toLong()

  fun summaryTextRow(label: String, valStr: String): String =
    "      <Row ss:Height=\"22\">\n" +
      "        <Cell ss:StyleID=\"SummaryLabel\"><Data ss:Type=\"String\">${escXml(label)}</Data></Cell>\n" +
      "        <Cell ss:StyleID=\"TextCell\"><Data ss:Type=\"String\">${escXml(valStr)}</Data></Cell>\n" +
      "      </Row>"

  fun summaryNumRow(label: String, numVal: Long): String =
    "      <Row ss:Height=\"22\">\n" +
      "        <Cell ss:StyleID=\"SummaryLabel\"><Data ss:Type=\"String\">${escXml(label)}</Data></Cell>\n" +
      "        <Cell ss:StyleID=\"NumCell\"><Data ss:Type=\"Number\">$numVal</Data></Cell>\n" +
      "      </Row>"

  val summaryRowsXml =
    listOf(
        summaryTextRow("Exported At (ISO)", isoFmt.format(Date())),
        summaryNumRow("Total Call Logs", recordings.size.toLong()),
        summaryNumRow("Incoming Calls", incomingCount),
        summaryNumRow("Outgoing Calls", outgoingCount),
        summaryNumRow("Manual Recordings", manualCount),
        summaryTextRow("Total Duration", formatExportDuration(totalSec)),
        summaryNumRow("Total Duration (Seconds)", totalSec),
        summaryNumRow("Uploaded to Website", uploadedCount),
        summaryNumRow("Playable Audio Ready", audioReadyCount),
      )
      .joinToString("\n")

  return "\uFEFF" +
    """<?xml version="1.0" encoding="UTF-8"?>
<?mso-application progid="Excel.Sheet"?>
<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet"
  xmlns:o="urn:schemas-microsoft-com:office:office"
  xmlns:x="urn:schemas-microsoft-com:office:excel"
  xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">
  <Styles>
    <Style ss:ID="Default" ss:Name="Normal">
      <Alignment ss:Vertical="Center"/>
      <Font ss:FontName="Calibri" ss:Size="11" ss:Color="#0F172A"/>
    </Style>
    <Style ss:ID="Header">
      <Alignment ss:Horizontal="Left" ss:Vertical="Center"/>
      <Font ss:FontName="Calibri" ss:Size="11" ss:Bold="1" ss:Color="#FFFFFF"/>
      <Interior ss:Color="#0F766E" ss:Pattern="Solid"/>
      <Borders>
        <Border ss:Position="Bottom" ss:LineStyle="Continuous" ss:Weight="2" ss:Color="#0B1622"/>
      </Borders>
    </Style>
    <Style ss:ID="TextCell">
      <Alignment ss:Vertical="Center" ss:WrapText="1"/>
      <NumberFormat ss:Format="@"/>
    </Style>
    <Style ss:ID="NumCell">
      <Alignment ss:Horizontal="Right" ss:Vertical="Center"/>
      <NumberFormat ss:Format="0"/>
    </Style>
    <Style ss:ID="SummaryLabel">
      <Alignment ss:Vertical="Center"/>
      <Font ss:FontName="Calibri" ss:Size="11" ss:Bold="1" ss:Color="#0F172A"/>
      <Interior ss:Color="#E2E8F0" ss:Pattern="Solid"/>
    </Style>
  </Styles>
  <Worksheet ss:Name="Call Logs">
    <Table>
$colDefsXml
      <Row ss:Height="26">
$headerCellsXml
      </Row>
$dataRowsXml
    </Table>
  </Worksheet>
  <Worksheet ss:Name="Summary">
    <Table>
      <Column ss:AutoFitWidth="0" ss:Width="180"/>
      <Column ss:AutoFitWidth="0" ss:Width="220"/>
      <Row ss:Height="26">
        <Cell ss:StyleID="Header"><Data ss:Type="String">Metric</Data></Cell>
        <Cell ss:StyleID="Header"><Data ss:Type="String">Value</Data></Cell>
      </Row>
$summaryRowsXml
    </Table>
  </Worksheet>
</Workbook>"""
}

internal fun buildRecordingsJson(
  recordings: List<CallRecording>,
  resolveDeviceLabel: (CallRecording) -> String = { it.deviceName },
  starredIds: Set<String> = emptySet(),
  scope: String = "selected",
): String {
  val isoFmt =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
  val localFmt = SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.US)
  val items = JSONArray()

  var incomingCount = 0
  var outgoingCount = 0
  var manualCount = 0
  var starredCount = 0
  var uploadedCount = 0
  var pendingCount = 0
  var failedCount = 0
  var audioReadyCount = 0
  var totalDurationSec = 0L
  var totalSizeBytes = 0L

  for (rec in recordings) {
    val direction = CallDirection.safeValueOf(rec.callDirection)
    when (direction) {
      CallDirection.INCOMING -> incomingCount += 1
      CallDirection.OUTGOING -> outgoingCount += 1
      CallDirection.MANUAL -> manualCount += 1
    }
    val status = UploadStatus.safeValueOf(rec.uploadStatus)
    when (status) {
      UploadStatus.UPLOADED -> uploadedCount += 1
      UploadStatus.UPLOADING, UploadStatus.PENDING -> pendingCount += 1
      UploadStatus.FAILED -> failedCount += 1
    }
    val isStarred = rec.id in starredIds
    if (isStarred) starredCount += 1
    val hasAudio = rec.audioUrl.isNotBlank() || rec.audioChunkCount > 0L
    if (hasAudio) audioReadyCount += 1
    val durSec = rec.durationSeconds.coerceAtLeast(0L)
    val sizeBytes = rec.fileSizeBytes.coerceAtLeast(0L)
    totalDurationSec += durSec
    totalSizeBytes += sizeBytes

    val createdDate = rec.createdAt?.toDate()
    val updatedDate = rec.updatedAt?.toDate()

    val obj = JSONObject()
    obj.put("id", rec.id)
    obj.put("phoneNumber", rec.phoneNumber)
    obj.put("contactName", rec.contactName)
    obj.put("callDirection", rec.callDirection)
    obj.put("deviceId", rec.deviceId)
    obj.put("deviceName", resolveDeviceLabel(rec))
    obj.put("durationSeconds", durSec)
    obj.put("durationFormatted", formatExportDuration(durSec))
    obj.put("fileSizeBytes", sizeBytes)
    obj.put("fileName", rec.fileName)
    obj.put("notes", rec.notes)
    obj.put("tags", JSONArray(rec.tags))
    obj.put("isStarred", isStarred)
    obj.put("uploadStatus", rec.uploadStatus)
    obj.put("audioAvailable", hasAudio)
    obj.put("audioUrl", rec.audioUrl)
    obj.put("audioChunkCount", rec.audioChunkCount.coerceAtLeast(0L))
    obj.put("audioMimeType", rec.audioMimeType)
    obj.put("webhookEndpoint", rec.webhookEndpoint)
    obj.put("httpResponseCode", rec.httpResponseCode.coerceAtLeast(0L))
    obj.put("dateTimeLocal", createdDate?.let { localFmt.format(it) } ?: "")
    obj.put("createdAt", createdDate?.let { isoFmt.format(it) } ?: "")
    obj.put("updatedAt", updatedDate?.let { isoFmt.format(it) } ?: "")
    items.put(obj)
  }

  val summary =
    JSONObject().apply {
      put("totalCalls", recordings.size)
      put("incomingCalls", incomingCount)
      put("outgoingCalls", outgoingCount)
      put("manualCalls", manualCount)
      put("starredCalls", starredCount)
      put("uploadedCalls", uploadedCount)
      put("pendingCalls", pendingCount)
      put("failedCalls", failedCount)
      put("audioReadyCalls", audioReadyCount)
      put("totalDurationSeconds", totalDurationSec)
      put("totalDurationFormatted", formatExportDuration(totalDurationSec))
      put("totalSizeBytes", totalSizeBytes)
    }

  val root = JSONObject()
  root.put("schemaVersion", 2)
  root.put("app", "CallSync")
  root.put("scope", scope)
  root.put("exportedAt", isoFmt.format(Date()))
  root.put("exportedCount", recordings.size)
  root.put("summary", summary)
  root.put("recordings", items)
  return root.toString(2)
}

internal fun buildBackupFileName(
  scopeKey: String,
  extension: String,
  now: Date = Date(),
): String {
  val stamp = SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.US).format(now)
  val cleanScope = scopeKey.lowercase(Locale.US).replace(Regex("[^a-z0-9_-]"), "-")
  return "callsync-$cleanScope-$stamp.$extension"
}
