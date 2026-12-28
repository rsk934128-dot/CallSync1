package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FirestoreDiagnosticsState
import com.example.data.FirestoreIndexVerificationReport
import com.example.data.IndexCheckResult
import com.example.data.IndexProbeStatus
import com.example.model.CallRecording
import com.example.model.RegisteredDevice
import com.example.model.hasCloudAudio
import com.example.model.isFirestoreSyncFailed
import com.example.model.isWebhookFailureOnly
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private const val FIRESTORE_SPARK_STORAGE_BYTES = 1024L * 1024L * 1024L // 1 GiB
private const val BASE64_OVERHEAD_FACTOR = 1.35 // Base64 + small chunk metadata overhead
private const val ACTIVE_WINDOW_MS = 15L * 60_000L

data class DeviceFirestoreSyncMetrics(
  val deviceId: String,
  val deviceName: String,
  val isCurrentDevice: Boolean,
  val isOnlineRecent: Boolean,
  val lastSeenMs: Long,
  val totalCount: Int,
  val syncedCount: Int,
  val pendingCount: Int,
  val failedCount: Int,
  val totalChunks: Long,
  val totalBytes: Long,
)

data class FirestoreUsageSummary(
  val totalDocs: Int,
  val syncedAudioDocs: Int,
  val pendingAudioDocs: Int,
  val firestoreFailedDocs: Int,
  val webhookOnlyFailedDocs: Int,
  val totalAudioChunks: Long,
  val estimatedFirestoreBytes: Long,
  val deviceRows: List<DeviceFirestoreSyncMetrics>,
)

