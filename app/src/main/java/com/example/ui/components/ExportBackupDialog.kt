package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallDirection
import com.example.model.CallRecording
import com.example.recording.BackupExportFormat
import com.example.ui.screens.buildBackupFileName
import com.example.ui.screens.formatFileSize
import com.example.ui.screens.formatTotalDurationSummary
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.TextSecondary

enum class BackupExportScope(val key: String, val labelBn: String) {
  SELECTED(key = "selected", labelBn = "নির্বাচিত"),
  FILTERED(key = "filtered", labelBn = "ফিল্টার করা"),
  ALL(key = "all", labelBn = "সব কল"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportBackupDialog(
  allRecordings: List<CallRecording>,
  filteredRecordings: List<CallRecording>,
  selectedRecordings: List<CallRecording>,
  starredIds: Set<String>,
  initialScope: BackupExportScope,
  initialFormat: BackupExportFormat = BackupExportFormat.CSV,
  isExporting: Boolean,
  onDismiss: () -> Unit,
  onSaveToDevice: (
    format: BackupExportFormat,
    scope: BackupExportScope,
    recordings: List<CallRecording>,
    useBengaliCsvHeaders: Boolean,
  ) -> Unit,
  onShareFile: (
    format: BackupExportFormat,
    scope: BackupExportScope,
    recordings: List<CallRecording>,
    useBengaliCsvHeaders: Boolean,
  ) -> Unit,
) {
  val availableScopes =
    remember(allRecordings.size, filteredRecordings.size, selectedRecordings.size) {
      buildList {
        if (selectedRecordings.isNotEmpty()) add(BackupExportScope.SELECTED)
        if (filteredRecordings.isNotEmpty() && filteredRecordings.size < allRecordings.size) {
          add(BackupExportScope.FILTERED)
        }
        if (allRecordings.isNotEmpty()) add(BackupExportScope.ALL)
      }
    }

  var scope by
    remember(availableScopes, initialScope) {
      mutableStateOf(
        if (initialScope in availableScopes) initialScope
        else availableScopes.firstOrNull() ?: BackupExportScope.ALL,
      )
    }
  var format by remember(initialFormat) { mutableStateOf(initialFormat) }
  var useBengaliCsvHeaders by remember { mutableStateOf(true) }

  val targetRecordings =
    remember(scope, allRecordings, filteredRecordings, selectedRecordings) {
      when (scope) {
        BackupExportScope.SELECTED -> selectedRecordings
        BackupExportScope.FILTERED -> filteredRecordings
        BackupExportScope.ALL -> allRecordings
      }
    }

  val stats =
    remember(targetRecordings, starredIds) {
      var incoming = 0
      var outgoing = 0
      var manual = 0
      var starred = 0
      var totalSec = 0L
      var totalBytes = 0L
      for (rec in targetRecordings) {
        when (CallDirection.safeValueOf(rec.callDirection)) {
          CallDirection.INCOMING -> incoming += 1
          CallDirection.OUTGOING -> outgoing += 1
          CallDirection.MANUAL -> manual += 1
        }
        if (rec.id in starredIds) starred += 1
        totalSec += rec.durationSeconds.coerceAtLeast(0L)
        totalBytes += rec.fileSizeBytes.coerceAtLeast(0L)
      }
      ExportPreviewStats(
        incoming = incoming,
        outgoing = outgoing,
        manual = manual,
        starred = starred,
        totalDurationSeconds = totalSec,
        totalAudioBytes = totalBytes,
      )
    }

  val previewFileName =
    remember(scope, format) {
      buildBackupFileName(scopeKey = "${scope.key}-backup", extension = format.extension)
    }

  AlertDialog(
    onDismissRequest = { if (!isExporting) onDismiss() },
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Download,
          contentDescription = null,
          tint = EmeraldBright,
        )
        Text(
          text = "অফলাইন ব্যাকআপ ও শেয়ার",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Scope selector
        if (availableScopes.size > 1) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "কোন রেকর্ড এক্সপোর্ট করবেন",
              style = MaterialTheme.typography.labelMedium,
              color = TextSecondary,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              availableScopes.forEach { option ->
                val count =
                  when (option) {
                    BackupExportScope.SELECTED -> selectedRecordings.size
                    BackupExportScope.FILTERED -> filteredRecordings.size
                    BackupExportScope.ALL -> allRecordings.size
                  }
                FilterChip(
                  selected = scope == option,
                  onClick = { scope = option },
                  enabled = !isExporting,
                  label = { Text("${option.labelBn} ($count)") },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = EmeraldContainer,
                      selectedLabelColor = EmeraldBright,
                    ),
                  modifier =
                    Modifier.minimumInteractiveComponentSize()
                      .testTag("export_scope_${option.key}_chip"),
                )
              }
            }
          }
        }

        // Format selector (CSV / JSON)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "ফাইল ফরম্যাট",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FilterChip(
              selected = format == BackupExportFormat.CSV,
              onClick = { format = BackupExportFormat.CSV },
              enabled = !isExporting,
              leadingIcon = {
                Icon(
                  imageVector = Icons.Rounded.TableChart,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              },
              label = { Text("CSV (.csv)") },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = EmeraldContainer,
                  selectedLabelColor = EmeraldBright,
                  selectedLeadingIconColor = EmeraldBright,
                ),
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("export_format_csv_chip"),
            )
            FilterChip(
              selected = format == BackupExportFormat.JSON,
              onClick = { format = BackupExportFormat.JSON },
              enabled = !isExporting,
              leadingIcon = {
                Icon(
                  imageVector = Icons.Rounded.Code,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              },
              label = { Text("JSON (.json)") },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = CyanContainer,
                  selectedLabelColor = CyanSecondary,
                  selectedLeadingIconColor = CyanSecondary,
                ),
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("export_format_json_chip"),
            )
          }
          Text(
            text =
              if (format == BackupExportFormat.CSV) {
                "Excel / Google Sheets-এ খোলার জন্য UTF-8 (BOM) সুরক্ষিত স্প্রেডশিট।"
              } else {
                "অফলাইন ব্যাকআপ ও পুনরায় ব্যবহারের জন্য পূর্ণাঙ্গ স্ট্রাকচার্ড JSON (সারসংক্ষেপসহ)।"
              },
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }

        // CSV header language toggle
        if (format == BackupExportFormat.CSV) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "CSV কলামের নাম",
              style = MaterialTheme.typography.labelMedium,
              color = TextSecondary,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = useBengaliCsvHeaders,
                onClick = { useBengaliCsvHeaders = true },
                enabled = !isExporting,
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                  )
                },
                label = { Text("বাংলা") },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = EmeraldContainer,
                    selectedLabelColor = EmeraldBright,
                    selectedLeadingIconColor = EmeraldBright,
                  ),
                modifier =
                  Modifier.minimumInteractiveComponentSize().testTag("export_csv_header_bn_chip"),
              )
              FilterChip(
                selected = !useBengaliCsvHeaders,
                onClick = { useBengaliCsvHeaders = false },
                enabled = !isExporting,
                label = { Text("স্ট্যান্ডার্ড (EN)") },
                colors =
                  FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CyanContainer,
                    selectedLabelColor = CyanSecondary,
                  ),
                modifier =
                  Modifier.minimumInteractiveComponentSize().testTag("export_csv_header_en_chip"),
              )
            }
          }
        }

        // Preview summary card
        Surface(
          color = SlateElevated,
          shape = MaterialTheme.shapes.medium,
          border = BorderStroke(1.dp, SlateBorder),
          modifier = Modifier.fillMaxWidth().testTag("export_preview_card"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text =
                "${scope.labelBn}: ${targetRecordings.size}টি কল • ${formatTotalDurationSummary(stats.totalDurationSeconds)}",
              style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
              color = EmeraldBright,
            )
            Text(
              text =
                "ইনকামিং ${stats.incoming} • আউটগোয়িং ${stats.outgoing} • ম্যানুয়াল ${stats.manual}",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              if (stats.starred > 0) {
                Icon(
                  imageVector = Icons.Rounded.Star,
                  contentDescription = null,
                  tint = AmberWarning,
                  modifier = Modifier.size(13.dp),
                )
                Text(
                  text = "${stats.starred}টি স্টার্ড • ",
                  style = MaterialTheme.typography.labelSmall,
                  color = AmberWarning,
                )
              }
              Text(
                text = "অডিও মোট: ${formatFileSize(stats.totalAudioBytes)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = CyanSecondary,
              )
            }
            Text(
              text = previewFileName,
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = TextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        if (isExporting) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = EmeraldBright,
            )
            Text(
              text = "${format.labelBn} ব্যাকআপ তৈরি হচ্ছে...",
              style = MaterialTheme.typography.labelMedium,
              color = EmeraldBright,
            )
          }
        }

        // Action buttons inside dialog for clear hierarchy on narrow phones
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = {
              onSaveToDevice(format, scope, targetRecordings, useBengaliCsvHeaders)
            },
            enabled = targetRecordings.isNotEmpty() && !isExporting,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = EmeraldPrimary,
                contentColor = MidnightNavy,
              ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("export_save_to_device_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Download,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("ফাইলে সেভ করুন (${format.labelBn})")
          }

          OutlinedButton(
            onClick = {
              onShareFile(format, scope, targetRecordings, useBengaliCsvHeaders)
            },
            enabled = targetRecordings.isNotEmpty() && !isExporting,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("export_share_file_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Share,
              contentDescription = null,
              tint = CyanSecondary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("শেয়ার করুন (${format.labelBn})", color = CyanSecondary)
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isExporting,
        modifier = Modifier.testTag("export_dialog_close_button"),
      ) {
        Text("বন্ধ করুন")
      }
    },
  )
}

private data class ExportPreviewStats(
  val incoming: Int,
  val outgoing: Int,
  val manual: Int,
  val starred: Int,
  val totalDurationSeconds: Long,
  val totalAudioBytes: Long,
)
