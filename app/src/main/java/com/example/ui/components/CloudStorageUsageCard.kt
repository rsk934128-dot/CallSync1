package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallRecording
import com.example.model.RegisteredDevice
import com.example.model.UploadStatus
import com.example.ui.screens.formatFileSize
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
import com.example.ui.theme.VioletAccent
import java.util.Locale

data class DeviceCloudUsage(
  val deviceId: String,
  val deviceName: String,
  val uploadedCount: Int,
  val uploadedBytes: Long,
  val pendingCount: Int,
  val pendingBytes: Long,
  val isCurrentDevice: Boolean,
)

data class CloudStorageMetrics(
  val totalUploadedBytes: Long = 0L,
  val totalUploadedCount: Int = 0,
  val totalPendingBytes: Long = 0L,
  val totalPendingCount: Int = 0,
  val deviceBreakdown: List<DeviceCloudUsage> = emptyList(),
)

val CLOUD_STORAGE_QUOTA_OPTIONS_MB = listOf(100, 500, 1024, 5120)

fun nextCloudStorageQuotaMb(currentMb: Int): Int {
  val idx = CLOUD_STORAGE_QUOTA_OPTIONS_MB.indexOfFirst { it >= currentMb }
  return if (idx < 0 || idx == CLOUD_STORAGE_QUOTA_OPTIONS_MB.lastIndex) {
    CLOUD_STORAGE_QUOTA_OPTIONS_MB.first()
  } else {
    CLOUD_STORAGE_QUOTA_OPTIONS_MB[idx + 1]
  }
}

fun formatQuotaLabel(quotaMb: Int): String =
  if (quotaMb >= 1024 && quotaMb % 1024 == 0) {
    "${quotaMb / 1024} GB"
  } else {
    "$quotaMb MB"
  }

fun computeCloudStorageMetrics(
  recordings: List<CallRecording>,
  devices: List<RegisteredDevice>,
  currentDeviceId: String,
): CloudStorageMetrics {
  val deviceLookup = devices.associateBy { it.deviceId }
  var totalUploadedBytes = 0L
  var totalUploadedCount = 0
  var totalPendingBytes = 0L
  var totalPendingCount = 0

  data class MutableDeviceAgg(
    val deviceId: String,
    var deviceName: String,
    var uploadedCount: Int = 0,
    var uploadedBytes: Long = 0L,
    var pendingCount: Int = 0,
    var pendingBytes: Long = 0L,
  )

  val perDevice = linkedMapOf<String, MutableDeviceAgg>()

  for (rec in recordings) {
    val devId = rec.deviceId.trim().ifEmpty { "_unknown_" }
    val resolvedName =
      when {
        devId == "_unknown_" -> rec.deviceName.ifBlank { "অন্যান্য ডিভাইস" }
        else ->
          deviceLookup[devId]?.let { it.deviceName.ifBlank { it.deviceModel } }
            ?.ifBlank { rec.deviceName }
            ?: rec.deviceName.ifBlank { "ফোন (${devId.take(6)})" }
      }
    val agg =
      perDevice.getOrPut(devId) {
        MutableDeviceAgg(deviceId = devId, deviceName = resolvedName)
      }
    if (agg.deviceName.isBlank() && resolvedName.isNotBlank()) {
      agg.deviceName = resolvedName
    }

    val status = UploadStatus.safeValueOf(rec.uploadStatus)
    val sizeBytes = rec.fileSizeBytes.coerceAtLeast(0L)
    if (status == UploadStatus.UPLOADED) {
      totalUploadedBytes += sizeBytes
      totalUploadedCount += 1
      agg.uploadedBytes += sizeBytes
      agg.uploadedCount += 1
    } else {
      totalPendingBytes += sizeBytes
      totalPendingCount += 1
      agg.pendingBytes += sizeBytes
      agg.pendingCount += 1
    }
  }

  val breakdown =
    perDevice.values
      .filter { it.uploadedCount > 0 || it.pendingCount > 0 }
      .map {
        DeviceCloudUsage(
          deviceId = it.deviceId,
          deviceName = it.deviceName,
          uploadedCount = it.uploadedCount,
          uploadedBytes = it.uploadedBytes,
          pendingCount = it.pendingCount,
          pendingBytes = it.pendingBytes,
          isCurrentDevice = currentDeviceId.isNotBlank() && it.deviceId == currentDeviceId,
        )
      }
      .sortedWith(
        compareByDescending<DeviceCloudUsage> { it.uploadedBytes }
          .thenByDescending { it.uploadedCount }
          .thenByDescending { it.isCurrentDevice }
      )

  return CloudStorageMetrics(
    totalUploadedBytes = totalUploadedBytes,
    totalUploadedCount = totalUploadedCount,
    totalPendingBytes = totalPendingBytes,
    totalPendingCount = totalPendingCount,
    deviceBreakdown = breakdown,
  )
}

