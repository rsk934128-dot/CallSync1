package com.example.ui.components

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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.recording.AudioDiagnosticReport
import com.example.recording.AudioDiagnosticTester
import com.example.recording.AudioSourceProbeResult
import com.example.recording.AudioSourceProbeStatus
import com.example.recording.CallSyncCallAccessibilityService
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
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateElevated
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioDiagnosticCard(
  onOpenAccessibilitySettings: () -> Unit,
  onOpenAutoLaunchSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var isRunning by remember { mutableStateOf(false) }
  var progressLabel by remember { mutableStateOf("") }
  var report by remember { mutableStateOf<AudioDiagnosticReport?>(null) }

  val liveBound = CallSyncCallAccessibilityService.isBound()
  val listedInSettings = CallSyncCallAccessibilityService.isEnabledInSettings(context)

  Surface(
    color = SlateElevated,
    shape = MaterialTheme.shapes.medium,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          width = 1.dp,
          color =
            when {
              report?.bestWorkingSource != null -> EmeraldBright.copy(alpha = 0.55f)
              !liveBound && listedInSettings -> AmberWarning.copy(alpha = 0.65f)
              else -> SlateBorder
            },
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
          imageVector = Icons.Rounded.GraphicEq,
          contentDescription = "মাইক ও অডিও সোর্স টেস্ট",
          tint = if (report?.bestWorkingSource != null) EmeraldBright else CyanSecondary,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = "এক-ট্যাপ মাইক ও অডিও সোর্স টেস্ট",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        Surface(
          color =
            when {
              liveBound -> EmeraldContainer
              listedInSettings -> AmberContainer
              else -> CoralContainer
            },
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text =
              when {
                liveBound -> "লাইভ ✓"
                listedInSettings -> "OS বন্ধ করেছে"
                else -> "বন্ধ"
              },
            style = MaterialTheme.typography.labelSmall,
            color =
              when {
                liveBound -> EmeraldBright
                listedInSettings -> AmberWarning
                else -> CoralError
              },
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text =
          "টেস্ট বাটনে চাপ দিয়ে স্বাভাবিকভাবে কথা বলুন — এতে ফোনের কোন অডিও সোর্সটি সবচেয়ে স্পষ্ট কাজ করছে এবং Accessibility লাইভ আছে কি না সাথে সাথে দেখাবে।",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Button(
        onClick = {
          if (isRunning) return@Button
          isRunning = true
          progressLabel = "পরীক্ষা শুরু হচ্ছে..."
          scope.launch {
            try {
              report =
                AudioDiagnosticTester.runDiagnostic(
                  context = context,
                  onProgress = { label -> progressLabel = label },
                )
            } finally {
              isRunning = false
              progressLabel = ""
            }
          }
        },
        enabled = !isRunning,
        modifier =
          Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("run_audio_diagnostic_button"),
        shape = RoundedCornerShape(10.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = CyanSecondary,
            contentColor = MidnightNavy,
          ),
      ) {
        if (isRunning) {
          CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = MidnightNavy,
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(progressLabel.ifBlank { "পরীক্ষা চলছে..." }, fontWeight = FontWeight.Bold)
        } else {
          Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("মাইক ও সোর্স টেস্ট করুন", fontWeight = FontWeight.Bold)
        }
      }

      val currentReport = report
      if (currentReport != null) {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          DiagnosticChip(
            label = "মোড: ${currentReport.audioModeLabel}",
            ok = true,
          )
          DiagnosticChip(
            label =
              when {
                currentReport.isAccessibilityBound -> "Accessibility: লাইভ"
                currentReport.isAccessibilityListedInSettings -> "Accessibility: OS বন্ধ করেছে"
                else -> "Accessibility: বন্ধ"
              },
            ok = currentReport.isAccessibilityBound,
          )
          if (currentReport.bestWorkingSource != null) {
            DiagnosticChip(
              label = "সেরা: ${currentReport.bestWorkingSource}",
              ok = true,
            )
          }
        }

        if (currentReport.results.isNotEmpty()) {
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
              currentReport.results.forEach { entry ->
                ProbeResultRow(entry = entry)
              }
            }
          }
        }

        Surface(
          color =
            if (currentReport.bestWorkingSource != null && currentReport.isAccessibilityBound) {
              EmeraldContainer.copy(alpha = 0.35f)
            } else {
              AmberContainer.copy(alpha = 0.5f)
            },
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = currentReport.summaryBn,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(10.dp),
          )
        }

        if (!currentReport.isAccessibilityBound) {
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onOpenAccessibilitySettings,
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("diagnostic_open_accessibility_button"),
              shape = RoundedCornerShape(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.AccessibilityNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Accessibility খুলুন")
            }
            OutlinedButton(
              onClick = onOpenAutoLaunchSettings,
              modifier =
                Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("diagnostic_open_autolaunch_button"),
              shape = RoundedCornerShape(10.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.RocketLaunch,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Auto-Launch খুলুন")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun DiagnosticChip(label: String, ok: Boolean) {
  Surface(
    color = if (ok) CyanContainer.copy(alpha = 0.7f) else AmberContainer.copy(alpha = 0.7f),
    shape = RoundedCornerShape(50),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (ok) CyanSecondary else AmberWarning,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun ProbeResultRow(entry: AudioSourceProbeResult) {
  val (icon, tint, bg) =
    when (entry.status) {
      AudioSourceProbeStatus.WORKING ->
        Triple(Icons.Rounded.CheckCircle, EmeraldBright, EmeraldContainer.copy(alpha = 0.28f))
      AudioSourceProbeStatus.LOW_SIGNAL ->
        Triple(Icons.Rounded.WarningAmber, AmberWarning, AmberContainer.copy(alpha = 0.26f))
      AudioSourceProbeStatus.SILENCED_BY_OS,
      AudioSourceProbeStatus.BLOCKED ->
        Triple(Icons.Rounded.ErrorOutline, CoralError, CoralContainer.copy(alpha = 0.30f))
    }

  Surface(color = bg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = entry.status.name,
        tint = tint,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = entry.label,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = entry.detailBn,
        style = MaterialTheme.typography.labelSmall,
        color = tint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
