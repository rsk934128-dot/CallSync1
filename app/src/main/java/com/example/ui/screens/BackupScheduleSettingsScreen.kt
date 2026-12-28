package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.model.BackupFrequency
import com.example.model.BackupNetworkPolicy
import com.example.model.BackupScheduleConfig
import com.example.model.BackupWorkStatus
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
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
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScheduleSettingsScreen(
  config: BackupScheduleConfig,
  workStatus: BackupWorkStatus,
  pendingQueueCount: Int,
  isOnline: Boolean,
  onSelectFrequency: (BackupFrequency) -> Unit,
  onSelectNetworkPolicy: (BackupNetworkPolicy) -> Unit,
  onToggleRequireBatteryNotLow: (Boolean) -> Unit,
  onToggleRequireCharging: (Boolean) -> Unit,
  onRunBackupNow: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val isAutoEnabled = config.frequency.isAutomatic

  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Header with back button
      item(key = "schedule_header") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          IconButton(
            onClick = onBack,
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("backup_schedule_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "পেছনে যান",
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "অটো ব্যাকআপ শিডিউল",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "ক্লাউড সিঙ্কের সময়সূচি ও শর্তাবলি",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        }
      }

      // Live schedule status hero card
      item(key = "schedule_status_hero") {
        val statusColor =
          when {
            !isAutoEnabled -> AmberWarning
            workStatus.isRunning -> CyanSecondary
            workStatus.isEnqueued -> EmeraldBright
            else -> TextSecondary
          }
        val statusBg =
          when {
            !isAutoEnabled -> AmberContainer
            workStatus.isRunning -> CyanContainer
            workStatus.isEnqueued -> EmeraldContainer
            else -> SlateElevated
          }

        Surface(
          color = SlateCard,
          shape = MaterialTheme.shapes.large,
          border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth().testTag("backup_schedule_status_card"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
              ) {
                Box(
                  modifier =
                    Modifier.size(44.dp)
                      .clip(CircleShape)
                      .background(statusBg),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector =
                      if (isAutoEnabled) Icons.Rounded.CloudSync
                      else Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(24.dp),
                  )
                }
                Column {
                  Text(
                    text = config.frequency.labelBn,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text = config.networkPolicy.labelBn,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                  )
                }
              }

              Surface(
                color = statusBg,
                shape = CircleShape,
              ) {
                Text(
                  text = if (isAutoEnabled) workStatus.stateLabelBn else "ম্যানুয়াল",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = statusColor,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }

            HorizontalDivider(color = SlateBorder.copy(alpha = 0.7f))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              ScheduleInfoRow(
                label = "পরবর্তী সিঙ্ক",
                value =
                  when {
                    !isAutoEnabled -> "বন্ধ (ম্যানুয়াল মোড)"
                    workStatus.nextRunAtEpochMs > System.currentTimeMillis() ->
                      formatScheduleTime(workStatus.nextRunAtEpochMs)
                    else -> "WorkManager প্রস্তুত"
                  },
              )
              ScheduleInfoRow(
                label = "শেষ ব্যাকগ্রাউন্ড রান",
                value =
                  if (config.lastRunAtEpochMs > 0L) {
                    val base = formatScheduleTime(config.lastRunAtEpochMs)
                    if (config.lastRunStatusLabel.isNotBlank()) "$base • ${config.lastRunStatusLabel}"
                    else base
                  } else {
                    "এখনও চলেনি"
                  },
              )
              ScheduleInfoRow(
                label = "অপেক্ষমাণ কিউ",
                value =
                  if (pendingQueueCount > 0) "${pendingQueueCount}টি কল"
                  else "সব সিঙ্কড ✓",
              )
              ScheduleInfoRow(
                label = "বর্তমান সংযোগ",
                value = if (isOnline) "অনলাইন" else "অফলাইন",
              )
            }

            Button(
              onClick = onRunBackupNow,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = EmeraldPrimary,
                  contentColor = MidnightNavy,
                ),
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("run_backup_now_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Sync,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text =
                  if (pendingQueueCount > 0) "এখনই ব্যাকআপ নিন (${pendingQueueCount}টি বাকি)"
                  else "এখনই ব্যাকআপ যাচাই করুন",
              )
            }
          }
        }
      }

      // Sync Frequency selector card
      item(key = "frequency_selector_card") {
        Surface(
          color = SlateCard,
          shape = MaterialTheme.shapes.large,
          border = BorderStroke(1.dp, SlateBorder),
          modifier = Modifier.fillMaxWidth().testTag("backup_frequency_card"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = EmeraldBright,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "ব্যাকআপের সময়-ব্যবধান",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              BackupFrequency.entries.forEach { freq ->
                val selected = config.frequency == freq
                Surface(
                  color = if (selected) EmeraldContainer.copy(alpha = 0.55f) else SlateElevated.copy(alpha = 0.5f),
                  shape = MaterialTheme.shapes.medium,
                  border =
                    BorderStroke(
                      1.dp,
                      if (selected) EmeraldPrimary.copy(alpha = 0.7f) else SlateBorder.copy(alpha = 0.6f),
                    ),
                  modifier =
                    Modifier.fillMaxWidth()
                      .clip(MaterialTheme.shapes.medium)
                      .clickable { onSelectFrequency(freq) }
                      .testTag("backup_freq_${freq.name.lowercase()}"),
                ) {
                  Row(
                    modifier =
                      Modifier.fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    RadioButton(
                      selected = selected,
                      onClick = { onSelectFrequency(freq) },
                      colors =
                        RadioButtonDefaults.colors(
                          selectedColor = EmeraldBright,
                          unselectedColor = TextSecondary,
                        ),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = freq.labelBn,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color =
                          if (selected) EmeraldBright
                          else MaterialTheme.colorScheme.onSurface,
                      )
                      Text(
                        text = freq.subtitleBn,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    if (selected) {
                      Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "নির্বাচিত",
                        tint = EmeraldBright,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Network & Battery Constraints card
      item(key = "constraints_card") {
        Surface(
          color = SlateCard,
          shape = MaterialTheme.shapes.large,
          border = BorderStroke(1.dp, SlateBorder),
          modifier = Modifier.fillMaxWidth().testTag("backup_constraints_card"),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Wifi,
                contentDescription = null,
                tint = CyanSecondary,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "নেটওয়ার্ক ও ব্যাটারি শর্ত",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "ইন্টারনেট সংযোগের ধরন",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                BackupNetworkPolicy.entries.forEach { policy ->
                  val selected = config.networkPolicy == policy
                  FilterChip(
                    selected = selected,
                    onClick = { onSelectNetworkPolicy(policy) },
                    leadingIcon = {
                      Icon(
                        imageVector =
                          if (policy == BackupNetworkPolicy.WIFI_ONLY) Icons.Rounded.Wifi
                          else Icons.Rounded.CloudDone,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                    },
                    label = { Text(policy.labelBn) },
                    colors =
                      FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanContainer,
                        selectedLabelColor = CyanSecondary,
                        selectedLeadingIconColor = CyanSecondary,
                      ),
                    modifier =
                      Modifier.minimumInteractiveComponentSize()
                        .testTag("backup_network_${policy.name.lowercase()}"),
                  )
                }
              }
              Text(
                text = config.networkPolicy.subtitleBn,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
              )
            }

            HorizontalDivider(color = SlateBorder.copy(alpha = 0.6f))

            ConstraintToggleRow(
              icon = Icons.Rounded.BatterySaver,
              title = "ব্যাটারি কম থাকলে স্থগিত",
              subtitle = "ব্যাটারি খুব কমে গেলে ব্যাকগ্রাউন্ড ব্যাকআপ সাময়িকভাবে থামবে",
              checked = config.requireBatteryNotLow,
              onCheckedChange = onToggleRequireBatteryNotLow,
              testTag = "backup_battery_not_low_switch",
            )

            ConstraintToggleRow(
              icon = Icons.Rounded.BatteryChargingFull,
              title = "শুধু চার্জে থাকা অবস্থায়",
              subtitle = "ফোন চার্জারে লাগানো থাকলে তবেই নির্ধারিত ব্যাকআপ চলবে",
              checked = config.requireCharging,
              onCheckedChange = onToggleRequireCharging,
              testTag = "backup_require_charging_switch",
            )
          }
        }
      }

      // Reliability & WorkManager notes
      item(key = "reliability_info_card") {
        Surface(
          color = SlateElevated.copy(alpha = 0.65f),
          shape = MaterialTheme.shapes.medium,
          border = BorderStroke(1.dp, SlateBorder.copy(alpha = 0.7f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = if (isOnline) Icons.Rounded.Info else Icons.Rounded.WifiOff,
              contentDescription = null,
              tint = CyanSecondary,
              modifier = Modifier.size(18.dp).padding(top = 2.dp),
            )
            Text(
              text =
                "সব পরিবর্তন সাথে সাথে Android WorkManager-এ সংরক্ষিত হয়। ফোন রিস্টার্ট হলেও শিডিউল চালু থাকবে এবং নেটওয়ার্ক ড্রপ হলে এক্সপোনেনশিয়াল ব্যাকঅফে স্বয়ংক্রিয়ভাবে রিট্রাই করবে।",
              style = MaterialTheme.typography.bodySmall,
              color = TextSecondary,
            )
          }
        }
      }

      item { Spacer(modifier = Modifier.height(16.dp)) }
    }
  }
}

@Composable
private fun ScheduleInfoRow(
  label: String,
  value: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun ConstraintToggleRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (checked) EmeraldBright else TextSecondary,
      modifier = Modifier.size(20.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = TextSecondary,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = MidnightNavy,
          checkedTrackColor = EmeraldPrimary,
        ),
      modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag),
    )
  }
}

private fun formatScheduleTime(epochMs: Long): String {
  if (epochMs <= 0L) return "অজানা"
  val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
  return fmt.format(Date(epochMs))
}