@Composable
fun CloudStorageUsageCard(
  recordings: List<CallRecording>,
  devices: List<RegisteredDevice>,
  currentDeviceId: String,
  quotaMb: Int,
  onCycleQuotaMb: () -> Unit,
  onDeviceClick: ((String) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val metrics =
    remember(recordings, devices, currentDeviceId) {
      computeCloudStorageMetrics(recordings, devices, currentDeviceId)
    }

  val quotaBytes = quotaMb.toLong().coerceAtLeast(100L) * 1024L * 1024L
  val rawFraction =
    if (quotaBytes > 0L) (metrics.totalUploadedBytes.toDouble() / quotaBytes.toDouble()).toFloat()
    else 0f
  val clampedFraction = rawFraction.coerceIn(0f, 1f)
  val animatedFraction by
    animateFloatAsState(
      targetValue = clampedFraction,
      animationSpec = tween(durationMillis = 550),
      label = "cloud_storage_usage_fraction",
    )

  val isCritical = rawFraction >= 0.90f
  val isWarning = rawFraction >= 0.70f && !isCritical

  val statusAccent =
    when {
      isCritical -> CoralError
      isWarning -> AmberWarning
      else -> EmeraldBright
    }
  val statusContainer =
    when {
      isCritical -> CoralContainer
      isWarning -> AmberContainer
      else -> CyanContainer
    }
  val segmentPalette =
    remember {
      listOf(EmeraldBright, CyanSecondary, AmberWarning, VioletAccent, EmeraldPrimary)
    }

  val percentText =
    remember(rawFraction, metrics.totalUploadedBytes) {
      val pct = (rawFraction * 100f).coerceAtLeast(0f)
      when {
        metrics.totalUploadedBytes == 0L -> "0%"
        pct < 0.1f -> "<0.1%"
        pct < 10f -> String.format(Locale.US, "%.1f%%", pct)
        else -> String.format(Locale.US, "%.0f%%", pct.coerceAtMost(999f))
      }
    }

  val uploadedDevices =
    remember(metrics.deviceBreakdown) {
      metrics.deviceBreakdown.filter { it.uploadedCount > 0 || it.pendingCount > 0 }
    }
  var showAllDevices by remember { mutableStateOf(false) }
  val visibleDevices =
    if (showAllDevices || uploadedDevices.size <= 3) uploadedDevices
    else uploadedDevices.take(3)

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
                statusAccent.copy(alpha = 0.55f),
                CyanSecondary.copy(alpha = 0.25f),
                SlateBorder,
              )
            ),
          shape = MaterialTheme.shapes.large,
        )
        .testTag("cloud_storage_usage_card"),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.linearGradient(
              listOf(
                statusContainer.copy(alpha = 0.28f),
                SlateCard,
              )
            )
          )
          .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header + Quota Target Selector Chip
      Row(
        modifier = Modifier.fillMaxWidth(),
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
                .clip(CircleShape)
                .background(statusContainer.copy(alpha = 0.85f))
                .border(1.dp, statusAccent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector =
                if (metrics.totalUploadedCount > 0) Icons.Rounded.CloudDone
                else Icons.Rounded.CloudQueue,
              contentDescription = "ক্লাউড স্টোরেজ",
              tint = statusAccent,
              modifier = Modifier.size(20.dp),
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
              text = "ক্লাউড স্টোরেজ মিটার",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "সব সিঙ্কড ডিভাইসের আপলোডকৃত অডিও",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        Surface(
          color = SlateElevated.copy(alpha = 0.9f),
          shape = RoundedCornerShape(50),
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .border(1.dp, SlateBorder, RoundedCornerShape(50))
              .clip(RoundedCornerShape(50))
              .clickable { onCycleQuotaMb() }
              .testTag("cycle_cloud_quota_chip"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = "স্টোরেজ লক্ষ্যমাত্রা পরিবর্তন",
              tint = CyanSecondary,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = "লক্ষ্য ${formatQuotaLabel(quotaMb)}",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = CyanSecondary,
            )
          }
        }
      }

      // Main Size Readout + Percentage Badge
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = formatFileSize(metrics.totalUploadedBytes),
              style =
                MaterialTheme.typography.headlineSmall.copy(
                  fontFamily = MonoFontFamily,
                  fontWeight = FontWeight.Bold,
                ),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              modifier = Modifier.testTag("cloud_storage_total_text"),
            )
            Text(
              text = "/ ${formatQuotaLabel(quotaMb)}",
              style =
                MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(bottom = 3.dp),
            )
          }
          Text(
            text =
              "${metrics.totalUploadedCount}টি আপলোডকৃত ফাইল • ${
                metrics.deviceBreakdown.count { it.uploadedCount > 0 }
              }টি ডিভাইস",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Surface(
          color = statusContainer.copy(alpha = 0.85f),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.border(1.dp, statusAccent.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
        ) {
          Text(
            text = percentText,
            style =
              MaterialTheme.typography.labelLarge.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
              ),
            color = statusAccent,
            modifier =
              Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                .testTag("cloud_storage_percent_badge"),
          )
        }
      }

      // Multi-Segment Proportional Usage Bar
      val uploadedSegments =
        remember(metrics.deviceBreakdown, metrics.totalUploadedBytes, segmentPalette) {
          if (metrics.totalUploadedBytes <= 0L) emptyList()
          else {
            metrics.deviceBreakdown
              .filter { it.uploadedBytes > 0L }
              .mapIndexed { idx, dev ->
                val share = dev.uploadedBytes.toFloat() / metrics.totalUploadedBytes.toFloat()
                share to segmentPalette[idx % segmentPalette.size]
              }
          }
        }

      Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .height(12.dp)
              .clip(RoundedCornerShape(50))
              .background(MidnightNavy.copy(alpha = 0.9f))
              .border(1.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(50))
              .testTag("cloud_storage_progress_bar"),
        ) {
          Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
            val trackW = size.width
            val trackH = size.height
            if (trackW <= 0f || trackH <= 0f) return@Canvas

            val totalBarFraction =
              when {
                metrics.totalUploadedBytes <= 0L -> 0f
                rawFraction > 0f && animatedFraction < 0.03f -> 0.03f
                else -> animatedFraction
              }
            val filledWidth = trackW * totalBarFraction

            if (filledWidth > 0f && uploadedSegments.isNotEmpty()) {
              var cursorX = 0f
              val gapPx = if (uploadedSegments.size > 1) 2.dp.toPx() else 0f
              uploadedSegments.forEachIndexed { idx, (share, color) ->
                val rawSegW = filledWidth * share
                val segW =
                  if (idx == uploadedSegments.lastIndex) {
                    (filledWidth - cursorX).coerceAtLeast(0f)
                  } else {
                    (rawSegW - gapPx * 0.5f).coerceAtLeast(2.dp.toPx().coerceAtMost(filledWidth - cursorX))
                  }
                if (segW > 0f) {
                  drawRoundRect(
                    color = color,
                    topLeft = Offset(cursorX, 0f),
                    size = Size(segW, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f),
                  )
                  cursorX += segW + gapPx
                  if (cursorX >= filledWidth) return@forEachIndexed
                }
              }
            }
          }
        }

        if (metrics.totalPendingCount > 0) {
          Text(
            text =
              "আপলোড অপেক্ষমাণ: ${metrics.totalPendingCount}টি ফাইল (${formatFileSize(metrics.totalPendingBytes)}) — সিঙ্ক হলে মিটারে যোগ হবে",
            style = MaterialTheme.typography.labelSmall,
            color = AmberWarning,
          )
        } else if (isCritical) {
          Text(
            text = "সতর্কতা: নির্ধারিত লক্ষ্যমাত্রার প্রায় কাছাকাছি পৌঁছেছে",
            style = MaterialTheme.typography.labelSmall,
            color = CoralError,
          )
        } else if (isWarning) {
          Text(
            text = "নির্ধারিত স্টোরেজ লক্ষ্যমাত্রার ৭০% ছাড়িয়েছে",
            style = MaterialTheme.typography.labelSmall,
            color = AmberWarning,
          )
        }
      }

      // Per-Device Breakdown
      if (uploadedDevices.isEmpty()) {
        Surface(
          color = MidnightNavy.copy(alpha = 0.55f),
          shape = MaterialTheme.shapes.medium,
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, SlateBorder.copy(alpha = 0.5f), MaterialTheme.shapes.medium),
        ) {
          Text(
            text = "এখনো কোনো রেকর্ডিং ক্লাউডে আপলোড হয়নি। কল সিঙ্ক হলে এখানে ডিভাইসভিত্তিক সাইজ ও অনুপাত দেখাবে।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp),
          )
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          visibleDevices.forEachIndexed { idx, dev ->
            val segColor =
              if (dev.uploadedBytes > 0L) segmentPalette[idx % segmentPalette.size]
              else SlateBorder
            val shareFraction =
              if (metrics.totalUploadedBytes > 0L) {
                (dev.uploadedBytes.toFloat() / metrics.totalUploadedBytes.toFloat()).coerceIn(0f, 1f)
              } else 0f
            val sharePct =
              if (metrics.totalUploadedBytes > 0L && dev.uploadedBytes > 0L) {
                val p = shareFraction * 100f
                if (p < 1f) "<1%" else "${p.toInt()}%"
              } else "0%"
            val canOpenDevice = onDeviceClick != null && dev.deviceId != "_unknown_"

            Surface(
              color = MidnightNavy.copy(alpha = 0.55f),
              shape = MaterialTheme.shapes.medium,
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .border(
                    width = 1.dp,
                    color =
                      if (dev.isCurrentDevice) segColor.copy(alpha = 0.45f)
                      else SlateBorder.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.medium,
                  )
                  .clip(MaterialTheme.shapes.medium)
                  .then(
                    if (canOpenDevice) {
                      Modifier.clickable { onDeviceClick?.invoke(dev.deviceId) }
                    } else {
                      Modifier
                    }
                  )
                  .testTag("cloud_storage_device_row_${dev.deviceId}"),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    Box(
                      modifier =
                        Modifier.size(10.dp)
                          .clip(CircleShape)
                          .background(segColor),
                    )
                    Icon(
                      imageVector = Icons.Rounded.Smartphone,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(15.dp),
                    )
                    Text(
                      text = dev.deviceName,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.Medium,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false),
                    )
                    if (dev.isCurrentDevice) {
                      Surface(
                        color = EmeraldContainer.copy(alpha = 0.85f),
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
                  }

                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Text(
                      text = "${formatFileSize(dev.uploadedBytes)} · $sharePct",
                      style =
                        MaterialTheme.typography.labelSmall.copy(
                          fontFamily = MonoFontFamily,
                          fontWeight = FontWeight.SemiBold,
                        ),
                      color = segColor,
                    )
                    if (canOpenDevice) {
                      Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "এই ডিভাইসের কল দেখুন",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                      )
                    }
                  }
                }

                // Thin proportional bar + file count subtitle
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Box(
                    modifier =
                      Modifier.weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(SlateElevated.copy(alpha = 0.9f)),
                  ) {
                    if (shareFraction > 0f) {
                      Box(
                        modifier =
                          Modifier.fillMaxWidth(shareFraction.coerceAtLeast(0.03f))
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(segColor),
                      )
                    }
                  }
                  Text(
                    text =
                      buildString {
                        append("${dev.uploadedCount}টি সিঙ্কড")
                        if (dev.pendingCount > 0) append(" • ${dev.pendingCount} অপেক্ষমাণ")
                      },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                  )
                }
              }
            }
          }
        }

        AnimatedVisibility(
          visible = uploadedDevices.size > 3,
          enter = fadeIn() + expandVertically(),
          exit = fadeOut() + shrinkVertically(),
        ) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { showAllDevices = !showAllDevices }
                .padding(vertical = 4.dp)
                .testTag("toggle_all_storage_devices_button"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text =
                if (showAllDevices) "সংক্ষেপে দেখুন"
                else "আরও ${uploadedDevices.size - 3}টি ডিভাইস দেখুন",
              style = MaterialTheme.typography.labelMedium,
              color = CyanSecondary,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector =
                if (showAllDevices) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = null,
              tint = CyanSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}
