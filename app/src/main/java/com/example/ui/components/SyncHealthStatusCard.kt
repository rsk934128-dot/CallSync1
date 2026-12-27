package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallRecording
import com.example.model.UploadStatus
import com.example.model.hasCloudAudio
import com.example.model.isFirestoreSyncFailed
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
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated

data class DualSyncSummary(
  val firestoreSyncedCount: Int,
  val firestoreMissingCount: Int,
  val firestoreFailedCount: Int,
  val websiteSyncedCount: Int,
  val websiteFailedCount: Int,
  val websitePendingCount: Int,
  val totalFailedCount: Int,
  val totalPendingCount: Int,
)

fun computeDualSyncSummary(
  recordings: List<CallRecording>,
  webhookConfigured: Boolean,
): DualSyncSummary {
  var fsSynced = 0
  var fsMissing = 0
  var fsFailed = 0
  var webSynced = 0
  var webFailed = 0
  var webPending = 0
  var totalFailed = 0
  var totalPending = 0

  for (rec in recordings) {
    val rawStatus = UploadStatus.safeValueOf(rec.uploadStatus)
    val hasFsAudio = rec.hasCloudAudio()
    if (hasFsAudio) {
      fsSynced += 1
    } else if (rec.isFirestoreSyncFailed()) {
      fsFailed += 1
    } else {
      fsMissing += 1
    }

    val attemptedWeb = webhookConfigured || rec.webhookEndpoint.isNotBlank()
    if (attemptedWeb) {
      when {
        rec.httpResponseCode in 200..299 -> webSynced += 1
        rawStatus == UploadStatus.FAILED -> webFailed += 1
        rawStatus == UploadStatus.PENDING || rawStatus == UploadStatus.UPLOADING -> webPending += 1
      }
    }

    if (rawStatus == UploadStatus.FAILED) {
      totalFailed += 1
    } else if (rawStatus == UploadStatus.PENDING && (!hasFsAudio || (webhookConfigured && rec.httpResponseCode !in 200..299))) {
      totalPending += 1
    }
  }

  return DualSyncSummary(
    firestoreSyncedCount = fsSynced,
    firestoreMissingCount = fsMissing,
    firestoreFailedCount = fsFailed,
    websiteSyncedCount = webSynced,
    websiteFailedCount = webFailed,
    websitePendingCount = webPending,
    totalFailedCount = totalFailed,
    totalPendingCount = totalPending,
  )
}

