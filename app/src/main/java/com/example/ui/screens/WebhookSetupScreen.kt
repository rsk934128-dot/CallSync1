package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.FirestoreDiagnosticsState
import com.example.data.GitHubUpdateUiState
import com.example.model.AudioQuality
import com.example.model.CallRecording
import com.example.model.RegisteredDevice
import com.example.model.UserConfig
import com.example.model.WebhookLog
import com.example.recording.FlushProgress
import com.example.recording.StorageCleanupSummary
import com.example.ui.UiState
import com.example.model.BackupScheduleConfig
import com.example.model.BackupWorkStatus
import com.example.ui.components.AudioDiagnosticCard
import com.example.ui.components.FirestoreQuotaDiagnosticsCard
import com.example.ui.components.StorageCleanupControlCard
import com.example.ui.components.SyncHealthDashboardCard
import com.example.ui.security.AppLockSettingsCard
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanSecondary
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
fun WebhookSetupScreen(
  userConfig: UserConfig?,
  uploadLogsState: UiState<List<WebhookLog>>,
  isTestingWebhook: Boolean,
  lastTestResult: String?,
  onSaveSettings: (
    webhookUrl: String,
    authToken: String,
    autoRecordCalls: Boolean,
    autoUploadToWebsite: Boolean,
    audioQuality: AudioQuality,
  ) -> Unit,
  onTestConnection: (webhookUrl: String, authToken: String) -> Unit,
  onRequestUninstall: () -> Unit = {},
  appLockEnabled: Boolean = false,
  appLockBiometricEnabled: Boolean = true,
  onToggleAppLock: (Boolean) -> Unit = {},
  onToggleAppLockBiometric: (Boolean) -> Unit = {},
  onChangeAppLockPin: () -> Unit = {},
  onLockAppNow: () -> Unit = {},
  githubRepoSlug: String = "",
  updateCheckState: GitHubUpdateUiState = GitHubUpdateUiState.Idle,
  onCheckGitHubUpdate: (repoInput: String) -> Unit = {},
  onOpenReleaseUrl: (url: String) -> Unit = {},
  notifyOnWebsiteSync: Boolean = true,
  hasNotificationPermission: Boolean = true,
  onToggleNotifyOnWebsiteSync: (Boolean) -> Unit = {},
  onRequestNotificationPermission: () -> Unit = {},
  onSendTestNotification: () -> Unit = {},
  connectedDeviceCount: Int = 0,
  onSendBatchTestNotification: () -> Unit = {},
  onOpenAccessibilitySettings: () -> Unit = {},
  onOpenAutoLaunchSettings: () -> Unit = {},
  storageSummary: StorageCleanupSummary = StorageCleanupSummary(),
  autoDeleteAfter30Days: Boolean = true,
  isCleaningStorage: Boolean = false,
  onToggleAutoDeleteAfter30Days: (Boolean) -> Unit = {},
  onRunStorageCleanup: () -> Unit = {},
  isOnline: Boolean = true,
  lastSyncedEpochMs: Long = 0L,
  devices: List<RegisteredDevice> = emptyList(),
  currentDeviceId: String = "",
  queuedUploadCount: Int = 0,
  flushProgress: FlushProgress? = null,
  lastSyncError: String? = null,
  isVerifyingSyncHealth: Boolean = false,
  onVerifySyncHealthNow: () -> Unit = {},
  onPingAllDevices: () -> Unit = {},
  onCopyDeviceId: (String) -> Unit = {},
  recordings: List<CallRecording> = emptyList(),
  cloudStorageQuotaMb: Int = 500,
  firestoreDiagnostics: FirestoreDiagnosticsState = FirestoreDiagnosticsState(),
  onRunFirestoreDiagnosticsProbe: () -> Unit = {},
  onVerifyCompositeIndexes: () -> Unit = {},
  onCycleCloudStorageQuotaMb: () -> Unit = {},
  backupScheduleConfig: BackupScheduleConfig = BackupScheduleConfig(),
  backupWorkStatus: BackupWorkStatus = BackupWorkStatus(),
  onOpenBackupSchedule: () -> Unit = {},
) {
  val clipboardManager = LocalClipboardManager.current
  var webhookUrl by remember { mutableStateOf("") }
  var authToken by remember { mutableStateOf("") }
  var autoRecordCalls by remember { mutableStateOf(true) }
  var autoUploadToWebsite by remember { mutableStateOf(true) }
  var audioQuality by remember { mutableStateOf(AudioQuality.HIGH) }
  var initializedFromConfig by remember { mutableStateOf(false) }
  var copiedVercelTemplate by remember { mutableStateOf(false) }

  val isVercelUrl = remember(webhookUrl) { webhookUrl.lowercase().contains(".vercel.app") }

  LaunchedEffect(userConfig) {
    if (userConfig != null && !initializedFromConfig) {
      webhookUrl = userConfig.webhookUrl
      authToken = userConfig.webhookAuthToken
      autoRecordCalls = userConfig.autoRecordCalls
      autoUploadToWebsite = userConfig.autoUploadToWebsite
      audioQuality = AudioQuality.safeValueOf(userConfig.audioQuality)
      initializedFromConfig = true
    }
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // 0. Dedicated Real-Time Sync Health Dashboard Card
    item(key = "sync_health_dashboard_card") {
      SyncHealthDashboardCard(
        isOnline = isOnline,
        lastSyncedEpochMs = lastSyncedEpochMs,
        devices = devices,
        currentDeviceId = currentDeviceId,
        queuedUploadCount = queuedUploadCount,
        flushProgress = flushProgress,
        lastSyncError = lastSyncError,
        onVerifyAndSyncNow = onVerifySyncHealthNow,
        onPingAllDevices = onPingAllDevices,
        onCopyDeviceId = onCopyDeviceId,
        initiallyExpanded = true,
        isVerifying = isVerifyingSyncHealth,
      )
    }

    // 0a. Firestore Usage, Quota Limits & Multi-Device Diagnostics Card
    item(key = "firestore_quota_diagnostics_card") {
      FirestoreQuotaDiagnosticsCard(
        recordings = recordings,
        devices = devices,
        currentDeviceId = currentDeviceId,
        isOnline = isOnline,
        queuedUploadCount = queuedUploadCount,
        quotaMb = cloudStorageQuotaMb,
        lastSyncError = lastSyncError,
        diagnosticsState = firestoreDiagnostics,
        onRunDiagnosticsProbe = onRunFirestoreDiagnosticsProbe,
        onVerifyCompositeIndexes = onVerifyCompositeIndexes,
        onCycleQuotaMb = onCycleCloudStorageQuotaMb,
        onCopyDeviceId = onCopyDeviceId,
        initiallyExpanded = true,
      )
    }

    // 0a-2. Automated Cloud Backup Schedule Settings Entry Card
    item(key = "backup_schedule_entry_card") {
      val isAuto = backupScheduleConfig.frequency.isAutomatic
      Surface(
        color = SlateCard,
        shape = MaterialTheme.shapes.large,
        modifier =
          Modifier.fillMaxWidth()
            .border(
              1.dp,
              if (isAuto) EmeraldPrimary.copy(alpha = 0.42f) else SlateBorder,
              MaterialTheme.shapes.large,
            )
            .clickable { onOpenBackupSchedule() }
            .testTag("open_backup_schedule_card"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            color = if (isAuto) EmeraldContainer else AmberContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.size(44.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = if (isAuto) EmeraldBright else AmberWarning,
                modifier = Modifier.size(22.dp),
              )
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "অটো ব্যাকআপ শিডিউল",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                "${backupScheduleConfig.frequency.labelBn} • ${backupScheduleConfig.networkPolicy.labelBn}",
              style = MaterialTheme.typography.bodySmall,
              color = if (isAuto) EmeraldBright else AmberWarning,
            )
            Text(
              text =
                if (isAuto) backupWorkStatus.stateLabelBn
                else "স্বয়ংক্রিয় সিঙ্ক বন্ধ (ট্যাপ করে চালু করুন)",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = "শিডিউল সেটিংস খুলুন",
            tint = EmeraldBright,
          )
        }
      }
    }

    // 0b. One-Tap Audio Source & Microphone Clarity Diagnostic Tool (Tecno / Samsung / Realme)
    item(key = "audio_diagnostic_settings_card") {
      AudioDiagnosticCard(
        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
        onOpenAutoLaunchSettings = onOpenAutoLaunchSettings,
      )
    }

    // 1. Website Webhook Configuration Form
    item {
      Card(
        modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = EmeraldBright)
            Column {
              Text("ওয়েবসাইট ওয়েবহুক এন্ডপয়েন্ট", style = MaterialTheme.typography.titleLarge)
              Text(
                "কল রেকর্ডিং শেষ হলে অডিও ফাইল যে ওয়েবসাইটে পাঠানো হবে",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          OutlinedTextField(
            value = webhookUrl,
            onValueChange = { webhookUrl = it },
            label = { Text("ওয়েবসাইট API / Vercel URL") },
            placeholder = { Text("https://callsync-ten.vercel.app/api/call-recordings") },
            leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
            modifier = Modifier.fillMaxWidth().testTag("webhook_url_input"),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilterChip(
              selected = isVercelUrl,
              onClick = {
                if (webhookUrl.isBlank() || webhookUrl.contains("your-project.vercel.app")) {
                  webhookUrl = "https://callsync-ten.vercel.app/api/call-recordings"
                }
              },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Rounded.CloudQueue,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              },
              label = {
                Text(
                  if (isVercelUrl) "Vercel Endpoint সক্রিয়"
                  else "CallSync Vercel URL বসাও"
                )
              },
              modifier = Modifier.testTag("vercel_preset_chip"),
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = EmeraldContainer,
                  selectedLabelColor = EmeraldBright,
                ),
            )
          }

          OutlinedTextField(
            value = authToken,
            onValueChange = { authToken = it },
            label = { Text("Bearer / API টোকেন (ঐচ্ছিক)") },
            placeholder = { Text("আপনার সার্ভারের সিক্রেট টোকেন") },
            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
            modifier = Modifier.fillMaxWidth().testTag("webhook_token_input"),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )

          SettingToggleRow(
            title = "কল অটো-রেকর্ডিং",
            subtitle = "ইনকামিং ও আউটগোয়িং কল শনাক্ত হলে অডিও রেকর্ড চালু হবে",
            checked = autoRecordCalls,
            onCheckedChange = { autoRecordCalls = it },
          )

          SettingToggleRow(
            title = "ওয়েবসাইটে অটো-আপলোড",
            subtitle = "রেকর্ডিং শেষ হওয়া মাত্র স্বয়ংক্রিয়ভাবে ওয়েবসাইটে পাঠাবে",
            checked = autoUploadToWebsite,
            onCheckedChange = { autoUploadToWebsite = it },
          )

          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("অডিও রেকর্ডিং কোয়ালিটি", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              AudioQuality.entries.forEach { quality ->
                FilterChip(
                  selected = audioQuality == quality,
                  onClick = { audioQuality = quality },
                  label = { Text(quality.labelBn) },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = EmeraldContainer,
                      selectedLabelColor = EmeraldBright,
                    ),
                )
              }
            }
          }

          if (lastTestResult != null) {
            Surface(
              color = MidnightNavy.copy(alpha = 0.7f),
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.small),
            ) {
              Text(
                text = lastTestResult,
                style = MaterialTheme.typography.bodyMedium,
                color = CyanSecondary,
                modifier = Modifier.padding(12.dp),
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = { onTestConnection(webhookUrl, authToken) },
              enabled = !isTestingWebhook,
              modifier =
                Modifier.weight(1f)
                  .height(50.dp)
                  .minimumInteractiveComponentSize()
                  .testTag("test_webhook_button"),
              shape = RoundedCornerShape(14.dp),
            ) {
              if (isTestingWebhook) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  color = CyanSecondary,
                  strokeWidth = 2.dp,
                )
              } else {
                Icon(Icons.Rounded.Send, contentDescription = null, tint = CyanSecondary)
              }
              Spacer(modifier = Modifier.width(6.dp))
              Text("টেস্ট করুন", color = CyanSecondary)
            }

            Button(
              onClick = {
                onSaveSettings(
                  webhookUrl,
                  authToken,
                  autoRecordCalls,
                  autoUploadToWebsite,
                  audioQuality,
                )
              },
              modifier =
                Modifier.weight(1f)
                  .height(50.dp)
                  .minimumInteractiveComponentSize()
                  .testTag("save_webhook_button"),
              shape = RoundedCornerShape(14.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = EmeraldPrimary,
                  contentColor = MidnightNavy,
                ),
            ) {
              Icon(Icons.Rounded.Save, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text("সংরক্ষণ করুন", fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // 1.5 Website Sync & Background Notification Settings Card
    item {
      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(
              1.dp,
              if (notifyOnWebsiteSync && hasNotificationPermission) EmeraldPrimary.copy(alpha = 0.45f)
              else AmberWarning.copy(alpha = 0.5f),
              MaterialTheme.shapes.large,
            )
            .testTag("website_sync_notifications_card"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
              Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = if (notifyOnWebsiteSync && hasNotificationPermission) EmeraldBright else AmberWarning,
              )
              Column {
                Text("ওয়েবসাইট সিঙ্ক নোটিফিকেশন", style = MaterialTheme.typography.titleMedium)
                Text(
                  "অ্যাপ বন্ধ থাকলেও রেকর্ড ওয়েবসাইটে পৌঁছালে নোটিফিকেশন আসবে",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Surface(
              color =
                when {
                  !hasNotificationPermission -> AmberContainer
                  notifyOnWebsiteSync -> EmeraldContainer
                  else -> MidnightNavy
                },
              shape = RoundedCornerShape(50),
            ) {
              Text(
                text =
                  when {
                    !hasNotificationPermission -> "অনুমতি প্রয়োজন"
                    notifyOnWebsiteSync -> "সক্রিয় ✓"
                    else -> "বন্ধ"
                  },
                style = MaterialTheme.typography.labelSmall,
                color =
                  when {
                    !hasNotificationPermission -> AmberWarning
                    notifyOnWebsiteSync -> EmeraldBright
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                  },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }

          SettingToggleRow(
            title = "রেকর্ড ওয়েবসাইটে পৌঁছালেই নোটিফিকেশন",
            subtitle =
              if (connectedDeviceCount > 0) {
                "ব্যাকগ্রাউন্ডে বা একসাথে একাধিক রেকর্ড সিঙ্ক হলে ক্লাউড ভল্টের ${connectedDeviceCount}টি সংযুক্ত ডিভাইস ও ব্রাউজারে ব্যাচ অ্যালার্ট যাবে"
              } else {
                "ব্যাকগ্রাউন্ড বা অফলাইন ব্যাকআপ আপলোড শেষ হলে সব সংযুক্ত ডিভাইসে কলের তথ্যসহ ব্যাচ অ্যালার্ট দেখাবে"
              },
            checked = notifyOnWebsiteSync,
            onCheckedChange = onToggleNotifyOnWebsiteSync,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (!hasNotificationPermission) {
              Button(
                onClick = onRequestNotificationPermission,
                modifier =
                  Modifier.weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("grant_notif_permission_button"),
                shape = RoundedCornerShape(12.dp),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = MidnightNavy,
                  ),
              ) {
                Text("অনুমতি চালু করুন", fontWeight = FontWeight.Bold)
              }
            }
            OutlinedButton(
              onClick = onSendTestNotification,
              modifier =
                Modifier.weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("test_sync_notification_button"),
              shape = RoundedCornerShape(12.dp),
            ) {
              Text("টেস্ট নোটিফিকেশন", color = CyanSecondary)
            }
          }

          OutlinedButton(
            onClick = onSendBatchTestNotification,
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("test_batch_sync_notification_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.NotificationsActive,
              contentDescription = null,
              tint = EmeraldBright,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                if (connectedDeviceCount > 0) {
                  "সব ডিভাইসে ব্যাচ পুশ টেস্ট (${connectedDeviceCount}টি ডিভাইস)"
                } else {
                  "সব সংযুক্ত ডিভাইসে ব্যাচ পুশ টেস্ট"
                },
              color = EmeraldBright,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }
    }

    // 1c. Automatic 30-Day Local Storage Cleanup Rule
    item {
      StorageCleanupControlCard(
        summary = storageSummary,
        autoDeleteEnabled = autoDeleteAfter30Days,
        isCleaning = isCleaningStorage,
        onToggleAutoDelete = onToggleAutoDeleteAfter30Days,
        onRunCleanupNow = onRunStorageCleanup,
      )
    }

    // 2. Vercel Hosting Guide & Developer Payload Specification Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Code, contentDescription = null, tint = CyanSecondary)
            Text("Vercel হোস্টিং ও API টেমপ্লেট", style = MaterialTheme.typography.titleMedium)
          }
          Text(
            text =
              "আপনার ওয়েবসাইট Vercel-এ হোস্ট করতে Next.js প্রজেক্টে app/api/call-recordings/route.ts তৈরি করে ডিপ্লয় করুন (Vercel ফ্রি প্ল্যানে ফাইল সাইজ সীমা 4.5 MB):",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Surface(
            color = MidnightNavy,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text =
                "• audio (file: audio/mp4 .m4a)\n• recordingId, phoneNumber, contactName\n• callDirection (OUTGOING | INCOMING | MANUAL)\n• durationSeconds, fileSizeBytes, deviceModel",
              style = MaterialTheme.typography.labelSmall,
              color = EmeraldBright,
              modifier = Modifier.padding(12.dp),
            )
          }
          OutlinedButton(
            onClick = {
              clipboardManager.setText(AnnotatedString(VERCEL_ROUTE_TEMPLATE))
              copiedVercelTemplate = true
            },
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("copy_vercel_template_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(
              imageVector =
                if (copiedVercelTemplate) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
              contentDescription = null,
              tint = if (copiedVercelTemplate) EmeraldBright else CyanSecondary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                if (copiedVercelTemplate) "Vercel API কোড কপি হয়েছে!"
                else "Vercel Next.js API কোড কপি করুন",
              color = if (copiedVercelTemplate) EmeraldBright else CyanSecondary,
            )
          }
        }
      }
    }

    // 3. App Lock & Privacy Card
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

    // 4. Clean App Uninstall Card
    item {
      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, CoralError.copy(alpha = 0.4f), MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = SlateCard),
      ) {
        Column(
          modifier = Modifier.padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = CoralError)
            Text("মোবাইল থেকে অ্যাপ আন-ইনস্টল", style = MaterialTheme.typography.titleMedium)
          }
          Text(
            text =
              "ব্যাকগ্রাউন্ড কল মনিটর বন্ধ করে, ডিভাইস রিমুভ করে এবং প্রাইভেট ফাইল নিরাপদে পরিষ্কার করে এই ফোন থেকে CallSync আন-ইনস্টল করুন।",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
            onClick = onRequestUninstall,
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("settings_uninstall_app_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteForever,
              contentDescription = null,
              tint = CoralError,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("অ্যাপ আন-ইনস্টল স্ক্রিন খুলুন", color = CoralError, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }

    // 5. GitHub Release Update Checker Card
    item {
      var repoInput by remember(githubRepoSlug) { mutableStateOf(githubRepoSlug) }
      Card(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, SlateBorder, MaterialTheme.shapes.large)
            .testTag("github_update_card"),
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
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = EmeraldBright)
              Column {
                Text("GitHub থেকে অ্যাপ আপডেট", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "নতুন রিলিজ প্রকাশিত হলে ব্রাউজার থেকে সরাসরি নতুন APK ডাউনলোড ও আপডেট করুন",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Surface(color = EmeraldContainer, shape = RoundedCornerShape(50)) {
              Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                color = EmeraldBright,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }

          OutlinedTextField(
            value = repoInput,
            onValueChange = { repoInput = it },
            label = { Text("GitHub রিপোজিটরি (owner/repo বা URL)") },
            placeholder = { Text("rsk934128-dot/CallSync1") },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily),
            modifier = Modifier.fillMaxWidth().testTag("github_repo_input"),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )

          Button(
            onClick = { onCheckGitHubUpdate(repoInput) },
            enabled = updateCheckState !is GitHubUpdateUiState.Checking && repoInput.isNotBlank(),
            modifier =
              Modifier.fillMaxWidth()
                .height(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("check_github_update_button"),
            shape = RoundedCornerShape(12.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = EmeraldPrimary,
                contentColor = MidnightNavy,
              ),
          ) {
            if (updateCheckState is GitHubUpdateUiState.Checking) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MidnightNavy,
                strokeWidth = 2.dp,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("যাচাই করা হচ্ছে...", fontWeight = FontWeight.Bold)
            } else {
              Icon(Icons.Rounded.SystemUpdate, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text("আপডেট চেক করুন", fontWeight = FontWeight.Bold)
            }
          }

          when (updateCheckState) {
            is GitHubUpdateUiState.Result -> {
              val info = updateCheckState.info
              Surface(
                color =
                  if (info.updateAvailable) AmberContainer.copy(alpha = 0.35f)
                  else EmeraldContainer.copy(alpha = 0.35f),
                shape = MaterialTheme.shapes.medium,
                modifier =
                  Modifier.fillMaxWidth()
                    .border(
                      1.dp,
                      if (info.updateAvailable) AmberWarning.copy(alpha = 0.5f)
                      else EmeraldBright.copy(alpha = 0.45f),
                      MaterialTheme.shapes.medium,
                    ),
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text =
                      if (info.updateAvailable) {
                        "নতুন আপডেট পাওয়া গেছে: ${info.tagName} (${info.releaseName})"
                      } else {
                        "আপনার অ্যাপটি সর্বশেষ ভার্সনে আছে (${info.tagName}) ✓"
                      },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (info.updateAvailable) AmberWarning else EmeraldBright,
                  )
                  if (info.notes.isNotBlank()) {
                    Text(
                      text = info.notes.take(260),
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 4,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  OutlinedButton(
                    onClick = { onOpenReleaseUrl(info.htmlUrl) },
                    modifier =
                      Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_github_release_button"),
                    shape = RoundedCornerShape(10.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.OpenInNew,
                      contentDescription = null,
                      tint = CyanSecondary,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                      text =
                        if (info.updateAvailable) "ব্রাউজারে নতুন APK রিলিজ খুলুন"
                        else "GitHub Release পেজ দেখুন",
                      color = CyanSecondary,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                }
              }
            }
            is GitHubUpdateUiState.Error -> {
              Text(
                text = updateCheckState.message,
                style = MaterialTheme.typography.bodyMedium,
                color = CoralError,
              )
            }
            else -> {}
          }
        }
      }
    }

    // 6. Recent Webhook Upload Logs
    item {
      Text(
        text = "সাম্প্রতিক ওয়েবসাইট ট্রান্সমিশন লগ",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(top = 4.dp),
      )
    }

    when (uploadLogsState) {
      is UiState.Loading -> {
        item {
          CircularProgressIndicator(
            modifier = Modifier.padding(16.dp),
            color = EmeraldPrimary,
          )
        }
      }
      is UiState.Error -> {
        item {
          Text(
            text = uploadLogsState.message,
            color = CoralError,
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      }
      is UiState.Success -> {
        val logs = uploadLogsState.data
        if (logs.isEmpty()) {
          item {
            Surface(
              color = SlateCard,
              shape = MaterialTheme.shapes.medium,
              modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.medium),
            ) {
              Text(
                text = "এখনো কোনো ওয়েবসাইট আপলোড বা কানেকশন টেস্ট লগ তৈরি হয়নি।",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
              )
            }
          }
        } else {
          items(logs, key = { it.id }) { log ->
            WebhookLogRow(log)
          }
        }
      }
    }
  }
}

@Composable
private fun SettingToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(text = title, style = MaterialTheme.typography.titleMedium)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    )
  }
}

