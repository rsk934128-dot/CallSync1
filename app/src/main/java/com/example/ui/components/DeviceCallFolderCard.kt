package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.recording.OemPermissionHelper
import com.example.ui.DeviceFolderUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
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
fun DeviceCallFolderCard(
  state: DeviceFolderUiState,
  onPickFolder: () -> Unit,
  onSyncNow: () -> Unit,
  onToggleAutoImport: (Boolean) -> Unit,
  onToggleHideFolderNomedia: (Boolean) -> Unit,
  onToggleMoveAndHideOriginal: (Boolean) -> Unit,
  onTogglePreferSystemRecorder: (Boolean) -> Unit,
  onDisconnectFolder: () -> Unit,
  onOpenAutoLaunchSettings: () -> Unit = {},
) {
  var showBrandGuide by remember(state.isConnected) { mutableStateOf(!state.isConnected) }
  Card(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, SlateBorder, MaterialTheme.shapes.large)
        .testTag("device_call_folder_card"),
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
            imageVector = Icons.Rounded.VisibilityOff,
            contentDescription = null,
            tint = if (state.isConnected) EmeraldBright else CyanSecondary,
          )
          Column {
            Text(
              text = "ফোনের অটো কল রেকর্ডিং থেকে সিঙ্ক ও হাইড",
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text =
                "ডিভাইসের নিজস্ব কল রেকর্ডার ফোল্ডার থেকে কল নিয়ে গোপন ভল্টে লুকিয়ে রাখুন",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Surface(
          color = if (state.isConnected) EmeraldContainer else CyanContainer,
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text = if (state.isConnected) "সংযুক্ত" else "ঐচ্ছিক",
            style = MaterialTheme.typography.labelSmall,
            color = if (state.isConnected) EmeraldBright else CyanSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      if (!state.isConnected) {
        Text(
          text =
            "আপনার ফোনের Music/Recordings ফোল্ডারটি একবার সিলেক্ট করুন — এর ভেতরের Call Recordings, Interview Recordings, Meeting Recordings ও Standard Recordings সব সাব-ফোল্ডারের অডিও স্বয়ংক্রিয়ভাবে গোপন ভল্ট ও ওয়েবসাইটে চলে যাবে এবং যেকোনো সময় ওয়েবসাইট থেকেই রিমোট সিঙ্ক করে শুনতে পারবেন।",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
          onClick = onPickFolder,
          modifier =
            Modifier.fillMaxWidth()
              .minimumInteractiveComponentSize()
              .testTag("pick_device_call_folder_button"),
          shape = RoundedCornerShape(12.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = EmeraldPrimary,
              contentColor = MidnightNavy,
            ),
        ) {
          Icon(
            imageVector = Icons.Rounded.CreateNewFolder,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("সিস্টেম কল রেকর্ডিং ফোল্ডার নির্বাচন করুন", fontWeight = FontWeight.Bold)
        }
      } else {
        Surface(
          color = MidnightNavy.copy(alpha = 0.7f),
          shape = MaterialTheme.shapes.medium,
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, EmeraldBright.copy(alpha = 0.45f), MaterialTheme.shapes.medium),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "নির্বাচিত ফোল্ডার: ${state.folderLabel}",
              style = MaterialTheme.typography.labelLarge,
              color = EmeraldBright,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSyncNow,
                enabled = !state.isScanning,
                modifier =
                  Modifier.weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("scan_device_call_folder_button"),
                shape = RoundedCornerShape(10.dp),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = MidnightNavy,
                  ),
              ) {
                if (state.isScanning) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MidnightNavy,
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("স্ক্যান হচ্ছে...", fontWeight = FontWeight.Bold)
                } else {
                  Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("এখনই নিন", fontWeight = FontWeight.Bold)
                }
              }

              OutlinedButton(
                onClick = onPickFolder,
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .testTag("change_device_call_folder_button"),
                shape = RoundedCornerShape(10.dp),
              ) {
                Text("ফোল্ডার বদলান")
              }
            }
            if (state.pendingBackupCount > 0 || state.isSyncingCloud || !state.isOnline) {
              Surface(
                color = SlateCard,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().testTag("offline_backup_queue_banner"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector =
                      when {
                        !state.isOnline -> Icons.Rounded.CloudOff
                        state.isSyncingCloud -> Icons.Rounded.Sync
                        else -> Icons.Rounded.CloudDone
                      },
                    contentDescription = null,
                    tint = if (!state.isOnline) CyanSecondary else EmeraldBright,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text =
                      when {
                        state.isSyncingCloud ->
                          "ওয়েবসাইটে ব্যাকআপ আপলোড হচ্ছে (${state.pendingBackupCount}টি বাকি)..."
                        state.pendingBackupCount > 0 && !state.isOnline ->
                          "অফলাইন ভল্টে ${state.pendingBackupCount}টি নতুন ব্যাকআপ জমা আছে — ইন্টারনেট এলেই ওয়েবসাইটে যাবে"
                        state.pendingBackupCount > 0 ->
                          "${state.pendingBackupCount}টি নতুন রেকর্ডিং ওয়েবসাইটে পাঠানোর অপেক্ষায় আছে"
                        else ->
                          "অফলাইন মোড চালু — নতুন রেকর্ডিং ভল্টে ব্যাকআপ হয়ে থাকবে"
                      },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (!state.isOnline) CyanSecondary else EmeraldBright,
                  )
                }
              }
            }
          }
        }

        Surface(
          color = SlateElevated.copy(alpha = 0.65f),
          shape = MaterialTheme.shapes.medium,
          modifier =
            Modifier.fillMaxWidth()
              .border(1.dp, SlateBorder.copy(alpha = 0.7f), MaterialTheme.shapes.medium),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            FolderOptionSwitchRow(
              title = "নতুন রেকর্ডিং স্বয়ংক্রিয় ব্যাকআপ ও আপলোড",
              subtitle = "ফোল্ডারে নতুন রেকর্ডিং এলেই অফলাইনে ভল্টে রাখবে ও নেট পেলেই শুধু নতুনগুলো ওয়েবসাইটে পাঠাবে",
              checked = state.autoImport,
              onCheckedChange = onToggleAutoImport,
              testTag = "toggle_auto_import_device_folder",
            )
            FolderOptionSwitchRow(
              title = "অরিজিনাল ফোল্ডার হাইড করুন (.nomedia)",
              subtitle = "মিউজিক প্লেয়ার ও মিডিয়া গ্যালারি থেকে ফোল্ডারের অডিও লুকিয়ে রাখে",
              checked = state.hideFolderNomedia,
              onCheckedChange = onToggleHideFolderNomedia,
              testTag = "toggle_hide_device_folder_nomedia",
            )
            FolderOptionSwitchRow(
              title = "ভল্টে নিয়ে পাবলিক ফাইল মুছুন (Move & Hide)",
              subtitle = "নিরাপদে গোপন ভল্টে কপি করার পর মূল পাবলিক ফাইলটি সরিয়ে দেবে",
              checked = state.moveAndHideOriginal,
              onCheckedChange = onToggleMoveAndHideOriginal,
              testTag = "toggle_move_hide_device_files",
            )
            FolderOptionSwitchRow(
              title = "শুধু সিস্টেম রেকর্ডার ব্যবহার করুন (Mic বন্ধ)",
              subtitle = "ফোনের নিজস্ব কল রেকর্ডার স্পষ্ট থাকলে দ্বিগুণ রেকর্ড বন্ধ রাখবে",
              checked = state.preferSystemRecorderOverMic,
              onCheckedChange = onTogglePreferSystemRecorder,
              testTag = "toggle_prefer_device_recorder",
            )
          }
        }

        FilledTonalButton(
          onClick = onDisconnectFolder,
          modifier =
            Modifier.fillMaxWidth()
              .minimumInteractiveComponentSize()
              .testTag("disconnect_device_call_folder_button"),
          shape = RoundedCornerShape(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.FolderOff,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("ফোল্ডার সংযোগ বিচ্ছিন্ন করুন")
        }
      }

      // Brand-specific Built-in Call Recorder Folder Guide (Tecno, Xiaomi, Samsung, OPPO, Vivo)
      Surface(
        color = SlateElevated.copy(alpha = 0.7f),
        shape = MaterialTheme.shapes.medium,
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, SlateBorder, MaterialTheme.shapes.medium),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(
            onClick = { showBrandGuide = !showBrandGuide },
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("toggle_brand_folder_guide_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.HelpOutline,
              contentDescription = null,
              tint = CyanSecondary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "ব্র্যান্ড অনুযায়ী ফোল্ডার গাইড (Tecno, Xiaomi, Samsung)",
              style = MaterialTheme.typography.labelLarge,
              color = CyanSecondary,
              modifier = Modifier.weight(1f),
            )
            Icon(
              imageVector =
                if (showBrandGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = null,
              tint = CyanSecondary,
            )
          }

          AnimatedVisibility(visible = showBrandGuide) {
            BrandFolderGuideSection(onOpenAutoLaunchSettings = onOpenAutoLaunchSettings)
          }
        }
      }
    }
  }
}

