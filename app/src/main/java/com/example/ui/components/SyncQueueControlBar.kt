package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.recording.FlushProgress
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated

@Composable
fun SyncQueueControlBar(
  pendingCount: Int,
  failedCount: Int = 0,
  firestoreSyncedCount: Int = 0,
  webhookConfigured: Boolean = false,
  queuedCount: Int,
  flushProgress: FlushProgress?,
  lastSyncError: String?,
  isOnline: Boolean,
  isExportingCsv: Boolean,
  downloadAllProgress: Pair<Int, Int>?,
  cloudDownloadableCount: Int,
  totalRecordingsCount: Int,
  onRetryFailed: () -> Unit = {},
  onRetryAllPending: () -> Unit,
  onExportCsvReport: () -> Unit,
  onDownloadAllRecent: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isFlushing = flushProgress != null
  val showQueueSection =
    pendingCount > 0 || failedCount > 0 || queuedCount > 0 || isFlushing || !lastSyncError.isNullOrBlank() || !isOnline
  val isDownloadingAll = downloadAllProgress != null

  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.large,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          color =
            when {
              failedCount > 0 || !lastSyncError.isNullOrBlank() -> CoralError.copy(alpha = 0.55f)
              isFlushing -> CyanSecondary.copy(alpha = 0.6f)
              pendingCount > 0 || queuedCount > 0 -> AmberWarning.copy(alpha = 0.45f)
              else -> SlateBorder
            },
          shape = MaterialTheme.shapes.large,
        )
        .testTag("sync_queue_control_bar"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Compact Dual Destination Sync Status Chips (always visible)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = if (failedCount > 0) CoralContainer.copy(alpha = 0.65f) else EmeraldContainer.copy(alpha = 0.55f),
          shape = RoundedCornerShape(50),
          modifier = Modifier.weight(1f),
        ) {
          Text(
            text =
              if (failedCount > 0) "● Firestore • $failedCount ব্যর্থ"
              else "● Firestore • $firestoreSyncedCount সিঙ্কড",
            style = MaterialTheme.typography.labelSmall,
            color = if (failedCount > 0) CoralError else EmeraldBright,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
        Surface(
          color =
            when {
              !webhookConfigured -> SlateElevated.copy(alpha = 0.7f)
              failedCount > 0 -> CoralContainer.copy(alpha = 0.65f)
              else -> CyanContainer.copy(alpha = 0.65f)
            },
          shape = RoundedCornerShape(50),
          modifier = Modifier.weight(1f),
        ) {
          Text(
            text =
              when {
                !webhookConfigured -> "○ ওয়েবসাইট • সেট নেই"
                failedCount > 0 -> "● ওয়েবসাইট • রিট্রাই প্রয়োজন"
                else -> "● ওয়েবসাইট • সংযুক্ত ✓"
              },
            style = MaterialTheme.typography.labelSmall,
            color =
              when {
                !webhookConfigured -> MaterialTheme.colorScheme.onSurfaceVariant
                failedCount > 0 -> CoralError
                else -> CyanSecondary
              },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      AnimatedVisibility(
        visible = showQueueSection,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Surface(
                color =
                  when {
                    !isOnline -> CoralContainer
                    isFlushing -> CyanContainer
                    !lastSyncError.isNullOrBlank() -> CoralContainer
                    else -> AmberContainer
                  },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(34.dp),
              ) {
                Icon(
                  imageVector =
                    when {
                      !isOnline -> Icons.Rounded.CloudOff
                      !lastSyncError.isNullOrBlank() && !isFlushing -> Icons.Rounded.ErrorOutline
                      isFlushing -> Icons.Rounded.Refresh
                      else -> Icons.Rounded.CloudDone
                    },
                  contentDescription = null,
                  tint =
                    when {
                      !isOnline -> CoralError
                      isFlushing -> CyanSecondary
                      !lastSyncError.isNullOrBlank() -> CoralError
                      else -> AmberWarning
                    },
                  modifier = Modifier.padding(7.dp),
                )
              }

              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    when {
                      isFlushing -> {
                        val p = flushProgress
                        val shown = (p.completed + 1).coerceAtMost(p.total.coerceAtLeast(1))
                        "$shown/${p.total} আপলোড হচ্ছে..."
                      }
                      !isOnline -> "অফলাইন — ইন্টারনেট পেলেই সিঙ্ক হবে"
                      pendingCount > 0 -> "সিঙ্ক অপেক্ষমাণ: ${maxOf(pendingCount, queuedCount)}টি"
                      queuedCount > 0 -> "অফলাইন কিউতে ${queuedCount}টি"
                      else -> "সর্বশেষ সিঙ্ক ত্রুটি"
                    },
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (isFlushing) {
                  val detailText =
                    if (flushProgress.phaseLabel.isNotBlank()) {
                      "${flushProgress.phaseLabel} • ${flushProgress.currentFileName}"
                    } else {
                      flushProgress.currentFileName
                    }
                  Text(
                    text = detailText,
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                } else if (pendingCount > 0 || queuedCount > 0) {
                  Text(
                    text = "Wi-Fi বা মোবাইল ডাটায় অটো ও ম্যানুয়াল রিট্রাই",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }

            if (failedCount > 0 || pendingCount > 0 || queuedCount > 0 || !lastSyncError.isNullOrBlank()) {
              Spacer(modifier = Modifier.width(8.dp))
              val retryFailedOnly = failedCount > 0
              Button(
                onClick = if (retryFailedOnly) onRetryFailed else onRetryAllPending,
                enabled = !isFlushing,
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .testTag(if (retryFailedOnly) "retry_failed_uploads_button" else "retry_all_pending_button"),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = if (retryFailedOnly) CoralError else EmeraldPrimary,
                    contentColor = if (retryFailedOnly) MaterialTheme.colorScheme.onError else MidnightNavy,
                    disabledContainerColor = SlateElevated,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                  ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              ) {
                if (isFlushing) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = CyanSecondary,
                  )
                } else {
                  Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                }
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text =
                    when {
                      isFlushing -> "চলছে..."
                      retryFailedOnly -> "ব্যর্থ রিট্রাই ($failedCount)"
                      else -> "সবগুলো রিট্রাই করুন"
                    },
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                )
              }
            }
          }

          if (isFlushing) {
            val total = flushProgress.total.coerceAtLeast(1)
            val fraction = (flushProgress.completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
              progress = { fraction },
              modifier =
                Modifier.fillMaxWidth()
                  .height(6.dp)
                  .clip(RoundedCornerShape(50))
                  .testTag("retry_all_progress_bar"),
              color = EmeraldPrimary,
              trackColor = SlateElevated,
            )
          }

          if (!lastSyncError.isNullOrBlank()) {
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .background(CoralContainer.copy(alpha = 0.65f))
                  .border(1.dp, CoralError.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                  .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = CoralError,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = lastSyncError,
                style = MaterialTheme.typography.bodySmall,
                color = CoralError,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }

      // Always-accessible one-tap actions: CSV Report & Download All Recent Calls
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedButton(
          onClick = onExportCsvReport,
          enabled = totalRecordingsCount > 0 && !isExportingCsv,
          modifier =
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("export_csv_report_button"),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
          if (isExportingCsv) {
            CircularProgressIndicator(
              modifier = Modifier.size(15.dp),
              strokeWidth = 2.dp,
              color = EmeraldBright,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.Description,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = EmeraldBright,
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "CSV রিপোর্ট",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        OutlinedButton(
          onClick = onDownloadAllRecent,
          enabled = !isDownloadingAll && totalRecordingsCount > 0,
          modifier =
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("download_all_recent_button"),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
          if (isDownloadingAll) {
            CircularProgressIndicator(
              modifier = Modifier.size(15.dp),
              strokeWidth = 2.dp,
              color = CyanSecondary,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.CloudDownload,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = CyanSecondary,
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          val labelText =
            when {
              isDownloadingAll -> {
                val (done, total) = downloadAllProgress
                "$done/$total নামছে..."
              }
              cloudDownloadableCount > 0 -> "ডাউনলোড ($cloudDownloadableCount)"
              else -> "সাম্প্রতিক ডাউনলোড"
            }
          Text(
            text = labelText,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (isDownloadingAll) {
        val (done, total) = downloadAllProgress
        val frac = (done.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        LinearProgressIndicator(
          progress = { frac },
          modifier =
            Modifier.fillMaxWidth()
              .height(5.dp)
              .clip(RoundedCornerShape(50))
              .testTag("download_all_progress_bar"),
          color = CyanSecondary,
          trackColor = EmeraldContainer.copy(alpha = 0.4f),
        )
      }
    }
  }
}
