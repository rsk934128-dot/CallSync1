package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.recording.OemPermissionHelper
import com.example.shizuku.CommandExecutionLog
import com.example.shizuku.CommandLogStatus
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralError
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateElevated

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdbCommandRunnerCard(
  shizukuState: ShizukuUiState,
  onRunCommands: () -> Unit,
  onRequestShizukuPermission: () -> Unit,
  onOpenShizukuApp: () -> Unit,
  onOpenDeveloperOptions: () -> Unit,
  onClearLogs: () -> Unit = { ShizukuManager.clearLogs() },
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val clipboard = LocalClipboardManager.current
  var showCommandsPreview by remember { mutableStateOf(false) }
  var showLogsExpanded by remember { mutableStateOf(true) }

  val adbScript = remember(context.packageName) { ShizukuManager.buildAdbShellScript(context) }

  val badgeLabel =
    when {
      shizukuState.isReadyToProvision && shizukuState.isRootMode -> "Root প্রস্তুত"
      shizukuState.isReadyToProvision -> "Shizuku প্রস্তুত"
      shizukuState.isBinderAlive -> "অনুমতি বাকি"
      shizukuState.isAppInstalled -> "Shizuku বন্ধ"
      else -> "Shizuku নেই"
    }

  val badgeBg =
    when {
      shizukuState.isReadyToProvision -> EmeraldContainer
      shizukuState.isBinderAlive -> CyanContainer
      else -> AmberContainer
    }

  val badgeFg =
    when {
      shizukuState.isReadyToProvision -> EmeraldBright
      shizukuState.isBinderAlive -> CyanSecondary
      else -> AmberWarning
    }

  Surface(
    color = SlateElevated,
    shape = MaterialTheme.shapes.medium,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          color =
            if (shizukuState.isReadyToProvision) EmeraldBright.copy(alpha = 0.55f)
            else CyanSecondary.copy(alpha = 0.45f),
          shape = MaterialTheme.shapes.medium,
        ),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Terminal,
          contentDescription = "কমান্ড রানার আইকন",
          tint = if (shizukuState.isReadyToProvision) EmeraldBright else CyanSecondary,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = "ইন-অ্যাপ কমান্ড রানার (ADB / Shizuku)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Surface(color = badgeBg, shape = RoundedCornerShape(50)) {
          Text(
            text = badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = badgeFg,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text =
          when {
            shizukuState.isReadyToProvision ->
              "Shizuku সংযুক্ত আছে। 'কমান্ড রান করুন' চাপলে Restricted Settings, Accessibility, সব পারমিশন ও ব্যাটারি ছাড়ের কমান্ড অ্যাপের ভেতর থেকেই চলবে।"
            shizukuState.isBinderAlive ->
              "Shizuku চালু আছে — কমান্ড চালানোর আগে CallSync-কে একবার অনুমতি দিন।"
            else ->
              "অ্যাপের ভেতর থেকে কমান্ড চালাতে Shizuku চালু করুন (PC ছাড়াই Wireless Debugging দিয়ে চলে), অথবা নিচ থেকে ADB কমান্ড কপি করে PC থেকে চালান।"
          },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      // Primary Run Button (always clear and prominent)
      when {
        shizukuState.isReadyToProvision -> {
          Button(
            onClick = onRunCommands,
            enabled = !shizukuState.isProvisioning,
            modifier =
              Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("run_adb_commands_button"),
            shape = RoundedCornerShape(10.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = EmeraldPrimary,
                contentColor = MidnightNavy,
              ),
          ) {
            if (shizukuState.isProvisioning) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MidnightNavy,
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("কমান্ড চলছে...", fontWeight = FontWeight.Bold)
            } else {
              Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("কমান্ড রান করুন", fontWeight = FontWeight.Bold)
            }
          }
        }
        shizukuState.isBinderAlive -> {
          Button(
            onClick = onRequestShizukuPermission,
            modifier =
              Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("run_adb_commands_permission_button"),
            shape = RoundedCornerShape(10.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = CyanSecondary,
                contentColor = MidnightNavy,
              ),
          ) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Shizuku অনুমতি দিন ও রান করুন", fontWeight = FontWeight.Bold)
          }
        }
        else -> {
          Button(
            onClick = onOpenShizukuApp,
            modifier =
              Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("run_adb_commands_open_shizuku_button"),
            shape = RoundedCornerShape(10.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = AmberWarning,
                contentColor = MidnightNavy,
              ),
          ) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text =
                if (shizukuState.isAppInstalled) "Shizuku খুলে রান করুন"
                else "Shizuku ইনস্টল করে রান করুন",
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }

      // Secondary actions: Preview commands + Copy script
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilledTonalButton(
          onClick = { showCommandsPreview = !showCommandsPreview },
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("toggle_adb_commands_preview_button"),
          shape = RoundedCornerShape(10.dp),
          colors =
            ButtonDefaults.filledTonalButtonColors(
              containerColor = CyanContainer.copy(alpha = 0.7f),
              contentColor = CyanSecondary,
            ),
        ) {
          Icon(
            imageVector =
              if (showCommandsPreview) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(if (showCommandsPreview) "কমান্ড লুকান" else "কমান্ড দেখুন")
        }

        OutlinedButton(
          onClick = {
            clipboard.setText(AnnotatedString(adbScript))
            Toast.makeText(context, "সব ADB কমান্ড কপি হয়েছে ✓", Toast.LENGTH_SHORT).show()
          },
          modifier =
            Modifier
              .minimumInteractiveComponentSize()
              .testTag("copy_adb_commands_button"),
          shape = RoundedCornerShape(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("কমান্ড কপি")
        }
      }

      // Collapsible script preview
      AnimatedVisibility(visible = showCommandsPreview) {
        Surface(
          color = MidnightNavy,
          shape = RoundedCornerShape(10.dp),
          modifier =
            Modifier
              .fillMaxWidth()
              .border(1.dp, SlateBorder, RoundedCornerShape(10.dp)),
        ) {
          Text(
            text = adbScript,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = CyanSecondary,
            modifier = Modifier.padding(10.dp),
          )
        }
      }

      // Live execution console output
      if (shizukuState.commandLogs.isNotEmpty()) {
        Surface(
          color = MidnightNavy,
          shape = RoundedCornerShape(10.dp),
          modifier =
            Modifier
              .fillMaxWidth()
              .border(1.dp, SlateBorder, RoundedCornerShape(10.dp)),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              val passed = shizukuState.passedCommandCount
              val total = shizukuState.commandLogs.size
              Text(
                text = "চালানোর ফলাফল ($passed/$total সফল)",
                style = MaterialTheme.typography.labelMedium,
                color = if (shizukuState.failedCommandCount == 0) EmeraldBright else AmberWarning,
                fontWeight = FontWeight.Bold,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                  onClick = { showLogsExpanded = !showLogsExpanded },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Text(
                    text = if (showLogsExpanded) "লুকান" else "দেখুন",
                    style = MaterialTheme.typography.labelSmall,
                  )
                }
                TextButton(
                  onClick = onClearLogs,
                  modifier =
                    Modifier
                      .minimumInteractiveComponentSize()
                      .testTag("clear_adb_logs_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = "লগ মুছুন",
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(2.dp))
                  Text("মুছুন", style = MaterialTheme.typography.labelSmall)
                }
              }
            }

            AnimatedVisibility(visible = showLogsExpanded) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shizukuState.commandLogs.forEach { entry ->
                  CommandLogRow(entry = entry)
                }
              }
            }
          }
        }
      }

      // Diagnostic warning + Developer Options shortcut if OEM blocked
      if (!shizukuState.lastDiagnosticMessage.isNullOrBlank()) {
        Surface(
          color = AmberContainer.copy(alpha = 0.55f),
          shape = RoundedCornerShape(10.dp),
          modifier =
            Modifier
              .fillMaxWidth()
              .border(1.dp, AmberWarning.copy(alpha = 0.55f), RoundedCornerShape(10.dp)),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = shizukuState.lastDiagnosticMessage,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (
              shizukuState.showDeveloperOptionsShortcut ||
                OemPermissionHelper.isColorOsOrOemRestrictedDevice()
            ) {
              OutlinedButton(
                onClick = onOpenDeveloperOptions,
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("runner_open_dev_options_button"),
                shape = RoundedCornerShape(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Settings,
                  contentDescription = null,
                  tint = AmberWarning,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Developer Options খুলুন",
                  color = AmberWarning,
                  fontWeight = FontWeight.SemiBold,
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
private fun CommandLogRow(entry: CommandExecutionLog) {
  val (icon, tint, bg) =
    when (entry.status) {
      CommandLogStatus.SUCCESS ->
        Triple(Icons.Rounded.CheckCircle, EmeraldBright, EmeraldContainer.copy(alpha = 0.25f))
      CommandLogStatus.FAILED ->
        Triple(Icons.Rounded.ErrorOutline, CoralError, CoralContainer.copy(alpha = 0.35f))
      CommandLogStatus.SKIPPED ->
        Triple(Icons.Rounded.Info, AmberWarning, AmberContainer.copy(alpha = 0.22f))
    }

  Surface(color = bg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = entry.status.name,
        tint = tint,
        modifier = Modifier.padding(top = 2.dp).size(14.dp),
      )
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          text = entry.label,
          style = MaterialTheme.typography.labelSmall,
          color = tint,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = entry.command,
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (entry.output.isNotBlank()) {
          Text(
            text = entry.output,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