private data class BrandFolderGuide(
  val brandTitle: String,
  val isCurrentDevice: Boolean,
  val enableStepsBn: String,
  val folderPath: String,
  val tipBn: String,
)

@Composable
private fun BrandFolderGuideSection(
  onOpenAutoLaunchSettings: () -> Unit,
) {
  val mfg = android.os.Build.MANUFACTURER.orEmpty().lowercase()
  val isTecno = OemPermissionHelper.isTranssionDevice()
  val isXiaomi = OemPermissionHelper.isXiaomiDevice()
  val isSamsung = mfg.contains("samsung")
  val isOplus = OemPermissionHelper.isOplusColorOsDevice()
  val isVivo = mfg.contains("vivo") || mfg.contains("iqoo")

  val guides =
    remember(mfg) {
      listOf(
        BrandFolderGuide(
          brandTitle = "Tecno / Infinix / itel (HiOS / XOS)",
          isCurrentDevice = isTecno,
          enableStepsBn = "Phone অ্যাপ → উপরের সেটিংস → Auto record calls চালু করুন।",
          folderPath = "Music/Recordings/Call Recordings  অথবা  PhoneRecord",
          tipBn = "Phone Master থেকে CallSync-এ Auto-Start ও Unrestrict ব্যাটারি দিন।",
        ),
        BrandFolderGuide(
          brandTitle = "Xiaomi / Redmi / POCO (HyperOS / MIUI)",
          isCurrentDevice = isXiaomi,
          enableStepsBn = "Dialer → সেটিংস → Call recording → Record calls automatically চালু করুন।",
          folderPath = "MIUI/sound_recorder/call_rec",
          tipBn = "Google Dialer হলে রেকর্ডিং ফাইল প্রাইভেট থাকে — তাই ফোন ডায়ালার বা মাইক/Shizuku ব্যবহার করুন।",
        ),
        BrandFolderGuide(
          brandTitle = "Samsung (One UI)",
          isCurrentDevice = isSamsung,
          enableStepsBn = "Phone অ্যাপ → ⋮ → Settings → Record calls → Auto record calls চালু করুন।",
          folderPath = "Recordings/Call  অথবা  Call",
          tipBn = "রেকর্ড ফোল্ডারটি একবার সিলেক্ট করলেই নতুন সব কল স্বয়ংক্রিয়ভাবে সিঙ্ক হবে।",
        ),
        BrandFolderGuide(
          brandTitle = "OPPO / Realme / OnePlus (ColorOS)",
          isCurrentDevice = isOplus,
          enableStepsBn = "ODialer / Phone অ্যাপ → Settings → Call Recording → Record all calls।",
          folderPath = "Music/Recordings/Call Recordings",
          tipBn = "Auto-Launch চালু রাখলে ব্যাকগ্রাউন্ডে নতুন কল সাথে সাথেই ভল্টে যাবে।",
        ),
        BrandFolderGuide(
          brandTitle = "Vivo / iQOO (FuntouchOS)",
          isCurrentDevice = isVivo,
          enableStepsBn = "Phone অ্যাপ → Settings → Call Recording → Record all calls automatically।",
          folderPath = "Record/Call",
          tipBn = "ফোল্ডারে .nomedia চালু রাখলে মিউজিক প্লেয়ারে রেকর্ড দেখাবে না।",
        ),
      ).sortedByDescending { it.isCurrentDevice }
    }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    guides.forEach { guide ->
      Surface(
        color =
          if (guide.isCurrentDevice) EmeraldContainer.copy(alpha = 0.28f)
          else MidnightNavy.copy(alpha = 0.72f),
        shape = RoundedCornerShape(10.dp),
        modifier =
          Modifier.fillMaxWidth()
            .border(
              width = 1.dp,
              color = if (guide.isCurrentDevice) EmeraldBright.copy(alpha = 0.55f) else SlateBorder,
              shape = RoundedCornerShape(10.dp),
            ),
      ) {
        Column(
          modifier = Modifier.padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = guide.brandTitle,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = if (guide.isCurrentDevice) EmeraldBright else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
            if (guide.isCurrentDevice) {
              Surface(color = EmeraldContainer, shape = RoundedCornerShape(50)) {
                Text(
                  text = "আপনার ফোন",
                  style = MaterialTheme.typography.labelSmall,
                  color = EmeraldBright,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text = guide.enableStepsBn,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Surface(color = SlateCard, shape = RoundedCornerShape(6.dp)) {
            Text(
              text = "ফোল্ডার: ${guide.folderPath}",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
              color = CyanSecondary,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          Text(
            text = guide.tipBn,
            style = MaterialTheme.typography.labelSmall,
            color = AmberWarning,
          )
        }
      }
    }

    OutlinedButton(
      onClick = onOpenAutoLaunchSettings,
      modifier =
        Modifier.fillMaxWidth()
          .minimumInteractiveComponentSize()
          .testTag("brand_guide_open_autolaunch_button"),
      shape = RoundedCornerShape(10.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.RocketLaunch,
        contentDescription = null,
        tint = AmberWarning,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = "ফোনের Auto-Launch / Phone Master খুলুন",
        color = AmberWarning,
        fontWeight = FontWeight.SemiBold,
      )
    }

    Surface(color = AmberContainer.copy(alpha = 0.35f), shape = RoundedCornerShape(8.dp)) {
      Text(
        text = "নোট: নিজস্ব কল রেকর্ডার + ফোল্ডার সিঙ্ক ব্যবহার করলে Developer Options, Shizuku বা Accessibility ছাড়াই স্পষ্ট দুই পাশের কল রেকর্ড ও সিঙ্ক হয়।",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(8.dp),
      )
    }
  }
}

@Composable
private fun FolderOptionSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, style = MaterialTheme.typography.labelLarge)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = MidnightNavy,
          checkedTrackColor = EmeraldPrimary,
        ),
    )
  }
}