@Composable
fun SyncHealthStatusCard(
  recordings: List<CallRecording>,
  webhookConfigured: Boolean,
  queuedCount: Int,
  flushProgress: FlushProgress?,
  lastSyncError: String?,
  isOnline: Boolean,
  onRetryFailed: () -> Unit,
  onRetryAllPending: () -> Unit,
  onViewFailed: () -> Unit,
  onOpenWebhookSetup: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val summary =
    remember(recordings, webhookConfigured) {
      computeDualSyncSummary(recordings, webhookConfigured)
    }

  val isFlushing = flushProgress != null
  val hasError = summary.totalFailedCount > 0 || !lastSyncError.isNullOrBlank()
  val hasPending = summary.totalPendingCount > 0 || queuedCount > 0 || summary.firestoreMissingCount > 0

  val pulseAlpha =
    if (isFlushing) {
      rememberInfiniteTransition(label = "sync_pulse")
        .animateFloat(
          initialValue = 0.35f,
          targetValue = 1f,
          animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
          label = "sync_pulse_alpha",
        )
        .value
    } else {
      1f
    }

  val (headerColor, headerBg, headerTitle, headerSubtitle) =
    when {
      isFlushing -> {
        val shown = (flushProgress.completed + 1).coerceAtMost(flushProgress.total.coerceAtLeast(1))
        QuadState(
          CyanSecondary,
          CyanContainer,
          "সিঙ্ক চলছে ($shown/${flushProgress.total})",
          flushProgress.currentFileName,
        )
      }
      !isOnline ->
        QuadState(
          CoralError,
          CoralContainer,
          "অফলাইন মোড",
          "ইন্টারনেট সংযোগ নেই — ফাইলগুলো ফোনের ভল্টে নিরাপদ আছে",
        )
      summary.totalFailedCount > 0 ->
        QuadState(
          CoralError,
          CoralContainer,
          "${summary.totalFailedCount}টি আপলোড ব্যর্থ হয়েছে",
          "Firestore বা ওয়েবসাইটে পাঠাতে নিচের রিট্রাই বাটন চাপুন",
        )
      !lastSyncError.isNullOrBlank() ->
        QuadState(
          CoralError,
          CoralContainer,
          "সিঙ্ক ত্রুটি শনাক্ত হয়েছে",
          "ম্যানুয়াল রিট্রাই দিয়ে আবার চেষ্টা করুন",
        )
      hasPending ->
        QuadState(
          AmberWarning,
          AmberContainer,
          "সিঙ্ক অপেক্ষমাণ (${maxOf(summary.totalPendingCount, queuedCount, summary.firestoreMissingCount)}টি)",
          "অডিও ক্লাউড ও ওয়েবসাইটে পাঠানোর অপেক্ষায় আছে",
        )
      else ->
        QuadState(
          EmeraldBright,
          EmeraldContainer,
          "সব সিঙ্ক সচল ✓",
          "Firestore ও ওয়েবসাইট আপলোড স্থিতি স্বাভাবিক",
        )
    }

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
              !isOnline || hasError -> CoralError.copy(alpha = 0.55f)
              isFlushing -> CyanSecondary.copy(alpha = 0.55f)
              hasPending -> AmberWarning.copy(alpha = 0.45f)
              else -> EmeraldPrimary.copy(alpha = 0.38f)
            },
          shape = MaterialTheme.shapes.large,
        )
        .testTag("dashboard_sync_health_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Status Indicator Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(34.dp)
              .clip(CircleShape)
              .background(headerBg.copy(alpha = 0.85f))
              .border(1.dp, headerColor.copy(alpha = 0.5f), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          if (isFlushing) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              color = CyanSecondary,
              strokeWidth = 2.dp,
            )
          } else {
            Icon(
              imageVector =
                when {
                  !isOnline -> Icons.Rounded.CloudOff
                  hasError -> Icons.Rounded.ErrorOutline
                  hasPending -> Icons.Rounded.CloudQueue
                  else -> Icons.Rounded.CloudDone
                },
              contentDescription = headerTitle,
              tint = headerColor,
              modifier = Modifier.size(18.dp),
            )
          }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Box(
              modifier =
                Modifier.size(8.dp)
                  .alpha(pulseAlpha)
                  .clip(CircleShape)
                  .background(headerColor),
            )
            Text(
              text = headerTitle,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = headerSubtitle,
            style = MaterialTheme.typography.labelSmall,
            color = if (isFlushing) CyanSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      // Live Upload Progress Bar
      AnimatedVisibility(
        visible = isFlushing,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        flushProgress?.let { p ->
          val frac = (p.completed.toFloat() / p.total.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
          LinearProgressIndicator(
            progress = { frac },
            modifier =
              Modifier.fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .testTag("dashboard_sync_progress_bar"),
            color = EmeraldPrimary,
            trackColor = SlateElevated,
          )
        }
      }

      // Dual Destination Status Pills: Firestore + Website
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DestinationStatusTile(
          icon = Icons.Rounded.Storage,
          label = "Firestore ভল্ট",
          value =
            when {
              summary.firestoreFailedCount > 0 -> "${summary.firestoreFailedCount} ব্যর্থ"
              summary.firestoreMissingCount > 0 -> "${summary.firestoreMissingCount} বাকি"
              summary.firestoreSyncedCount > 0 -> "${summary.firestoreSyncedCount} সিঙ্কড ✓"
              else -> "প্রস্তুত"
            },
          accent =
            when {
              summary.firestoreFailedCount > 0 -> CoralError
              summary.firestoreMissingCount > 0 -> AmberWarning
              else -> EmeraldBright
            },
          container =
            when {
              summary.firestoreFailedCount > 0 -> CoralContainer
              summary.firestoreMissingCount > 0 -> AmberContainer
              else -> EmeraldContainer
            },
          modifier = Modifier.weight(1f).testTag("firestore_sync_status_tile"),
        )

        DestinationStatusTile(
          icon = Icons.Rounded.Language,
          label = "ওয়েবসাইট ওয়েবহুক",
          value =
            when {
              !webhookConfigured && summary.websiteFailedCount == 0 -> "সেট নেই"
              summary.websiteFailedCount > 0 -> "${summary.websiteFailedCount} ব্যর্থ"
              summary.websitePendingCount > 0 -> "${summary.websitePendingCount} বাকি"
              summary.websiteSyncedCount > 0 -> "${summary.websiteSyncedCount} সিঙ্কড ✓"
              else -> "সক্রিয় ✓"
            },
          accent =
            when {
              summary.websiteFailedCount > 0 -> CoralError
              !webhookConfigured -> MaterialTheme.colorScheme.onSurfaceVariant
              summary.websitePendingCount > 0 -> AmberWarning
              else -> CyanSecondary
            },
          container =
            when {
              summary.websiteFailedCount > 0 -> CoralContainer
              !webhookConfigured -> SlateElevated
              summary.websitePendingCount > 0 -> AmberContainer
              else -> CyanContainer
            },
          onClick = if (!webhookConfigured) onOpenWebhookSetup else null,
          modifier = Modifier.weight(1f).testTag("website_sync_status_tile"),
        )
      }

      // Last Sync Error Message Banner
      if (!lastSyncError.isNullOrBlank()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(CoralContainer.copy(alpha = 0.6f))
              .border(1.dp, CoralError.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
              .padding(horizontal = 10.dp, vertical = 7.dp),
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
            style = MaterialTheme.typography.labelSmall,
            color = CoralError,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
        }
      }

      // Manual Retry Action Row
      if (hasError || hasPending || isFlushing) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (summary.totalFailedCount > 0) {
            Button(
              onClick = onRetryFailed,
              enabled = !isFlushing,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = CoralError,
                  contentColor = MaterialTheme.colorScheme.onError,
                  disabledContainerColor = SlateElevated,
                ),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              modifier =
                Modifier.weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("dashboard_retry_failed_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "ব্যর্থ রিট্রাই (${summary.totalFailedCount})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
              )
            }
            OutlinedButton(
              onClick = onViewFailed,
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("dashboard_view_failed_button"),
            ) {
              Text(
                text = "ব্যর্থ দেখুন",
                style = MaterialTheme.typography.labelMedium,
                color = CoralError,
                maxLines = 1,
              )
            }
          } else {
            Button(
              onClick = onRetryAllPending,
              enabled = !isFlushing,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = EmeraldPrimary,
                  contentColor = MidnightNavy,
                  disabledContainerColor = SlateElevated,
                ),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("dashboard_retry_all_button"),
            ) {
              if (isFlushing) {
                CircularProgressIndicator(
                  modifier = Modifier.size(15.dp),
                  color = CyanSecondary,
                  strokeWidth = 2.dp,
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              }
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (isFlushing) "আপলোড চলছে..." else "ম্যানুয়াল রিট্রাই ও সিঙ্ক",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
              )
            }
          }
        }
      }
    }
  }
}

private data class QuadState(
  val color: Color,
  val bg: Color,
  val title: String,
  val subtitle: String,
)

@Composable
private fun DestinationStatusTile(
  icon: ImageVector,
  label: String,
  value: String,
  accent: Color,
  container: Color,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
) {
  Surface(
    color = MidnightNavy.copy(alpha = 0.65f),
    shape = RoundedCornerShape(12.dp),
    onClick = onClick ?: {},
    enabled = onClick != null,
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier =
          Modifier.size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(container.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = label,
          tint = accent,
          modifier = Modifier.size(15.dp),
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = value,
          style =
            MaterialTheme.typography.labelSmall.copy(
              fontFamily = MonoFontFamily,
              fontWeight = FontWeight.Bold,
            ),
          color = accent,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
