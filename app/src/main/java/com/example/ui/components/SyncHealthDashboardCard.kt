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
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DevicePlatform
import com.example.model.RegisteredDevice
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private const val ACTIVE_DEVICE_WINDOW_MS = 15L * 60_000L
private const val RECENT_DEVICE_WINDOW_MS = 24L * 60L * 60_000L

@Composable
fun SyncHealthDashboardCard(
  isOnline: Boolean,
  lastSyncedEpochMs: Long,
  devices: List<RegisteredDevice>,
  currentDeviceId: String,
  queuedUploadCount: Int,
  flushProgress: FlushProgress?,
  lastSyncError: String?,
  onVerifyAndSyncNow: () -> Unit,
  onPingAllDevices: (() -> Unit)? = null,
  onCopyDeviceId: (String) -> Unit = {},
  initiallyExpanded: Boolean = true,
  isVerifying: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val clipboardManager = LocalClipboardManager.current
  var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
  var copiedDeviceId by remember { mutableStateOf<String?>(null) }
  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

  // Keep relative timestamps accurate in real time while visible.
  LaunchedEffect(Unit) {
    while (true) {
      delay(30_000L)
      nowMs = System.currentTimeMillis()
    }
  }

  LaunchedEffect(copiedDeviceId) {
    if (copiedDeviceId != null) {
      delay(2_000L)
      copiedDeviceId = null
    }
  }

  val isSyncing = flushProgress != null || isVerifying
  val sortedDevices =
    remember(devices, currentDeviceId) {
      devices
        .filter { it.deviceId.isNotBlank() }
        .sortedWith(
          compareByDescending<RegisteredDevice> { it.deviceId == currentDeviceId }
            .thenByDescending { it.lastSeenAt?.toDate()?.time ?: it.updatedAt?.toDate()?.time ?: 0L }
        )
    }

  val activeCount =
    remember(sortedDevices, currentDeviceId, isOnline, nowMs) {
      sortedDevices.count { dev ->
        if (dev.deviceId == currentDeviceId && isOnline) return@count true
        val seenMs = dev.lastSeenAt?.toDate()?.time ?: dev.updatedAt?.toDate()?.time ?: 0L
        seenMs > 0L && nowMs - seenMs <= ACTIVE_DEVICE_WINDOW_MS
      }
    }
  val remoteAndroidCount =
    remember(sortedDevices, currentDeviceId) {
      sortedDevices.count {
        it.deviceId != currentDeviceId &&
          DevicePlatform.safeValueOf(it.platform) == DevicePlatform.ANDROID
      }
    }

  val (statusLabel, statusDetail, statusColor, statusContainer, statusIcon) =
    when {
      !isOnline ->
        HealthBadgeState(
          label = "অফলাইন",
          detail =
            if (queuedUploadCount > 0) "ইন্টারনেট নেই • ${queuedUploadCount}টি কিউতে"
            else "নেটওয়ার্ক বিচ্ছিন্ন — এলে অটো সিঙ্ক",
          color = CoralError,
          container = CoralContainer,
          icon = Icons.Rounded.CloudOff,
        )
      isSyncing ->
        HealthBadgeState(
          label = "সিঙ্ক হচ্ছে",
          detail =
            flushProgress?.let { "${it.completed}/${it.total} আপলোড চলছে..." }
              ?: "ক্লাউড সংযোগ যাচাই হচ্ছে...",
          color = CyanSecondary,
          container = CyanContainer,
          icon = Icons.Rounded.CloudSync,
        )
      !lastSyncError.isNullOrBlank() ->
        HealthBadgeState(
          label = "সতর্কতা",
          detail = lastSyncError.take(64),
          color = AmberWarning,
          container = AmberContainer,
          icon = Icons.Rounded.ErrorOutline,
        )
      queuedUploadCount > 0 ->
        HealthBadgeState(
          label = "অপেক্ষমাণ",
          detail = "${queuedUploadCount}টি রেকর্ড ব্যাকআপ কিউতে আছে",
          color = AmberWarning,
          container = AmberContainer,
          icon = Icons.Rounded.Schedule,
        )
      else ->
        HealthBadgeState(
          label = "অনলাইন • সুস্থ",
          detail = "রিয়েল-টাইম ক্লাউড ভল্ট সংযুক্ত",
          color = EmeraldBright,
          container = EmeraldContainer,
          icon = Icons.Rounded.CloudDone,
        )
    }

  val pulseTransition = rememberInfiniteTransition(label = "sync_health_pulse")
  val pulseAlpha by
    pulseTransition.animateFloat(
      initialValue = 1f,
      targetValue = 0.35f,
      animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
      label = "sync_health_dot_alpha",
    )

  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.large,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          brush = Brush.linearGradient(listOf(statusColor.copy(alpha = 0.65f), SlateBorder)),
          shape = MaterialTheme.shapes.large,
        )
        .testTag("sync_health_dashboard_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header row (tap to expand/collapse active devices list)
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable { expanded = !expanded }
            .padding(vertical = 2.dp)
            .testTag("sync_health_header_toggle"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Box(
            modifier =
              Modifier.size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(statusContainer.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = statusIcon,
              contentDescription = null,
              tint = statusColor,
              modifier = Modifier.size(20.dp),
            )
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
              text = "সিঙ্ক হেলথ ড্যাশবোর্ড",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = statusDetail,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = statusContainer.copy(alpha = 0.85f),
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("sync_health_connection_badge"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Box(
                modifier =
                  Modifier.size(7.dp)
                    .alpha(if (isOnline || isSyncing) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(statusColor)
              )
              Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = statusColor,
                maxLines = 1,
              )
            }
          }
          Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "সংকুচিত করুন" else "বিস্তারিত দেখুন",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      // 2-column live telemetry tiles: Last Synced + Active Devices
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        TelemetryTile(
          label = "শেষ সফল সিঙ্ক",
          value = formatRelativeSyncTime(lastSyncedEpochMs, nowMs),
          subValue =
            if (lastSyncedEpochMs > 0L) formatExactSyncTimestamp(lastSyncedEpochMs)
            else "এখনও হয়নি",
          valueColor = if (lastSyncedEpochMs > 0L) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
          icon = Icons.Rounded.Schedule,
          modifier = Modifier.weight(1f).testTag("sync_health_last_synced_tile"),
        )
        TelemetryTile(
          label = "সক্রিয় ডিভাইস",
          value = "$activeCount / ${sortedDevices.size.coerceAtLeast(if (currentDeviceId.isNotBlank()) 1 else 0)}",
          subValue = if (isOnline) "সংযোগ: লাইভ" else "সংযোগ: অফলাইন",
          valueColor = if (activeCount > 0 && isOnline) CyanSecondary else AmberWarning,
          icon = Icons.Rounded.Devices,
          modifier = Modifier.weight(1f).testTag("sync_health_active_devices_tile"),
        )
      }

      // Expandable Active Device IDs + Verification Actions
      AnimatedVisibility(
        visible = expanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Surface(
            color = MidnightNavy.copy(alpha = 0.65f),
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, SlateBorder.copy(alpha = 0.6f), MaterialTheme.shapes.medium),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "ডিভাইস আইডি ও রিয়েল-টাইম অবস্থা",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(
                  imageVector = Icons.Rounded.Verified,
                  contentDescription = null,
                  tint = if (isOnline) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
              }

              if (sortedDevices.isEmpty()) {
                if (currentDeviceId.isNotBlank()) {
                  DeviceIdStatusRow(
                    deviceName = "এই ফোন",
                    deviceId = currentDeviceId,
                    platform = DevicePlatform.ANDROID,
                    isCurrentDevice = true,
                    statusText = if (isOnline) "অনলাইন" else "অফলাইন",
                    statusColor = if (isOnline) EmeraldBright else CoralError,
                    pendingCount = queuedUploadCount.toLong(),
                    copied = copiedDeviceId == currentDeviceId,
                    onCopy = {
                      clipboardManager.setText(AnnotatedString(currentDeviceId))
                      copiedDeviceId = currentDeviceId
                      onCopyDeviceId(currentDeviceId)
                    },
                  )
                } else {
                  Text(
                    text = "এখনও কোনো সক্রিয় ডিভাইস পাওয়া যায়নি। ইন্টারনেট সংযোগ চালু হলে তালিকা স্বয়ংক্রিয়ভাবে আপডেট হবে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                sortedDevices.forEach { dev ->
                  val isMine = dev.deviceId == currentDeviceId
                  val seenMs = dev.lastSeenAt?.toDate()?.time ?: dev.updatedAt?.toDate()?.time ?: 0L
                  val isActiveNow =
                    (isMine && isOnline) || (seenMs > 0L && nowMs - seenMs <= ACTIVE_DEVICE_WINDOW_MS)
                  val isRecent = seenMs > 0L && nowMs - seenMs <= RECENT_DEVICE_WINDOW_MS
                  val dotColor =
                    when {
                      isActiveNow -> EmeraldBright
                      isRecent -> CyanSecondary
                      else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                  val seenLabel =
                    when {
                      isMine && isOnline -> "এখন সক্রিয়"
                      isMine -> "অফলাইন"
                      seenMs > 0L -> formatRelativeSyncTime(seenMs, nowMs)
                      else -> "সময় অজানা"
                    }
                  DeviceIdStatusRow(
                    deviceName =
                      dev.deviceName.ifBlank {
                        dev.deviceModel.ifBlank {
                          if (isMine) "এই ফোন" else "সংযুক্ত ডিভাইস"
                        }
                      },
                    deviceId = dev.deviceId,
                    platform = DevicePlatform.safeValueOf(dev.platform),
                    isCurrentDevice = isMine,
                    statusText = seenLabel,
                    statusColor = dotColor,
                    pendingCount = if (isMine) queuedUploadCount.toLong() else dev.pendingBackupCount,
                    copied = copiedDeviceId == dev.deviceId,
                    onCopy = {
                      clipboardManager.setText(AnnotatedString(dev.deviceId))
                      copiedDeviceId = dev.deviceId
                      onCopyDeviceId(dev.deviceId)
                    },
                  )
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onVerifyAndSyncNow,
              enabled = !isSyncing,
              modifier =
                Modifier.weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("sync_health_verify_button"),
              shape = RoundedCornerShape(12.dp),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = EmeraldPrimary,
                  contentColor = MidnightNavy,
                ),
            ) {
              if (isSyncing) {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  color = MidnightNavy,
                  strokeWidth = 2.dp,
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (isSyncing) "যাচাই হচ্ছে..." else "এখনই যাচাই ও সিঙ্ক",
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            if (onPingAllDevices != null && remoteAndroidCount > 0) {
              OutlinedButton(
                onClick = onPingAllDevices,
                enabled = isOnline && !isSyncing,
                modifier =
                  Modifier.weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("sync_health_ping_all_button"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Sync,
                  contentDescription = null,
                  tint = CyanSecondary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                  text = "সব ফোনে সিগন্যাল",
                  color = CyanSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun TelemetryTile(
  label: String,
  value: String,
  subValue: String,
  valueColor: Color,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = SlateElevated,
    shape = MaterialTheme.shapes.medium,
    modifier =
      modifier.border(1.dp, SlateBorder.copy(alpha = 0.6f), MaterialTheme.shapes.medium),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(14.dp),
        )
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = value,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = valueColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subValue,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DeviceIdStatusRow(
  deviceName: String,
  deviceId: String,
  platform: DevicePlatform,
  isCurrentDevice: Boolean,
  statusText: String,
  statusColor: Color,
  pendingCount: Long,
  copied: Boolean,
  onCopy: () -> Unit,
) {
  Surface(
    color = SlateElevated.copy(alpha = 0.85f),
    shape = RoundedCornerShape(10.dp),
    modifier =
      Modifier.fillMaxWidth()
        .border(
          width = 1.dp,
          color = if (isCurrentDevice) EmeraldBright.copy(alpha = 0.35f) else SlateBorder.copy(alpha = 0.45f),
          shape = RoundedCornerShape(10.dp),
        )
        .testTag("sync_health_device_row_$deviceId"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector =
          if (platform == DevicePlatform.WEB) Icons.Rounded.Language
          else Icons.Rounded.Smartphone,
        contentDescription = platform.labelBn,
        tint = if (isCurrentDevice) EmeraldBright else CyanSecondary,
        modifier = Modifier.size(18.dp),
      )

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = deviceName,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (isCurrentDevice) {
            Surface(
              color = EmeraldContainer.copy(alpha = 0.8f),
              shape = RoundedCornerShape(50),
            ) {
              Text(
                text = "এই ফোন",
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldBright,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
              )
            }
          }
          if (pendingCount > 0L) {
            Surface(
              color = AmberContainer.copy(alpha = 0.8f),
              shape = RoundedCornerShape(50),
            ) {
              Text(
                text = "$pendingCount কিউ",
                style = MaterialTheme.typography.labelSmall,
                color = AmberWarning,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
              )
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier = Modifier.size(6.dp).clip(CircleShape).background(statusColor)
          )
          Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            color = statusColor,
            maxLines = 1,
          )
          Text(
            text = "•",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = deviceId,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
        }
      }

      IconButton(
        onClick = onCopy,
        modifier = Modifier.testTag("copy_device_id_$deviceId"),
      ) {
        Icon(
          imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
          contentDescription = if (copied) "কপি হয়েছে" else "ডিভাইস আইডি কপি করুন",
          tint = if (copied) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

private data class HealthBadgeState(
  val label: String,
  val detail: String,
  val color: Color,
  val container: Color,
  val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private fun formatRelativeSyncTime(epochMs: Long, nowMs: Long): String {
  if (epochMs <= 0L) return "অপেক্ষায়"
  val diff = (nowMs - epochMs).coerceAtLeast(0L)
  return when {
    diff < 60_000L -> "এইমাত্র"
    diff < 60 * 60_000L -> "${diff / 60_000L} মিনিট আগে"
    diff < 24 * 60 * 60_000L -> "${diff / (60 * 60_000L)} ঘণ্টা আগে"
    else -> "${diff / (24 * 60 * 60_000L)} দিন আগে"
  }
}

private fun formatExactSyncTimestamp(epochMs: Long): String =
  SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(epochMs))