fun computeFirestoreUsageSummary(
  recordings: List<CallRecording>,
  devices: List<RegisteredDevice>,
  currentDeviceId: String,
  isCurrentDeviceOnline: Boolean,
): FirestoreUsageSummary {
  var synced = 0
  var pending = 0
  var fsFailed = 0
  var webhookOnlyFailed = 0
  var totalChunks = 0L
  var estimatedBytes = 0L

  val deviceLookup = devices.associateBy { it.deviceId }
  val nowMs = System.currentTimeMillis()

  data class MutableDev(
    val deviceId: String,
    var name: String,
    var isOnlineRecent: Boolean,
    var lastSeenMs: Long,
    var total: Int = 0,
    var synced: Int = 0,
    var pending: Int = 0,
    var failed: Int = 0,
    var chunks: Long = 0L,
    var bytes: Long = 0L,
  )

  val perDevice = linkedMapOf<String, MutableDev>()

  // Seed with every registered device so idle/zero-recording phones remain visible.
  for (dev in devices) {
    if (dev.deviceId.isBlank()) continue
    val seenMs = dev.lastSeenAt?.toDate()?.time ?: dev.updatedAt?.toDate()?.time ?: 0L
    val active =
      (dev.deviceId == currentDeviceId && isCurrentDeviceOnline) ||
        (seenMs > 0L && nowMs - seenMs <= ACTIVE_WINDOW_MS)
    perDevice[dev.deviceId] =
      MutableDev(
        deviceId = dev.deviceId,
        name = dev.deviceName.ifBlank { dev.deviceModel.ifBlank { dev.deviceId.take(10) } },
        isOnlineRecent = active,
        lastSeenMs = seenMs,
      )
  }

  for (rec in recordings) {
    val hasAudio = rec.hasCloudAudio()
    val isFsFailed = rec.isFirestoreSyncFailed()
    val isWebOnlyFail = rec.isWebhookFailureOnly()
    when {
      hasAudio -> synced += 1
      isFsFailed -> fsFailed += 1
      else -> pending += 1
    }
    if (isWebOnlyFail && !isFsFailed) {
      webhookOnlyFailed += 1
    }
    val safeChunks = rec.audioChunkCount.coerceAtLeast(0L)
    totalChunks += safeChunks
    if (safeChunks > 0L) {
      estimatedBytes += (rec.fileSizeBytes.coerceAtLeast(0L).toDouble() * BASE64_OVERHEAD_FACTOR).toLong()
    } else {
      // Metadata-only doc overhead estimate (~1.5 KB)
      estimatedBytes += 1536L
    }

    val devId = rec.deviceId.trim().ifEmpty { "_unknown_" }
    val devInfo = deviceLookup[devId]
    val entry =
      perDevice.getOrPut(devId) {
        val seenMs = devInfo?.lastSeenAt?.toDate()?.time ?: devInfo?.updatedAt?.toDate()?.time ?: 0L
        MutableDev(
          deviceId = devId,
          name =
            when {
              devId == "_unknown_" -> rec.deviceName.ifBlank { "অন্যান্য ডিভাইস" }
              devInfo != null -> devInfo.deviceName.ifBlank { devInfo.deviceModel.ifBlank { devId.take(10) } }
              else -> rec.deviceName.ifBlank { devId.take(12) }
            },
          isOnlineRecent =
            (devId == currentDeviceId && isCurrentDeviceOnline) ||
              (seenMs > 0L && nowMs - seenMs <= ACTIVE_WINDOW_MS),
          lastSeenMs = seenMs,
        )
      }
    entry.total += 1
    when {
      hasAudio -> entry.synced += 1
      isFsFailed -> entry.failed += 1
      else -> entry.pending += 1
    }
    entry.chunks += safeChunks
    entry.bytes += rec.fileSizeBytes.coerceAtLeast(0L)
  }

  val rows =
    perDevice.values
      .map { d ->
        DeviceFirestoreSyncMetrics(
          deviceId = d.deviceId,
          deviceName = d.name,
          isCurrentDevice = d.deviceId == currentDeviceId,
          isOnlineRecent = d.isOnlineRecent,
          lastSeenMs = d.lastSeenMs,
          totalCount = d.total,
          syncedCount = d.synced,
          pendingCount = d.pending,
          failedCount = d.failed,
          totalChunks = d.chunks,
          totalBytes = d.bytes,
        )
      }
      .sortedWith(
        compareByDescending<DeviceFirestoreSyncMetrics> { it.isCurrentDevice }
          .thenByDescending { it.isOnlineRecent }
          .thenByDescending { it.totalCount }
      )

  return FirestoreUsageSummary(
    totalDocs = recordings.size,
    syncedAudioDocs = synced,
    pendingAudioDocs = pending,
    firestoreFailedDocs = fsFailed,
    webhookOnlyFailedDocs = webhookOnlyFailed,
    totalAudioChunks = totalChunks,
    estimatedFirestoreBytes = estimatedBytes,
    deviceRows = rows,
  )
}

