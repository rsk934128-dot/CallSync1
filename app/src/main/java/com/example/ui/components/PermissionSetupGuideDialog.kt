package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.recording.OemPermissionHelper
import com.example.shizuku.ShizukuUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateElevated

@Composable
fun PermissionSetupGuideDialog(
  hasAccessibilityService: Boolean,
  isIgnoringBatteryOpt: Boolean,
  shizukuState: ShizukuUiState = ShizukuUiState(),
  onOpenShizukuApp: () -> Unit = {},
  onRequestShizukuPermission: () -> Unit = {},
  onProvisionViaShizuku: () -> Unit = {},
  onOpenDeveloperOptions: () -> Unit = {},
  onOpenAppInfoForRestrictedSettings: () -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenAutoLaunchSettings: () -> Unit,
  onOpenBatterySettings: () -> Unit,
  onDismiss: () -> Unit,
) {
  val deviceBrand = OemPermissionHelper.deviceManufacturerLabel()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = "অটো-রেকর্ড, Shizuku ও Accessibility গাইড",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // In-app Command Runner (Shizuku / ADB) with live output
        AdbCommandRunnerCard(
          shizukuState = shizukuState,
          onRunCommands = onProvisionViaShizuku,
          onRequestShizukuPermission = onRequestShizukuPermission,
          onOpenShizukuApp = onOpenShizukuApp,
          onOpenDeveloperOptions = onOpenDeveloperOptions,
        )

        Text(
          text =
            "অথবা ম্যানুয়ালি ($deviceBrand / Android 13–15):",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        GuideStepCard(
          stepNumber = "১",
          title = "Restricted Settings আনলক (প্রথমে করুন)",
          description =
            "App Info পেজে যান → উপরের ডানদিকে ⋮ (৩ ডট) চাপুন → 'Allow restricted settings' দিন।",
          icon = Icons.Rounded.LockOpen,
          isCompleted = hasAccessibilityService,
          completedLabel = "আনলক হয়েছে ✓",
          buttonLabel = "App Info খুলুন (⋮ মেনু)",
          onClick = onOpenAppInfoForRestrictedSettings,
          testTag = "guide_open_app_info_button",
        )

        GuideStepCard(
          stepNumber = "২",
          title = "CallSync কল অডিও সহায়ক চালু করুন",
          description =
            "Accessibility → Downloaded apps → CallSync → সুইচটি চালু করুন। এটি স্ক্রিনের কোনো লেখা পড়ে না।",
          icon = Icons.Rounded.AccessibilityNew,
          isCompleted = hasAccessibilityService,
          completedLabel = "চালু আছে ✓",
          buttonLabel = "Accessibility সেটিংস খুলুন",
          onClick = onOpenAccessibilitySettings,
          isPrimary = !hasAccessibilityService && !shizukuState.isReadyToProvision,
          testTag = "confirm_open_accessibility_button",
        )

        GuideStepCard(
          stepNumber = "৩",
          title = "Auto-Launch ও ব্যাকগ্রাউন্ড চালু রাখুন",
          description =
            "স্ক্রিন বন্ধ থাকলেও কল ধরতে Auto-launch / স্বয়ংক্রিয় চালু এবং Background activity অনুমোদন দিন।",
          icon = Icons.Rounded.RocketLaunch,
          isCompleted = false,
          completedLabel = "",
          buttonLabel = "Auto-Launch সেটিংস খুলুন",
          onClick = onOpenAutoLaunchSettings,
          testTag = "guide_open_autolaunch_button",
        )

        if (!isIgnoringBatteryOpt) {
          OutlinedButton(
            onClick = onOpenBatterySettings,
            modifier =
              Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("guide_open_battery_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.BatteryChargingFull,
              contentDescription = null,
              tint = AmberWarning,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("ব্যাটারি অপ্টিমাইজেশন বন্ধ করুন (Unrestricted)")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onOpenAccessibilitySettings,
        modifier = Modifier.minimumInteractiveComponentSize(),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = EmeraldPrimary,
            contentColor = MidnightNavy,
          ),
      ) {
        Text(if (hasAccessibilityService) "সম্পন্ন" else "Accessibility খুলুন")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.minimumInteractiveComponentSize(),
      ) {
        Text("বন্ধ করুন")
      }
    },
  )
}

@Composable
private fun GuideStepCard(
  stepNumber: String,
  title: String,
  description: String,
  icon: ImageVector,
  isCompleted: Boolean,
  completedLabel: String,
  buttonLabel: String,
  onClick: () -> Unit,
  isPrimary: Boolean = false,
  testTag: String,
) {
  Surface(
    color = if (isCompleted) EmeraldContainer.copy(alpha = 0.28f) else SlateElevated,
    shape = MaterialTheme.shapes.medium,
    modifier =
      Modifier.fillMaxWidth()
        .border(
          width = 1.dp,
          color = if (isCompleted) EmeraldBright.copy(alpha = 0.5f) else SlateBorder,
          shape = MaterialTheme.shapes.medium,
        ),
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
        Surface(
          color = if (isCompleted) EmeraldContainer else CyanContainer,
          shape = RoundedCornerShape(8.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = if (isCompleted) Icons.Rounded.CheckCircle else icon,
              contentDescription = null,
              tint = if (isCompleted) EmeraldBright else CyanSecondary,
              modifier = Modifier.size(15.dp),
            )
            Text(
              text = "ধাপ $stepNumber",
              style = MaterialTheme.typography.labelSmall,
              color = if (isCompleted) EmeraldBright else CyanSecondary,
              fontWeight = FontWeight.Bold,
            )
          }
        }
        Text(
          text = title,
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.weight(1f),
        )
        if (isCompleted && completedLabel.isNotBlank()) {
          Surface(color = EmeraldContainer, shape = RoundedCornerShape(50)) {
            Text(
              text = completedLabel,
              style = MaterialTheme.typography.labelSmall,
              color = EmeraldBright,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }

      Text(
        text = description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (isPrimary) {
        Button(
          onClick = onClick,
          modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag(testTag),
          shape = RoundedCornerShape(10.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = EmeraldPrimary,
              contentColor = MidnightNavy,
            ),
        ) {
          Text(buttonLabel, fontWeight = FontWeight.SemiBold)
        }
      } else {
        FilledTonalButton(
          onClick = onClick,
          modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag(testTag),
          shape = RoundedCornerShape(10.dp),
          colors =
            ButtonDefaults.filledTonalButtonColors(
              containerColor = if (isCompleted) EmeraldContainer else AmberContainer,
              contentColor = if (isCompleted) EmeraldBright else AmberWarning,
            ),
        ) {
          Text(buttonLabel, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}
