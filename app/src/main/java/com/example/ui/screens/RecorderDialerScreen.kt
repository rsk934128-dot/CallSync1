package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CallRecording
import com.example.model.DevicePlatform
import com.example.model.RegisteredDevice
import com.example.model.UploadStatus
import com.example.model.UserConfig
import com.example.model.effectiveDisplayStatus
import com.example.recording.FlushProgress
import com.example.recording.LiveRecorderState
import com.example.shizuku.ShizukuUiState
import com.example.ui.DeviceFolderUiState
import com.example.ui.components.AdbCommandRunnerCard
import com.example.ui.components.AudioDiagnosticCard
import com.example.ui.components.CallDurationTrendCard
import com.example.ui.components.CloudStorageUsageCard
import com.example.ui.components.DeviceCallFolderCard
import com.example.ui.components.PermissionSetupGuideDialog
import com.example.ui.components.SmartRecordingRulesCard
import com.example.ui.components.SyncHealthStatusCard
import com.example.ui.security.AppLockSettingsCard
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
import kotlin.math.abs
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecorderDialerScreen(
  liveState: LiveRecorderState,
  userConfig: UserConfig?,
  recordings: List<CallRecording>,
  devices: List<RegisteredDevice> = emptyList(),
  currentDeviceId: String = "",
  currentUserEmail: String = "",
  currentAutoRecordEnabled: Boolean = true,
  permissionsGranted: Boolean,
  supportsCallScreeningRole: Boolean,
  hasCallScreeningRole: Boolean,
  isIgnoringBatteryOpt: Boolean,
  hasAccessibilityService: Boolean = false,
  shizukuState: ShizukuUiState = ShizukuUiState(),
  autoSpeakerDuringCall: Boolean,
  onRequestPermissions: () -> Unit,
  onRequestCallScreeningRole: () -> Unit,
  onOpenBatterySettings: () -> Unit,
  onOpenAccessibilitySettings: () -> Unit = {},
  onOpenAppInfoForRestrictedSettings: () -> Unit = {},
  onOpenAutoLaunchSettings: () -> Unit = {},
  onOpenShizukuApp: () -> Unit = {},
  onRequestShizukuPermission: () -> Unit = {},
  onProvisionViaShizuku: () -> Unit = {},
  onOpenDeveloperOptions: () -> Unit = {},
  deviceFolderState: DeviceFolderUiState = DeviceFolderUiState(),
  onPickDeviceCallFolder: () -> Unit = {},
  onSyncDeviceCallFolderNow: () -> Unit = {},
  onToggleAutoImportDeviceFolder: (Boolean) -> Unit = {},
  onToggleHideDeviceFolderNomedia: (Boolean) -> Unit = {},
  onToggleMoveAndHideDeviceFiles: (Boolean) -> Unit = {},
  onTogglePreferDeviceRecorder: (Boolean) -> Unit = {},
  onDisconnectDeviceCallFolder: () -> Unit = {},
  onToggleAutoRecord: (Boolean) -> Unit,
  onToggleAutoSpeaker: (Boolean) -> Unit,
  minRecordingDurationSeconds: Int = 0,
  onSelectMinRecordingDuration: (Int) -> Unit = {},
  skipSilentRecordings: Boolean = false,
  onToggleSkipSilentRecordings: (Boolean) -> Unit = {},
  callFilterConfig: com.example.model.CallRecordingFilterConfig = com.example.model.CallRecordingFilterConfig(),
  onSelectDirectionFilter: (com.example.model.CallDirectionFilter) -> Unit = {},
  onSelectContactFilterMode: (com.example.model.ContactFilterMode) -> Unit = {},
  onAddFilteredNumber: (String) -> Unit = {},
  onRemoveFilteredNumber: (String) -> Unit = {},
  onClearFilteredNumbers: () -> Unit = {},
  cloudStorageQuotaMb: Int = 500,
  onCycleCloudStorageQuotaMb: () -> Unit = {},
  queuedUploadCount: Int = 0,
  flushProgress: FlushProgress? = null,
  lastSyncError: String? = null,
  isOnline: Boolean = true,
  onRetryFailedUploads: () -> Unit = {},
  onRetryAllPending: () -> Unit = {},
  onOpenFailedRecordings: () -> Unit = {},
  onRenameDevice: (deviceId: String, newName: String) -> Unit = { _, _ -> },
  onRemoveDevice: (deviceId: String) -> Unit = {},
  onToggleDeviceAutoRecord: (deviceId: String, enabled: Boolean) -> Unit = { _, _ -> },
  onTriggerRemoteDeviceSync: (deviceId: String) -> Unit = {},
  onTriggerAllDevicesSync: () -> Unit = {},
  onOpenDeviceRecordings: (deviceId: String) -> Unit = {},
  onStartRecording: (phoneNumber: String, contactName: String) -> Unit,
  onStopRecording: () -> Unit,
  onDialCall: (phoneNumber: String, contactName: String) -> Unit,
  onOpenWebhookTab: () -> Unit,
  onRequestUninstall: () -> Unit = {},
  appLockEnabled: Boolean = false,
  appLockBiometricEnabled: Boolean = true,
  onToggleAppLock: (Boolean) -> Unit = {},
  onToggleAppLockBiometric: (Boolean) -> Unit = {},
  onChangeAppLockPin: () -> Unit = {},
  onLockAppNow: () -> Unit = {},
) {
  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current
  var phoneNumber by remember { mutableStateOf("") }
  var contactName by remember { mutableStateOf("") }
  var renamingDevice by remember { mutableStateOf<RegisteredDevice?>(null) }
  var showAccessibilityDialog by remember { mutableStateOf(false) }
  var copiedWebLink by remember { mutableStateOf(false) }

  val totalCount = recordings.size
  val uploadedCount =
    remember(recordings) {
      recordings.count { it.effectiveDisplayStatus() == UploadStatus.UPLOADED }
    }
  val pendingCount =
    remember(recordings) {
      recordings.count {
        val st = it.effectiveDisplayStatus()
        st == UploadStatus.PENDING || st == UploadStatus.FAILED
      }
    }
  val webhookConfigured = !userConfig?.webhookUrl.isNullOrBlank()

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // 1. Studio Hero Status Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Box(modifier = Modifier.fillMaxWidth().height(152.dp)) {
          Image(
            painter = painterResource(id = R.drawable.img_hero_banner),
            contentDescription = "অ্যাকুস্টিক কল স্টুডিও ব্যানার",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
          )
          Box(
            modifier =
              Modifier.fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    colors = listOf(MidnightNavy.copy(alpha = 0.25f), MidnightNavy.copy(alpha = 0.92f))
                  )
                )
          )
          Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                color = if (webhookConfigured) EmeraldContainer else AmberContainer,
                shape = RoundedCornerShape(50),
                onClick = onOpenWebhookTab,
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector =
                      if (webhookConfigured) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (webhookConfigured) EmeraldBright else AmberWarning,
                  )
                  Text(
                    text =
                      if (webhookConfigured) "ওয়েবসাইট ওয়েবহুক সক্রিয়"
                      else "ওয়েবসাইট URL সেট করুন",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (webhookConfigured) EmeraldBright else AmberWarning,
                  )
                }
              }

              Surface(
                color = SlateElevated.copy(alpha = 0.85f),
                shape = RoundedCornerShape(50),
              ) {
                Text(
                  text = if (liveState.activeRecording) "LIVE REC" else "READY",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (liveState.activeRecording) CoralError else EmeraldBright,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              MiniStatBadge(
                label = "মোট কল",
                value = totalCount.toString(),
                accent = CyanSecondary,
                modifier = Modifier.weight(1f),
              )
              MiniStatBadge(
                label = "ওয়েবসাইটে গেছে",
                value = uploadedCount.toString(),
                accent = EmeraldBright,
                modifier = Modifier.weight(1f),
              )
              MiniStatBadge(
                label = "অপেক্ষমাণ",
                value = pendingCount.toString(),
                accent = AmberWarning,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }

    // 1.2 Live Sync Status Indicator & Manual Retry (Firestore + Website)
    item(key = "dashboard_sync_health_status") {
      SyncHealthStatusCard(
        recordings = recordings,
        webhookConfigured = webhookConfigured,
        queuedCount = queuedUploadCount,
        flushProgress = flushProgress,
        lastSyncError = lastSyncError,
        isOnline = isOnline,
        onRetryFailed = onRetryFailedUploads,
        onRetryAllPending = onRetryAllPending,
        onViewFailed = onOpenFailedRecordings,
        onOpenWebhookSetup = onOpenWebhookTab,
      )
    }

    // 1.5 Cross-Device Cloud Storage Usage Meter
    item(key = "cloud_storage_usage_meter") {
      CloudStorageUsageCard(
        recordings = recordings,
        devices = devices,
        currentDeviceId = currentDeviceId,
        quotaMb = cloudStorageQuotaMb,
        onCycleQuotaMb = onCycleCloudStorageQuotaMb,
        onDeviceClick = onOpenDeviceRecordings,
      )
    }

    // 1.6 7-Day Call Duration Trend Chart across Synced Devices
    item(key = "call_duration_trend_chart") {
      CallDurationTrendCard(
        recordings = recordings,
        devices = devices,
      )
    }

    // 2. Smart Sequential Permission Checklist & One-Tap Setup Banner
    val totalPermissionSteps = if (supportsCallScreeningRole) 4 else 3
    val grantedPermissionSteps =
      listOfNotNull(
        permissionsGranted,
        hasAccessibilityService,
        isIgnoringBatteryOpt,
        if (supportsCallScreeningRole) hasCallScreeningRole else null,
      ).count { it }
    val allEssentialPermissionsGranted = grantedPermissionSteps == totalPermissionSteps

    if (!allEssentialPermissionsGranted) {
      item {
        val nextStepLabel =
          when {
            !permissionsGranted -> "১. মাইক্রোফোন ও কল অনুমতি দিন"
            supportsCallScreeningRole && !hasCallScreeningRole -> "২. Caller ID রোল যুক্ত করুন"
            !hasAccessibilityService -> "৩. Accessibility ও Restricted আনলক করুন"
            else -> "৪. ব্যাকগ্রাউন্ড ব্যাটারি অনুমতি দিন"
          }
        val onNextStepAction: () -> Unit = {
          when {
            !permissionsGranted -> onRequestPermissions()
            supportsCallScreeningRole && !hasCallScreeningRole -> onRequestCallScreeningRole()
            !hasAccessibilityService -> showAccessibilityDialog = true
            else -> onOpenBatterySettings()
          }
        }

        Card(
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, AmberWarning.copy(alpha = 0.55f), MaterialTheme.shapes.medium),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = AmberContainer.copy(alpha = 0.42f)),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = AmberWarning,
                modifier = Modifier.size(26.dp),
              )
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "অ্যাপ পারমিশন সেটআপ ($grantedPermissionSteps/$totalPermissionSteps সম্পন্ন)",
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text =
                    "অটো-রেকর্ডিং, স্পষ্ট ভয়েস এবং স্ক্রিন বন্ধ অবস্থায় কাজ করার জন্য নিচের ধাপগুলো চালু করুন।",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              PermissionStatusPill(
                label = "মাইক ও কল",
                granted = permissionsGranted,
                modifier = Modifier.weight(1f),
              )
              PermissionStatusPill(
                label = "Accessibility",
                granted = hasAccessibilityService,
                modifier = Modifier.weight(1f),
              )
              PermissionStatusPill(
                label = "ব্যাটারি",
                granted = isIgnoringBatteryOpt,
                modifier = Modifier.weight(1f),
              )
            }

            Button(
              onClick = onNextStepAction,
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag(if (!permissionsGranted) "grant_permissions_button" else "next_permission_action_button"),
              shape = RoundedCornerShape(12.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = EmeraldPrimary,
                  contentColor = MidnightNavy,
                ),
            ) {
              Text(text = nextStepLabel, fontWeight = FontWeight.Bold)
            }

            if (shizukuState.isBinderAlive) {
              FilledTonalButton(
                onClick = {
                  if (shizukuState.isReadyToProvision) onProvisionViaShizuku()
                  else onRequestShizukuPermission()
                },
                enabled = !shizukuState.isProvisioning,
                modifier =
                  Modifier.fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("banner_shizuku_action_button"),
                shape = RoundedCornerShape(12.dp),
              ) {
                Text(
                  text =
                    when {
                      shizukuState.isProvisioning -> "Shizuku দিয়ে চালু হচ্ছে..."
                      shizukuState.isReadyToProvision ->
                        "Shizuku দিয়ে সব পারমিশন ১-ক্লিকে চালু করুন"
                      else -> "Shizuku অনুমতি দিন (অটো-সেটআপ)"
                    },
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }

            if (!hasAccessibilityService && !shizukuState.lastDiagnosticMessage.isNullOrBlank()) {
              Surface(
                color = MidnightNavy.copy(alpha = 0.72f),
                shape = RoundedCornerShape(10.dp),
                modifier =
                  Modifier.fillMaxWidth()
                    .border(1.dp, AmberWarning.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
              ) {
                Text(
                  text = shizukuState.lastDiagnosticMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = AmberWarning,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }
          }
        }
      }
    }

    // 3. Live Acoustic Recorder Console
    item {
      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(
              width = 1.dp,
              color = if (liveState.activeRecording) CoralError.copy(alpha = 0.7f) else SlateBorder,
              shape = MaterialTheme.shapes.large,
            ),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = if (liveState.activeRecording) CoralError else EmeraldBright,
              )
              Text(
                text =
                  if (liveState.activeRecording) "অডিও রেকর্ডিং চলছে" else "লাইভ কল রেকর্ডার",
                style = MaterialTheme.typography.titleLarge,
              )
            }
            Text(
              text = formatDurationMmSs(liveState.elapsedSeconds),
              style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
              color = if (liveState.activeRecording) CoralError else EmeraldBright,
            )
          }

          LiveWaveformVisualizer(
            isRecording = liveState.activeRecording,
            amplitude = liveState.amplitude,
            modifier = Modifier.fillMaxWidth().height(56.dp),
          )

          AnimatedVisibility(visible = liveState.activeRecording) {
            Surface(
              color = CoralContainer.copy(alpha = 0.65f),
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text =
                  "রেকর্ড হচ্ছে: ${liveState.contactName.ifBlank { liveState.phoneNumber }} (${liveState.callDirection.labelBn})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
              )
            }
          }

          Button(
            onClick = {
              if (!permissionsGranted) {
                onRequestPermissions()
              } else if (liveState.activeRecording) {
                onStopRecording()
              } else {
                onStartRecording(phoneNumber, contactName)
              }
            },
            modifier =
              Modifier.fillMaxWidth()
                .height(54.dp)
                .minimumInteractiveComponentSize()
                .testTag("record_toggle_button"),
            shape = RoundedCornerShape(16.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (liveState.activeRecording) CoralError else EmeraldPrimary,
                contentColor = if (liveState.activeRecording) Color.White else MidnightNavy,
              ),
          ) {
            Icon(
              imageVector = if (liveState.activeRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
              contentDescription = null,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                if (liveState.activeRecording) "রেকর্ডিং থামান ও সেভ করুন"
                else "তাৎক্ষণিক রেকর্ডিং শুরু করুন",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }

    // 4. Smart Dialer & Auto-Record Trigger Card
    item {
      Card(
        modifier =
          Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "কল ডায়ালার ও অটো-রেকর্ড",
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = "কল দিলে স্বয়ংক্রিয়ভাবে রেকর্ড হয়ে ওয়েবসাইটে যাবে",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = currentAutoRecordEnabled,
              onCheckedChange = onToggleAutoRecord,
              modifier = Modifier.testTag("auto_record_switch"),
              colors =
                SwitchDefaults.colors(
                  checkedThumbColor = MidnightNavy,
                  checkedTrackColor = EmeraldPrimary,
                ),
            )
          }

          OutlinedTextField(
            value = phoneNumber,
            onValueChange = { phoneNumber = it },
            label = { Text("ফোন নম্বর") },
            placeholder = { Text("+88017XXXXXXXX") },
            leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = MonoFontFamily),
            modifier = Modifier.fillMaxWidth().testTag("dialer_phone_input"),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )

          OutlinedTextField(
            value = contactName,
            onValueChange = { contactName = it },
            label = { Text("কলারের নাম বা লেবেল (ঐচ্ছিক)") },
            placeholder = { Text("যেমন: ক্লায়েন্ট অর্ডার কল") },
            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("dialer_contact_input"),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = {
                if (!permissionsGranted) {
                  onRequestPermissions()
                } else {
                  onDialCall(phoneNumber, contactName)
                }
              },
              modifier =
                Modifier.weight(1f)
                  .height(52.dp)
                  .minimumInteractiveComponentSize()
                  .testTag("dial_call_button"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(Icons.Rounded.Call, contentDescription = null, tint = EmeraldBright)
              Spacer(modifier = Modifier.width(8.dp))
              Text("কল দিন", color = EmeraldBright, fontWeight = FontWeight.SemiBold)
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector =
                if (userConfig?.autoUploadToWebsite == true) Icons.Rounded.CheckCircle
                else Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = CyanSecondary,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text =
                if (userConfig?.autoUploadToWebsite == true && webhookConfigured) {
                  "কল শেষ হওয়ার সাথে সাথেই ওয়েবসাইটে অটো-আপলোড হবে"
                } else {
                  "ওয়েবসাইট অটো-আপলোড চালু করতে 'ওয়েবসাইট সেটআপ' ট্যাব দেখুন"
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // 5. Default Calling App Integration & Background Reliability Card
    item {
      Card(
        modifier =
          Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "ডিফল্ট কলিং অ্যাপ থেকে অটো-রেকর্ড",
                style = MaterialTheme.typography.titleMedium,
              )
              Text(
                text = "ফোনের নিজস্ব কল অ্যাপ থেকে কল করলেও বা কল এলেও রেকর্ড হবে",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Surface(
              color = if (liveState.monitorActive) EmeraldContainer else AmberContainer,
              shape = RoundedCornerShape(50),
            ) {
              Text(
                text = if (liveState.monitorActive) "মনিটর চালু" else "বন্ধ",
                style = MaterialTheme.typography.labelSmall,
                color = if (liveState.monitorActive) EmeraldBright else AmberWarning,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }

          DefaultDialerSetupRow(
            title = "Shizuku (অটো পারমিশন ও Restricted আনলক)",
            subtitle =
              when {
                shizukuState.isReadyToProvision -> {
                  val mode = if (shizukuState.isRootMode) "Root" else "ADB"
                  "সংযুক্ত আছে ($mode) — ১-ক্লিকে Restricted Settings, Accessibility ও সব পারমিশন চালু করুন"
                }
                shizukuState.isBinderAlive ->
                  "Shizuku সার্ভিস চালু আছে — অটো-সেটআপের জন্য অনুমতি দিন"
                shizukuState.isAppInstalled ->
                  "Shizuku অ্যাপ ইনস্টল আছে — অ্যাপ খুলে সার্ভিস Start করুন"
                else ->
                  "সেটিংস ছাড়াই Android 13–15 Restricted ও Accessibility চালু করতে Shizuku ব্যবহার করুন"
              },
            done = shizukuState.isReadyToProvision && allEssentialPermissionsGranted,
            actionLabel =
              when {
                shizukuState.isReadyToProvision ->
                  if (shizukuState.isProvisioning) "চালু হচ্ছে..." else "সব চালু করুন"
                shizukuState.isBinderAlive -> "অনুমতি দিন"
                else -> "Shizuku খুলুন"
              },
            onAction = {
              when {
                shizukuState.isReadyToProvision -> onProvisionViaShizuku()
                shizukuState.isBinderAlive -> onRequestShizukuPermission()
                else -> onOpenShizukuApp()
              }
            },
            testTag = "shizuku_action_button",
          )

          AdbCommandRunnerCard(
            shizukuState = shizukuState,
            onRunCommands = onProvisionViaShizuku,
            onRequestShizukuPermission = onRequestShizukuPermission,
            onOpenShizukuApp = onOpenShizukuApp,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
          )

          AudioDiagnosticCard(
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onOpenAutoLaunchSettings = onOpenAutoLaunchSettings,
          )

          DefaultDialerSetupRow(
            title = "অটো-রেকর্ড ও স্পষ্ট কল ভয়েস (Accessibility)",
            subtitle =
              if (hasAccessibilityService)
                "সক্রিয় আছে — নোটিফিকেশন ট্যাপ ছাড়াই কল অটো-রেকর্ড ও ভয়েস স্পষ্ট শোনা যাবে"
              else
                "নোটিফিকেশন ছাড়াই ব্যাকগ্রাউন্ড অটো-রেকর্ড এবং কলের অপর পাশের কথা শুনতে একবার চালু করুন",
            done = hasAccessibilityService,
            actionLabel = "সেটআপ গাইড",
            onAction = { showAccessibilityDialog = true },
            testTag = "enable_accessibility_button",
          )

          DefaultDialerSetupRow(
            title = "Restricted Settings ও Auto-Launch (Tecno/OPPO/MI)",
            subtitle =
              if (hasAccessibilityService)
                "Accessibility সুইচ বন্ধ বা কল মিস হলে এখান থেকে App Info ও Auto-launch খুলুন"
              else
                "Accessibility বাটন ধূসর/বন্ধ দেখালে: App Info → ⋮ মেনু → Allow restricted settings দিন",
            done = false,
            actionLabel = "খুলুন",
            onAction = { showAccessibilityDialog = true },
            testTag = "open_restricted_autolaunch_guide_button",
          )

          if (supportsCallScreeningRole) {
            DefaultDialerSetupRow(
              title = "ডিফল্ট কলার নম্বর শনাক্তকরণ",
              subtitle =
                if (hasCallScreeningRole) "কলিং অ্যাপ থেকে ডায়াল করা নম্বর ও ধরন অটো শনাক্ত হচ্ছে"
                else "ডিফল্ট কল অ্যাপের নম্বর পেতে CallSync-কে Caller ID রোল দিন",
              done = hasCallScreeningRole,
              actionLabel = "যুক্ত করুন",
              onAction = onRequestCallScreeningRole,
              testTag = "request_call_screening_button",
            )
          }

          DefaultDialerSetupRow(
            title = "ব্যাকগ্রাউন্ড ব্যাটারি অনুমতি",
            subtitle =
              if (isIgnoringBatteryOpt) "অ্যাপ ব্যাকগ্রাউন্ডে কল শোনার জন্য প্রস্তুত"
              else "অন্য অ্যাপে কল করলে রেকর্ডিং চালু রাখতে CallSync-এ Unrestricted/No restrictions দিন",
            done = isIgnoringBatteryOpt,
            actionLabel = "সেটিংস",
            onAction = onOpenBatterySettings,
            testTag = "battery_optimization_button",
          )

          Surface(
            color = MidnightNavy.copy(alpha = 0.65f),
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, SlateBorder.copy(alpha = 0.7f), MaterialTheme.shapes.medium),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Phone,
                contentDescription = null,
                tint = if (autoSpeakerDuringCall) EmeraldBright else CyanSecondary,
                modifier = Modifier.size(22.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "কল স্পিকার অ্যাসিস্ট (স্পষ্ট ভয়েস)",
                  style = MaterialTheme.typography.labelLarge,
                )
                Text(
                  text =
                    "Android 10+ ফোনে কল চলাকালে অপর পাশের ভয়েস লাউডস্পিকার ও Voice AGC দিয়ে স্পষ্ট রেকর্ড করে।",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = autoSpeakerDuringCall,
                onCheckedChange = onToggleAutoSpeaker,
                modifier = Modifier.testTag("auto_speaker_switch"),
                colors =
                  SwitchDefaults.colors(
                    checkedThumbColor = MidnightNavy,
                    checkedTrackColor = EmeraldPrimary,
                  ),
              )
            }
          }

          Surface(
            color = EmeraldContainer.copy(alpha = 0.25f),
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, EmeraldBright.copy(alpha = 0.35f), MaterialTheme.shapes.medium),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = EmeraldBright,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text =
                  "গোপন ফোন মেমোরি ভল্ট (.nomedia): রেকর্ডিংগুলো ফোনের প্রাইভেট মেমোরিতে লুকানো থাকে—গ্যালারি বা মিউজিক অ্যাপে দেখা যাবে না, কিন্তু CallSync অ্যাপ ও ওয়েবসাইট থেকে শোনা যাবে।",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }

    // 5b. Built-in Device Call Recorder Folder Sync & Hide Card
    item {
      DeviceCallFolderCard(
        state = deviceFolderState,
        onPickFolder = onPickDeviceCallFolder,
        onSyncNow = onSyncDeviceCallFolderNow,
        onToggleAutoImport = onToggleAutoImportDeviceFolder,
        onToggleHideFolderNomedia = onToggleHideDeviceFolderNomedia,
        onToggleMoveAndHideOriginal = onToggleMoveAndHideDeviceFiles,
        onTogglePreferSystemRecorder = onTogglePreferDeviceRecorder,
        onDisconnectFolder = onDisconnectDeviceCallFolder,
        onOpenAutoLaunchSettings = onOpenAutoLaunchSettings,
      )
    }

    // 5c. Smart Recording Rules (Minimum Call Duration)
    item {
      SmartRecordingRulesCard(
        minDurationSeconds = minRecordingDurationSeconds,
        onSelectMinDuration = onSelectMinRecordingDuration,
        skipSilentRecordings = skipSilentRecordings,
        onToggleSkipSilentRecordings = onToggleSkipSilentRecordings,
        callFilterConfig = callFilterConfig,
        onSelectDirectionFilter = onSelectDirectionFilter,
        onSelectContactFilterMode = onSelectContactFilterMode,
        onAddFilteredNumber = onAddFilteredNumber,
        onRemoveFilteredNumber = onRemoveFilteredNumber,
        onClearFilteredNumbers = onClearFilteredNumbers,
      )
    }

    // 6. App Lock & Privacy Card
    item {
      AppLockSettingsCard(
        appLockEnabled = appLockEnabled,
        biometricEnabled = appLockBiometricEnabled,
        onToggleAppLock = onToggleAppLock,
        onToggleBiometric = onToggleAppLockBiometric,
        onOpenChangePinDialog = onChangeAppLockPin,
        onLockNow = onLockAppNow,
      )
    }

    // 7. Multi-Device Support Card
    item {
      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, SlateBorder, MaterialTheme.shapes.large)
            .testTag("multi_device_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Devices,
                contentDescription = null,
                tint = CyanSecondary,
              )
              Column {
                Text(
                  text = "মাল্টিপল ডিভাইস সাপোর্ট",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "একই Google অ্যাকাউন্ট দিয়ে একাধিক ফোন ও ওয়েব ভল্ট সিঙ্ক করুন",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Surface(color = CyanContainer, shape = RoundedCornerShape(50)) {
              Text(
                text = "${devices.size.coerceAtLeast(1)}টি ডিভাইস",
                style = MaterialTheme.typography.labelSmall,
                color = CyanSecondary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }

          if (devices.any { !it.deviceId.equals(currentDeviceId, ignoreCase = false) && DevicePlatform.safeValueOf(it.platform) == DevicePlatform.ANDROID }) {
            FilledTonalButton(
              onClick = onTriggerAllDevicesSync,
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("sync_all_devices_button"),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Sync,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "সব কানেক্টেড ফোনে সিঙ্ক সিগন্যাল পাঠান",
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }

          if (devices.isEmpty()) {
            Text(
              text = "বর্তমান ডিভাইসটি ক্লাউডে নিবন্ধন হচ্ছে...",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            val nowMs = System.currentTimeMillis()
            devices.forEach { device ->
              val isThisDevice = device.deviceId == currentDeviceId
              val platform = DevicePlatform.safeValueOf(device.platform)
              val isAndroid = platform == DevicePlatform.ANDROID
              val recCount =
                remember(recordings, device.deviceId) {
                  recordings.count { it.deviceId == device.deviceId }
                }
              val lastSeenMs = device.lastSeenAt?.toDate()?.time ?: device.updatedAt?.toDate()?.time ?: 0L
              val ageMs = if (lastSeenMs > 0L) (nowMs - lastSeenMs).coerceAtLeast(0L) else Long.MAX_VALUE
              val (presenceLabel, presenceColor, presenceBg) =
                when {
                  isThisDevice || (device.active && ageMs <= 6 * 60_000L) ->
                    Triple("অনলাইন ✓", EmeraldBright, EmeraldContainer)
                  ageMs <= 24 * 60 * 60_000L ->
                    Triple("সক্রিয়", CyanSecondary, CyanContainer)
                  else ->
                    Triple("অফলাইন", MaterialTheme.colorScheme.onSurfaceVariant, SlateElevated)
                }
              val lastSeenLabel =
                remember(device.lastSeenAt, device.updatedAt) {
                  val dt = device.lastSeenAt?.toDate() ?: device.updatedAt?.toDate() ?: Date()
                  SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(dt)
                }

              Surface(
                color =
                  if (isThisDevice) EmeraldContainer.copy(alpha = 0.28f)
                  else MidnightNavy.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.medium,
                modifier =
                  Modifier.fillMaxWidth()
                    .border(
                      1.dp,
                      if (isThisDevice) EmeraldBright.copy(alpha = 0.55f) else SlateBorder.copy(alpha = 0.7f),
                      MaterialTheme.shapes.medium,
                    )
                    .testTag("device_item_${device.deviceId}"),
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Icon(
                      imageVector =
                        if (platform == DevicePlatform.WEB) Icons.Rounded.LaptopMac
                        else Icons.Rounded.Smartphone,
                      contentDescription = platform.labelBn,
                      tint = if (isThisDevice) EmeraldBright else CyanSecondary,
                      modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                      FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        Text(
                          text = device.deviceName.ifBlank { device.deviceModel },
                          style = MaterialTheme.typography.labelLarge,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        if (isThisDevice) {
                          Surface(color = EmeraldContainer, shape = RoundedCornerShape(50)) {
                            Text(
                              text = "এই ডিভাইস",
                              style = MaterialTheme.typography.labelSmall,
                              color = EmeraldBright,
                              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                          }
                        }
                        Surface(color = presenceBg, shape = RoundedCornerShape(50)) {
                          Text(
                            text = presenceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = presenceColor,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                          )
                        }
                      }
                      Text(
                        text = "${device.deviceModel} • ${device.osVersion}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text =
                          if (isAndroid) {
                            "শেষ সক্রিয়: $lastSeenLabel • ${recCount}টি কল"
                          } else {
                            "শেষ সক্রিয়: $lastSeenLabel • ${platform.labelBn}"
                          },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    IconButton(
                      onClick = { renamingDevice = device },
                      modifier =
                        Modifier.minimumInteractiveComponentSize()
                          .testTag("rename_device_${device.deviceId}"),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "ডিভাইসের নাম পরিবর্তন",
                        tint = CyanSecondary,
                      )
                    }
                    if (!isThisDevice) {
                      IconButton(
                        onClick = { onRemoveDevice(device.deviceId) },
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("remove_device_${device.deviceId}"),
                      ) {
                        Icon(
                          imageVector = Icons.Rounded.DeleteOutline,
                          contentDescription = "ডিভাইস সরান",
                          tint = CoralError,
                        )
                      }
                    }
                  }

                  if (isAndroid) {
                    val effectiveFolder =
                      if (isThisDevice && deviceFolderState.folderLabel.isNotBlank()) {
                        deviceFolderState.folderLabel
                      } else {
                        device.folderLabel
                      }
                    val effectivePending =
                      if (isThisDevice) {
                        deviceFolderState.pendingBackupCount.toLong()
                      } else {
                        device.pendingBackupCount
                      }

                    if (effectiveFolder.isNotBlank() || effectivePending > 0L) {
                      FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        if (effectiveFolder.isNotBlank()) {
                          Surface(color = CyanContainer.copy(alpha = 0.75f), shape = RoundedCornerShape(50)) {
                            Row(
                              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                              verticalAlignment = Alignment.CenterVertically,
                              horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                              Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = CyanSecondary,
                                modifier = Modifier.size(13.dp),
                              )
                              Text(
                                text = effectiveFolder,
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                              )
                            }
                          }
                        }
                        if (effectivePending > 0L) {
                          Surface(color = AmberContainer, shape = RoundedCornerShape(50)) {
                            Text(
                              text = "⏳ ${effectivePending}টি অফলাইন ব্যাকআপ বাকি",
                              style = MaterialTheme.typography.labelSmall,
                              color = AmberWarning,
                              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                          }
                        }
                      }
                    }

                    if (device.remoteSyncStatus.isNotBlank()) {
                      Text(
                        text = "সিঙ্ক: ${device.remoteSyncStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }

                    FlowRow(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      FilledTonalButton(
                        onClick = { onOpenDeviceRecordings(device.deviceId) },
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("view_device_calls_${device.deviceId}"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                      ) {
                        Text("কল দেখুন ($recCount)")
                      }
                      if (isAndroid && (!isThisDevice || effectiveFolder.isNotBlank())) {
                        FilledTonalButton(
                          onClick = { onTriggerRemoteDeviceSync(device.deviceId) },
                          modifier =
                            Modifier.minimumInteractiveComponentSize()
                              .testTag("sync_device_${device.deviceId}"),
                          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                          Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                          )
                          Spacer(modifier = Modifier.width(5.dp))
                          Text(if (isThisDevice) "সিঙ্ক করুন" else "রিমোট সিঙ্ক")
                        }
                      }
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        Text(
                          text = "অটো-রেকর্ড",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Switch(
                          checked = device.autoRecordEnabled,
                          onCheckedChange = { enabled ->
                            onToggleDeviceAutoRecord(device.deviceId, enabled)
                          },
                          modifier = Modifier.testTag("device_auto_record_${device.deviceId}"),
                          colors =
                            SwitchDefaults.colors(
                              checkedThumbColor = MidnightNavy,
                              checkedTrackColor = EmeraldPrimary,
                            ),
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          Surface(
            color = CyanContainer.copy(alpha = 0.25f),
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, CyanSecondary.copy(alpha = 0.35f), MaterialTheme.shapes.medium),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text =
                  if (currentUserEmail.isNotBlank())
                    "নতুন ফোন বা ব্রাউজার যুক্ত করতে একই অ্যাকাউন্ট ($currentUserEmail) দিয়ে সাইন ইন করুন।"
                  else
                    "নতুন ফোন বা ওয়েব ব্রাউজারে একই Google অ্যাকাউন্ট দিয়ে সাইন ইন করলেই সব ডিভাইস যুক্ত হয়ে যাবে।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedButton(
                onClick = {
                  clipboardManager.setText(AnnotatedString("https://callsync-ten.vercel.app/"))
                  copiedWebLink = true
                  Toast.makeText(
                    context,
                    "ওয়েব ভল্ট লিংক কপি হয়েছে ✓",
                    Toast.LENGTH_SHORT,
                  ).show()
                },
                modifier =
                  Modifier.fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("copy_web_vault_link_button"),
                shape = RoundedCornerShape(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.ContentCopy,
                  contentDescription = null,
                  tint = CyanSecondary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text =
                    if (copiedWebLink) "ওয়েব ভল্ট লিংক কপি হয়েছে ✓"
                    else "ওয়েব ভল্ট লিংক কপি করুন (callsync-ten.vercel.app)",
                  color = CyanSecondary,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }
          }

          OutlinedButton(
            onClick = onRequestUninstall,
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("uninstall_app_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = null,
              tint = CoralError,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("মোবাইল থেকে অ্যাপ আন-ইনস্টল করুন", color = CoralError, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }

  renamingDevice?.let { target ->
    var nameDraft by remember(target.deviceId) { mutableStateOf(target.deviceName) }
    AlertDialog(
      onDismissRequest = { renamingDevice = null },
      title = { Text("ডিভাইসের নাম পরিবর্তন") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "মাল্টি-ডিভাইস ভল্টে চেনার জন্য একটি সহজ নাম দিন (যেমন: অফিস ফোন, ব্যক্তিগত ফোন)।",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = nameDraft,
            onValueChange = { if (it.length <= 80) nameDraft = it },
            label = { Text("ডিভাইসের নাম") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("device_name_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (nameDraft.isNotBlank()) {
              onRenameDevice(target.deviceId, nameDraft)
              renamingDevice = null
            }
          },
          enabled = nameDraft.isNotBlank(),
        ) {
          Text("সংরক্ষণ")
        }
      },
      dismissButton = {
        TextButton(onClick = { renamingDevice = null }) { Text("বাতিল") }
      },
    )
  }

  if (showAccessibilityDialog) {
    PermissionSetupGuideDialog(
      hasAccessibilityService = hasAccessibilityService,
      isIgnoringBatteryOpt = isIgnoringBatteryOpt,
      shizukuState = shizukuState,
      onOpenShizukuApp = onOpenShizukuApp,
      onRequestShizukuPermission = onRequestShizukuPermission,
      onProvisionViaShizuku = onProvisionViaShizuku,
      onOpenDeveloperOptions = onOpenDeveloperOptions,
      onOpenAppInfoForRestrictedSettings = onOpenAppInfoForRestrictedSettings,
      onOpenAccessibilitySettings = onOpenAccessibilitySettings,
      onOpenAutoLaunchSettings = onOpenAutoLaunchSettings,
      onOpenBatterySettings = onOpenBatterySettings,
      onDismiss = { showAccessibilityDialog = false },
    )
  }
}

@Composable
private fun DefaultDialerSetupRow(
  title: String,
  subtitle: String,
  done: Boolean,
  actionLabel: String,
  onAction: () -> Unit,
  testTag: String,
) {
  Surface(
    color = MidnightNavy.copy(alpha = 0.65f),
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder.copy(alpha = 0.7f), MaterialTheme.shapes.medium),
  ) {
    Row(
      modifier = Modifier.padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
        contentDescription = null,
        tint = if (done) EmeraldBright else AmberWarning,
        modifier = Modifier.size(22.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(text = title, style = MaterialTheme.typography.labelLarge)
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (!done) {
        FilledTonalButton(
          onClick = onAction,
          modifier = Modifier.minimumInteractiveComponentSize().testTag(testTag),
        ) {
          Text(actionLabel)
        }
      }
    }
  }
}

@Composable
private fun MiniStatBadge(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = SlateCard.copy(alpha = 0.85f),
    shape = MaterialTheme.shapes.small,
    modifier = modifier.border(1.dp, SlateBorder.copy(alpha = 0.7f), MaterialTheme.shapes.small),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.Start,
    ) {
      Text(
        text = value,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = MonoFontFamily),
        color = accent,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun LiveWaveformVisualizer(
  isRecording: Boolean,
  amplitude: Float,
  modifier: Modifier = Modifier,
) {
  val animatedAmp by
    animateFloatAsState(
      targetValue = if (isRecording) amplitude else 0.12f,
      animationSpec = spring(stiffness = 300f),
      label = "wave_amp",
    )

  Surface(
    color = MidnightNavy.copy(alpha = 0.7f),
    shape = MaterialTheme.shapes.medium,
    modifier = modifier.border(1.dp, SlateBorder.copy(alpha = 0.5f), MaterialTheme.shapes.medium),
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp)) {
      val barCount = 28
      val totalWidth = size.width
      val slotWidth = totalWidth / barCount
      val barWidth = slotWidth * 0.55f
      val centerY = size.height / 2f

      for (i in 0 until barCount) {
        val waveShape = abs(sin((i * 0.45f) + (animatedAmp * 12f)))
        val heightFactor =
          if (isRecording) (0.2f + (animatedAmp * 0.8f * waveShape)).coerceIn(0.15f, 1f)
          else (0.16f + 0.14f * abs(sin(i * 0.5f)))
        val barHeight = size.height * heightFactor
        val x = i * slotWidth + (slotWidth - barWidth) / 2f
        val top = centerY - barHeight / 2f

        drawRoundRect(
          color = if (isRecording) EmeraldBright else SlateBorder,
          topLeft = Offset(x, top),
          size = Size(barWidth, barHeight),
          cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
        )
      }
    }
  }
}

fun formatDurationMmSs(totalSeconds: Long): String {
  val mins = totalSeconds / 60
  val secs = totalSeconds % 60
  return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Composable
private fun PermissionStatusPill(
  label: String,
  granted: Boolean,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = if (granted) EmeraldContainer.copy(alpha = 0.7f) else MidnightNavy.copy(alpha = 0.6f),
    shape = RoundedCornerShape(10.dp),
    modifier =
      modifier.border(
        width = 1.dp,
        color = if (granted) EmeraldBright.copy(alpha = 0.5f) else SlateBorder,
        shape = RoundedCornerShape(10.dp),
      ),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
        contentDescription = null,
        tint = if (granted) EmeraldBright else AmberWarning,
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (granted) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