@Composable
fun FirestoreQuotaDiagnosticsCard(
  recordings: List<CallRecording>,
  devices: List<RegisteredDevice>,
  currentDeviceId: String,
  isOnline: Boolean,
  queuedUploadCount: Int,
  quotaMb: Int,
  lastSyncError: String?,
  diagnosticsState: FirestoreDiagnosticsState,
  onRunDiagnosticsProbe: () -> Unit,
  onVerifyCompositeIndexes: () -> Unit = {},
  onCycleQuotaMb: () -> Unit,
  onCopyDeviceId: (String) -> Unit = {},
  initiallyExpanded: Boolean = true,
  modifier: Modifier = Modifier,
) {
  val clipboardManager = LocalClipboardManager.current
  var expanded by remember(initiallyExpanded) { mutableStateOf(initiallyExpanded) }
  var copiedId by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(copiedId) {
    if (copiedId != null) {
      delay(2_000L)
      copiedId = null
    }
  }

  val summary =
    remember(recordings, devices, currentDeviceId, isOnline) {
      computeFirestoreUsageSummary(recordings, devices, currentDeviceId, isOnline)
    }

  val targetQuotaBytes = quotaMb.toLong().coerceAtLeast(100L) * 1024L * 1024L
  val sparkRatio =
    (summary.estimatedFirestoreBytes.toDouble() / FIRESTORE_SPARK_STORAGE_BYTES.toDouble())
      .toFloat()
      .coerceIn(0f, 1f)
  val targetRatio =
    (summary.estimatedFirestoreBytes.toDouble() / targetQuotaBytes.toDouble())
      .toFloat()
      .coerceIn(0f, 1f)

  val quotaExhausted =
    diagnosticsState.lastProbeErrorCode == "RESOURCE_EXHAUSTED" ||
      lastSyncError?.contains("RESOURCE_EXHAUSTED", ignoreCase = true) == true

  val (badgeText, badgeColor, badgeBg) =
    when {
      !isOnline -> Triple("অফলাইন", CoralError, CoralContainer)
      quotaExhausted -> Triple("কোটা পূর্ণ", CoralError, CoralContainer)
      diagnosticsState.isProbing -> Triple("যাচাই চলছে...", CyanSecondary, CyanContainer)
      diagnosticsState.lastProbeOk == false -> Triple("সংযোগ ত্রুটি", CoralError, CoralContainer)
      diagnosticsState.lastProbeOk == true -> Triple("${diagnosticsState.lastProbeLatencyMs ?: 0} ms ✓", EmeraldBright, EmeraldContainer)
      summary.firestoreFailedDocs > 0 -> Triple("${summary.firestoreFailedDocs} ব্যর্থ", AmberWarning, AmberContainer)
      else -> Triple("স্বাভাবিক ✓", EmeraldBright, EmeraldContainer)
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
              !isOnline || quotaExhausted || diagnosticsState.lastProbeOk == false ->
                CoralError.copy(alpha = 0.55f)
              summary.firestoreFailedDocs > 0 -> AmberWarning.copy(alpha = 0.45f)
              else -> CyanSecondary.copy(alpha = 0.38f)
            },
          shape = MaterialTheme.shapes.large,
        )
        .testTag("firestore_quota_diagnostics_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header Row
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable { expanded = !expanded }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(38.dp)
              .clip(CircleShape)
              .background(CyanContainer.copy(alpha = 0.75f))
              .border(1.dp, CyanSecondary.copy(alpha = 0.45f), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.DataUsage,
            contentDescription = null,
            tint = CyanSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
          Text(
            text = "Firestore কোটা ও ডায়াগনস্টিকস",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "স্টোরেজ ব্যবহার, সার্ভার ল্যাটেন্সি ও মাল্টি-ডিভাইস সিঙ্ক",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Surface(
          color = badgeBg.copy(alpha = 0.7f),
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = badgeColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
          )
        }
        Icon(
          imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (expanded) "সংকুচিত করুন" else "বিস্তারিত দেখুন",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      AnimatedVisibility(
        visible = expanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          // Storage Usage vs Target & Free Tier 1 GiB Meter
          Surface(
            color = SlateElevated.copy(alpha = 0.75f),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.medium),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column {
                  Text(
                    text = "আনুমানিক Firestore স্টোরেজ",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = formatFileSize(summary.estimatedFirestoreBytes),
                      style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
                      fontWeight = FontWeight.Bold,
                      color =
                        when {
                          targetRatio >= 0.9f -> CoralError
                          targetRatio >= 0.7f -> AmberWarning
                          else -> EmeraldBright
                        },
                    )
                    Text(
                      text = "/ ${formatQuotaLabel(quotaMb)} (Free: 1 GB)",
                      style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.padding(bottom = 3.dp),
                    )
                  }
                }
                Surface(
                  onClick = onCycleQuotaMb,
                  color = SlateCard,
                  shape = RoundedCornerShape(50),
                  modifier =
                    Modifier.minimumInteractiveComponentSize()
                      .border(1.dp, SlateBorder, RoundedCornerShape(50))
                      .testTag("diag_cycle_quota_button"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      Icons.Rounded.Tune,
                      contentDescription = "কোটা লক্ষ্য পরিবর্তন",
                      tint = CyanSecondary,
                      modifier = Modifier.size(14.dp),
                    )
                    Text(
                      text = formatQuotaLabel(quotaMb),
                      style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                }
              }

              val barColor =
                when {
                  targetRatio >= 0.9f -> CoralError
                  targetRatio >= 0.7f -> AmberWarning
                  else -> EmeraldPrimary
                }
              Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                drawRoundRect(
                  color = Color(0xFF1F2B3D),
                  topLeft = Offset.Zero,
                  size = size,
                  cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                )
                val fillW = (size.width * targetRatio).coerceAtLeast(if (summary.estimatedFirestoreBytes > 0L) 6f else 0f)
                if (fillW > 0f) {
                  drawRoundRect(
                    color = barColor,
                    topLeft = Offset.Zero,
                    size = Size(fillW, size.height),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                  )
                }
              }

              val sparkPct = String.format(Locale.US, "%.1f%%", sparkRatio * 100f)
              Text(
                text = "Base64 চ্যাঙ্কসহ হিসাবকৃত • Spark Free 1 GiB সীমার $sparkPct ব্যবহৃত",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Document & Queue Metrics Grid (2 rows × 2 tiles)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            DiagnosticMetricTile(
              label = "মোট কল ডকুমেন্ট",
              value = "${summary.totalDocs}",
              sub = "${summary.totalAudioChunks} চ্যাঙ্ক সংরক্ষিত",
              accent = CyanSecondary,
              modifier = Modifier.weight(1f),
            )
            DiagnosticMetricTile(
              label = "Firestore সিঙ্কড",
              value = "${summary.syncedAudioDocs}",
              sub = "সব ডিভাইসে প্লেযোগ্য",
              accent = EmeraldBright,
              modifier = Modifier.weight(1f),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            DiagnosticMetricTile(
              label = "Firestore ব্যর্থ / কিউ",
              value = "${summary.firestoreFailedDocs} / $queuedUploadCount",
              sub = if (summary.pendingAudioDocs > 0) "${summary.pendingAudioDocs}টি অডিও বাকি" else "সব আপলোড পরিষ্কার",
              accent = if (summary.firestoreFailedDocs > 0) CoralError else AmberWarning,
              modifier = Modifier.weight(1f),
            )
            DiagnosticMetricTile(
              label = "ওয়েবহুক আলাদা ব্যর্থ",
              value = "${summary.webhookOnlyFailedDocs}",
              sub = "Firestore কোটার বাইরে",
              accent = if (summary.webhookOnlyFailedDocs > 0) AmberWarning else EmeraldBright,
              modifier = Modifier.weight(1f),
            )
          }

          // Live Server Probe Section
          Surface(
            color =
              when {
                diagnosticsState.lastProbeOk == false -> CoralContainer.copy(alpha = 0.45f)
                diagnosticsState.lastProbeOk == true -> EmeraldContainer.copy(alpha = 0.4f)
                else -> SlateElevated.copy(alpha = 0.65f)
              },
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(
                  1.dp,
                  when {
                    diagnosticsState.lastProbeOk == false -> CoralError.copy(alpha = 0.5f)
                    diagnosticsState.lastProbeOk == true -> EmeraldPrimary.copy(alpha = 0.45f)
                    else -> SlateBorder
                  },
                  MaterialTheme.shapes.medium,
                ),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector =
                    when {
                      !isOnline -> Icons.Rounded.CloudOff
                      diagnosticsState.lastProbeOk == false -> Icons.Rounded.ErrorOutline
                      diagnosticsState.lastProbeOk == true -> Icons.Rounded.CloudDone
                      else -> Icons.Rounded.Speed
                    },
                  contentDescription = null,
                  tint =
                    when {
                      !isOnline || diagnosticsState.lastProbeOk == false -> CoralError
                      diagnosticsState.lastProbeOk == true -> EmeraldBright
                      else -> CyanSecondary
                    },
                  modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text =
                      diagnosticsState.lastProbeMessage
                        ?: "লাইভ সার্ভার সংযোগ ও কোটা পরীক্ষা করতে নিচের বাটনে চাপ দিন",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  if (diagnosticsState.lastProbeEpochMs > 0L) {
                    val timeFmt = remember { SimpleDateFormat("hh:mm:ss a", Locale.getDefault()) }
                    val codeTag = diagnosticsState.lastProbeErrorCode?.let { " • $it" }.orEmpty()
                    Text(
                      text = "সর্বশেষ যাচাই: ${timeFmt.format(Date(diagnosticsState.lastProbeEpochMs))}$codeTag",
                      style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }

              Button(
                onClick = onRunDiagnosticsProbe,
                enabled = !diagnosticsState.isProbing,
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("run_firestore_probe_button"),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = CyanSecondary,
                    contentColor = MidnightNavy,
                  ),
                contentPadding = PaddingValues(vertical = 10.dp),
              ) {
                if (diagnosticsState.isProbing) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MidnightNavy,
                    strokeWidth = 2.dp,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("Firestore যাচাই হচ্ছে...", fontWeight = FontWeight.SemiBold)
                } else {
                  Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(17.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("এখনই কোটা ও ডায়াগনস্টিকস যাচাই", fontWeight = FontWeight.SemiBold)
                }
              }
            }
          }

          // Composite Index Verification & Query Optimization Section
          CompositeIndexDiagnosticsSection(
            report = diagnosticsState.indexReport,
            isOnline = isOnline,
            onVerifyClick = onVerifyCompositeIndexes,
          )

          // Multi-Device Sync Status Breakdown
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                Icons.Rounded.Devices,
                contentDescription = null,
                tint = EmeraldBright,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "মাল্টি-ডিভাইস সিঙ্ক অবস্থা (${summary.deviceRows.size}টি ডিভাইস)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }

            if (summary.deviceRows.isEmpty()) {
              Text(
                text = "এখনও কোনো ডিভাইস নিবন্ধিত হয়নি",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              for (row in summary.deviceRows) {
                DeviceDiagnosticsRow(
                  row = row,
                  isCopied = copiedId == row.deviceId,
                  onCopy = {
                    clipboardManager.setText(AnnotatedString(row.deviceId))
                    copiedId = row.deviceId
                    onCopyDeviceId(row.deviceId)
                  },
                )
              }
            }
          }

          // Official Spark Free Tier Reference Note (transparent, no fake counters)
          Surface(
            color = SlateElevated.copy(alpha = 0.55f),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder.copy(alpha = 0.8f), MaterialTheme.shapes.small),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Icon(
                Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp).padding(top = 1.dp),
              )
              Text(
                text =
                  "Firestore Spark Free সীমা: ৫০,০০০ reads/দিন • ২০,০০০ writes/দিন • ২০,০০০ deletes/দিন • ১ GiB স্টোরেজ। নির্ভুল দৈনিক read/write হিসাব Firebase Console → Usage অংশে পাওয়া যাবে।",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun DiagnosticMetricTile(
  label: String,
  value: String,
  sub: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = SlateElevated.copy(alpha = 0.7f),
    shape = MaterialTheme.shapes.medium,
    modifier = modifier.border(1.dp, SlateBorder, MaterialTheme.shapes.medium),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium.copy(fontFamily = MonoFontFamily),
        fontWeight = FontWeight.Bold,
        color = accent,
        maxLines = 1,
      )
      Text(
        text = sub,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DeviceDiagnosticsRow(
  row: DeviceFirestoreSyncMetrics,
  isCopied: Boolean,
  onCopy: () -> Unit,
) {
  Surface(
    color = SlateElevated.copy(alpha = 0.65f),
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.medium),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier.size(8.dp)
              .clip(CircleShape)
              .background(if (row.isOnlineRecent) EmeraldBright else AmberWarning),
        )
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = row.deviceName,
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (row.isCurrentDevice) {
              Surface(
                color = EmeraldContainer.copy(alpha = 0.65f),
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
          Text(
            text = "${row.deviceId.take(18)} • ${formatFileSize(row.totalBytes)} (${row.totalChunks} চ্যাঙ্ক)",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onCopy,
          modifier = Modifier.testTag("diag_copy_device_${row.deviceId.take(10)}"),
        ) {
          Icon(
            imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
            contentDescription = "ডিভাইস আইডি কপি করুন",
            tint = if (isCopied) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }

      // Per-device stacked status bar
      val denom = row.totalCount.coerceAtLeast(1).toFloat()
      val syncedFrac = row.syncedCount / denom
      val pendingFrac = row.pendingCount / denom
      val failedFrac = row.failedCount / denom
      Canvas(modifier = Modifier.fillMaxWidth().height(5.dp)) {
        drawRoundRect(
          color = Color(0xFF1F2B3D),
          topLeft = Offset.Zero,
          size = size,
          cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
        )
        var x = 0f
        if (syncedFrac > 0f) {
          val w = size.width * syncedFrac
          drawRect(color = EmeraldPrimary, topLeft = Offset(x, 0f), size = Size(w, size.height))
          x += w
        }
        if (pendingFrac > 0f) {
          val w = size.width * pendingFrac
          drawRect(color = AmberWarning, topLeft = Offset(x, 0f), size = Size(w, size.height))
          x += w
        }
        if (failedFrac > 0f) {
          val w = size.width * failedFrac
          drawRect(color = CoralError, topLeft = Offset(x, 0f), size = Size(w, size.height))
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "মোট ${row.totalCount} • ✓ ${row.syncedCount}",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
          color = EmeraldBright,
        )
        Text(
          text = "বাকি ${row.pendingCount} • ব্যর্থ ${row.failedCount}",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
          color = if (row.failedCount > 0) CoralError else AmberWarning,
        )
      }
    }
  }
}

@Composable
private fun CompositeIndexDiagnosticsSection(
  report: FirestoreIndexVerificationReport,
  isOnline: Boolean,
  onVerifyClick: () -> Unit,
) {
  val uriHandler = LocalUriHandler.current
  val (pillText, pillColor, pillBg) =
    when {
      report.isVerifying -> Triple("যাচাই চলছে...", CyanSecondary, CyanContainer)
      report.totalCount == 0 -> Triple("স্বয়ংক্রিয়", CyanSecondary, CyanContainer)
      report.missingIndexCount > 0 ->
        Triple("${report.missingIndexCount}টি missing", AmberWarning, AmberContainer)
      report.readyCount == report.totalCount ->
        Triple("${report.readyCount}/${report.totalCount} প্রস্তুত ✓", EmeraldBright, EmeraldContainer)
      else ->
        Triple("${report.readyCount}/${report.totalCount} প্রস্তুত", AmberWarning, AmberContainer)
    }

  Surface(
    color = SlateElevated.copy(alpha = 0.7f),
    shape = MaterialTheme.shapes.medium,
    modifier =
      Modifier.fillMaxWidth()
        .border(
          1.dp,
          when {
            report.missingIndexCount > 0 -> AmberWarning.copy(alpha = 0.5f)
            report.totalCount > 0 && report.readyCount == report.totalCount ->
              EmeraldPrimary.copy(alpha = 0.4f)
            else -> SlateBorder
          },
          MaterialTheme.shapes.medium,
        )
        .testTag("composite_index_section"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Storage,
          contentDescription = null,
          tint = CyanSecondary,
          modifier = Modifier.size(17.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "কম্পোজিট ইনডেক্স ও কোয়েরি অপ্টিমাইজেশন",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              report.summaryMessageBn
                ?: "হাই-ফ্রিকোয়েন্সি সিঙ্কে টাইমআউট রোধে সার্ভার-অর্ডার্ড ও বাউন্ডেড কোয়েরি সক্রিয়",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Surface(
          color = pillBg.copy(alpha = 0.7f),
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = pillText,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = pillColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      // Active Query Optimization chips row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.AutoAwesome,
          contentDescription = null,
          tint = EmeraldBright,
          modifier = Modifier.size(13.dp),
        )
        Text(
          text = "orderBy + limit(500) • MetadataChanges.EXCLUDE • অটো ফলব্যাক সক্রিয়",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
          color = EmeraldBright.copy(alpha = 0.9f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (report.results.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          for (item in report.results) {
            IndexCheckRow(
              item = item,
              onOpenConsoleUrl = { url ->
                try {
                  uriHandler.openUri(url)
                } catch (_: Exception) {}
              },
            )
          }
        }
      }

      OutlinedButton(
        onClick = onVerifyClick,
        enabled = !report.isVerifying && isOnline,
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("verify_composite_indexes_button"),
        contentPadding = PaddingValues(vertical = 8.dp),
      ) {
        if (report.isVerifying) {
          CircularProgressIndicator(
            modifier = Modifier.size(15.dp),
            color = CyanSecondary,
            strokeWidth = 2.dp,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("ইনডেক্স যাচাই হচ্ছে...", color = CyanSecondary, fontWeight = FontWeight.SemiBold)
        } else {
          Icon(
            Icons.Rounded.Storage,
            contentDescription = null,
            tint = CyanSecondary,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text =
              if (report.checkedAtEpochMs > 0L) "পুনরায় কম্পোজিট ইনডেক্স যাচাই"
              else "কম্পোজিট ইনডেক্স যাচাই",
            color = CyanSecondary,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

@Composable
private fun IndexCheckRow(
  item: IndexCheckResult,
  onOpenConsoleUrl: (String) -> Unit,
) {
  val (dotColor, statusText) =
    when (item.status) {
      IndexProbeStatus.READY ->
        EmeraldBright to "${item.latencyMs ?: 0} ms ✓"
      IndexProbeStatus.MISSING_INDEX ->
        AmberWarning to "Missing → ফলব্যাক"
      IndexProbeStatus.FALLBACK_LOCAL ->
        AmberWarning to "ফলব্যাক"
      IndexProbeStatus.CHECKING ->
        CyanSecondary to "..."
      IndexProbeStatus.ERROR ->
        CoralError to (item.errorCode ?: "ত্রুটি")
    }

  Surface(
    color = SlateCard.copy(alpha = 0.85f),
    shape = MaterialTheme.shapes.small,
    modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder.copy(alpha = 0.7f), MaterialTheme.shapes.small),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        Box(
          modifier = Modifier.size(7.dp).clip(CircleShape).background(dotColor),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "${item.spec.collectionName} (${item.spec.fieldsSpec})",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = item.spec.purposeBn,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Text(
          text = statusText,
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
          color = dotColor,
          maxLines = 1,
        )
      }
      if (!item.consoleIndexUrl.isNullOrBlank()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(6.dp))
              .clickable { onOpenConsoleUrl(item.consoleIndexUrl) }
              .padding(horizontal = 4.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            Icons.Rounded.OpenInNew,
            contentDescription = "Firebase Console-এ ইনডেক্স তৈরি করুন",
            tint = CyanSecondary,
            modifier = Modifier.size(13.dp),
          )
          Text(
            text = "Firebase Console-এ ১-ক্লিকে ইনডেক্স তৈরি করুন",
            style = MaterialTheme.typography.labelSmall,
            color = CyanSecondary,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }
  }
}
