package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.recording.StorageCleanupSummary
import com.example.ui.screens.formatFileSize
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StorageCleanupControlCard(
  summary: StorageCleanupSummary,
  autoDeleteEnabled: Boolean,
  isCleaning: Boolean,
  onToggleAutoDelete: (Boolean) -> Unit,
  onRunCleanupNow: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showConfirmDialog by remember { mutableStateOf(false) }

  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.large,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          brush =
            Brush.linearGradient(
              listOf(
                if (summary.eligibleCount > 0) AmberWarning.copy(alpha = 0.55f)
                else EmeraldPrimary.copy(alpha = 0.35f),
                SlateBorder,
              )
            ),
          shape = MaterialTheme.shapes.large,
        )
        .testTag("storage_cleanup_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.AutoDelete,
            contentDescription = null,
            tint = if (autoDeleteEnabled) EmeraldBright else AmberWarning,
            modifier = Modifier.size(20.dp),
          )
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "ফোন স্টোরেজ ও ৩০ দিনের ক্লিনআপ",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                "লোকাল ভল্ট: ${summary.localFileCount} ফাইল (${formatFileSize(summary.totalLocalBytes)})",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Surface(
          color = AmberContainer.copy(alpha = 0.65f),
          shape = RoundedCornerShape(50),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Star,
              contentDescription = "সুরক্ষিত স্টার করা কল",
              tint = AmberWarning,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = "${summary.starredCount} সুরক্ষিত",
              style = MaterialTheme.typography.labelSmall,
              color = AmberWarning,
            )
          }
        }
      }

      Surface(
        color = MidnightNavy.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium,
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, SlateBorder.copy(alpha = 0.6f), MaterialTheme.shapes.medium),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = "৩০ দিন পর আনস্টার্ড অটো-ডিলিট",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                if (autoDeleteEnabled) {
                  "স্টার করা ও অপেক্ষমাণ ফাইল সুরক্ষিত • দৈনিক ব্যাকগ্রাউন্ডে স্বয়ংক্রিয় চলে"
                } else {
                  "বন্ধ — পুরোনো লোকাল ফাইল ফোন থেকে অটো-ডিলিট হবে না"
                },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = autoDeleteEnabled,
            onCheckedChange = onToggleAutoDelete,
            colors =
              SwitchDefaults.colors(
                checkedThumbColor = MidnightNavy,
                checkedTrackColor = EmeraldPrimary,
                checkedBorderColor = EmeraldBright,
              ),
            modifier = Modifier.minimumInteractiveComponentSize().testTag("auto_delete_30d_switch"),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text =
            if (summary.eligibleCount > 0) {
              "${summary.eligibleCount}টি পুরোনো ফাইল ক্লিনযোগ্য (${formatFileSize(summary.eligibleBytes)})"
            } else if (summary.queuedProtectedCount > 0) {
              "ক্লিনযোগ্য ফাইল নেই • ${summary.queuedProtectedCount}টি ব্যাকআপ সুরক্ষিত"
            } else {
              "৩০ দিনের বেশি পুরোনো আনস্টার্ড ফাইল নেই"
            },
          style = MaterialTheme.typography.labelSmall,
          color =
            if (summary.eligibleCount > 0) AmberWarning
            else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f).padding(end = 8.dp),
        )

        OutlinedButton(
          onClick = { showConfirmDialog = true },
          enabled = !isCleaning && summary.eligibleCount > 0,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("run_storage_cleanup_button"),
          shape = RoundedCornerShape(10.dp),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          if (isCleaning) {
            CircularProgressIndicator(
              modifier = Modifier.size(15.dp),
              color = EmeraldBright,
              strokeWidth = 2.dp,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.CleaningServices,
              contentDescription = null,
              tint = if (summary.eligibleCount > 0) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "এখনই ক্লিন",
            color = if (summary.eligibleCount > 0) AmberWarning else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (summary.lastCleanupEpochMs > 0L) {
        val lastRunText =
          remember(summary.lastCleanupEpochMs) {
            SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
              .format(Date(summary.lastCleanupEpochMs))
          }
        Text(
          text =
            if (summary.lastCleanupDeletedCount > 0) {
              "শেষ ক্লিনআপ: $lastRunText • ${summary.lastCleanupDeletedCount}টি ফাইল (${formatFileSize(summary.lastCleanupFreedBytes)} মুক্ত)"
            } else {
              "শেষ ক্লিনআপ: $lastRunText • কোনো পুরোনো ফাইল ছিল না"
            },
          style = MaterialTheme.typography.labelSmall,
          color = EmeraldBright.copy(alpha = 0.85f),
          modifier = Modifier.testTag("last_storage_cleanup_status"),
        )
      }
    }
  }

  if (showConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showConfirmDialog = false },
      title = { Text("পুরোনো আনস্টার্ড অডিও মুছবেন?") },
      text = {
        Text(
          "৩০ দিনের বেশি পুরোনো ${summary.eligibleCount}টি আনস্টার্ড লোকাল অডিও ফাইল (${formatFileSize(summary.eligibleBytes)}) ফোন থেকে মুছে জায়গা খালি করা হবে। স্টার করা কল, অপেক্ষমাণ ব্যাকআপ ও ক্লাউড রেকর্ড নিরাপদ থাকবে।"
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showConfirmDialog = false
            onRunCleanupNow()
          },
          colors =
            ButtonDefaults.buttonColors(
              containerColor = AmberWarning,
              contentColor = MidnightNavy,
            ),
          modifier = Modifier.testTag("confirm_storage_cleanup_button"),
        ) {
          Text("হ্যাঁ, ক্লিন করুন")
        }
      },
      dismissButton = {
        TextButton(onClick = { showConfirmDialog = false }) {
          Text("বাতিল")
        }
      },
    )
  }
}