@Composable
private fun WebhookLogRow(log: WebhookLog) {
  val dateText =
    remember(log.createdAt) {
      val date = log.createdAt?.toDate() ?: Date()
      SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault()).format(date)
    }
  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.medium,
    modifier = Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.medium),
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = if (log.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
        contentDescription = null,
        tint = if (log.success) EmeraldBright else CoralError,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = log.fileName.ifBlank { log.recordingId },
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = log.targetUrl,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$dateText • ${log.durationMs} ms • ${log.responseMessage}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Surface(
        color = if (log.success) EmeraldContainer else CoralContainer,
        shape = RoundedCornerShape(8.dp),
      ) {
        Text(
          text = if (log.httpStatus > 0) "HTTP ${log.httpStatus}" else "ERR",
          style = MaterialTheme.typography.labelSmall,
          color = if (log.success) EmeraldBright else CoralError,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

private val VERCEL_ROUTE_TEMPLATE =
  """
  import { NextRequest, NextResponse } from "next/server";

  export async function POST(req: NextRequest) {
    const auth = req.headers.get("authorization");
    if (process.env.WEBHOOK_SECRET && auth !== `Bearer ${'$'}{process.env.WEBHOOK_SECRET}`) {
      return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
    }
    const contentType = req.headers.get("content-type") || "";
    if (contentType.includes("application/json")) {
      const body = await req.json();
      return NextResponse.json({ ok: true, event: body.event || "ping" });
    }
    const form = await req.formData();
    const audio = form.get("audio") as File | null;
    const phoneNumber = String(form.get("phoneNumber") || "");
    const durationSeconds = Number(form.get("durationSeconds") || 0);
    // Save `audio` to Vercel Blob / S3 / storage here
    return NextResponse.json({
      ok: true,
      fileName: audio?.name || null,
      size: audio?.size || 0,
      phoneNumber,
      durationSeconds,
    });
  }
  """
    .trimIndent()

