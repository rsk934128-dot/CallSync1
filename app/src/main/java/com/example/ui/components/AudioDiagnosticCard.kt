package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.recording.AudioDiagnosticReport
import com.example.recording.AudioDiagnosticTester
import com.example.recording.AudioSourceProbeResult
import com.example.recording.AudioSourceProbeStatus
import com.example.recording.CallSyncCallAccessibilityService
import com.example.recording.DeviceAudioProfile
import com.example.recording.VoiceClarityGrade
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
  val detectedProfile = remember { DeviceAudioProfile.detectCurrent() }
  var selectedProfile by remember {
    mutableStateOf(
      if (detectedProfile in DeviceAudioProfile.supportedBrands) detectedProfile
      else DeviceAudioProfile.TECNO
    )
  }
  var isRunning by remember { mutableStateOf(false) }
  var progressLabel by remember { mutableStateOf("") }
  var report by remember { mutableStateOf<AudioDiagnosticReport?>(null) }

  fun startDiagnosticRun() {
    if (isRunning) return
    isRunning = true
    progressLabel = "${selectedProfile.displayName} প্রোফাইলে পরীক্ষা শুরু..."
    scope.launch {
      try {
        report =
          AudioDiagnosticTester.runDiagnostic(
            context = context,
            profileOverride = selectedProfile,
            onProgress = { label -> progressLabel = label },
          )
      } finally {
        isRunning = false
        progressLabel = ""
      }
    }
  }

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        startDiagnosticRun()
      } else {
        scope.launch {
          report =
            AudioDiagnosticTester.runDiagnostic(
              context = context,
              profileOverride = selectedProfile,
            )
        }
      }
    }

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
        )
        .testTag("audio_diagnostic_card"),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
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
          text = "মাইক ও অডিও সোর্স টেস্ট",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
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
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text =
          "এক-ট্যাপে মাইক্রোফোন ভলিউম (dBFS), ইনকামিং ভয়েস স্পষ্টতা এবং Tecno, Samsung ও Realme ফোনের সেরা অডিও সোর্স যাচাই করুন।",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      // Brand profile selector for Tecno, Samsung, and Realme
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        DeviceAudioProfile.supportedBrands.forEach { profile ->
          val isSelected = selectedProfile == profile
          val isThisDevice = detectedProfile == profile
          FilterChip(
            selected = isSelected,
            onClick = { selectedProfile = profile },
            leadingIcon =
              if (isThisDevice) {
                {
                  Icon(
                    imageVector = Icons.Rounded.PhoneAndroid,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                  )
                }
              } else null,
            label = {
              Text(
                text = if (isThisDevice) "${profile.displayName} (এই ফোন)" else profile.displayName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
              )
            },
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = CyanContainer,
                selectedLabelColor = CyanSecondary,
                selectedLeadingIconColor = CyanSecondary,
              ),
            modifier =
              Modifier
                .minimumInteractiveComponentSize()
                .testTag("audio_brand_chip_${profile.id}"),
          )
        }
      }

      Surface(
        color = MidnightNavy.copy(alpha = 0.72f),
        shape = RoundedCornerShape(10.dp),
        modifier =
          Modifier
            .fillMaxWidth()
            .border(1.dp, SlateBorder.copy(alpha = 0.75f), RoundedCornerShape(10.dp)),
      ) {
        Column(
          modifier = Modifier.padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "${selectedProfile.displayName} (${selectedProfile.osLabel}) • ${selectedProfile.recommendedSourceHint}",
            style = MaterialTheme.typography.labelSmall,
            color = CyanSecondary,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = selectedProfile.incomingVoiceTipBn,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "ব্যাকগ্রাউন্ড টিপ: ${selectedProfile.backgroundTipBn}",
            style = MaterialTheme.typography.labelSmall,
            color = EmeraldBright.copy(alpha = 0.85f),
          )
        }
      }

      Button(
        onClick = {
          val hasMic =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED
          if (hasMic) {
            startDiagnosticRun()
          } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
          }
        },
        enabled = !isRunning,
        modifier =
          Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("run_audio_diagnostic_button"),
        shape = RoundedCornerShape(12.dp),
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
        // 3-metric clarity & volume summary strip
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DiagnosticMetricTile(
            label = "মাইক ভলিউম",
            value = "${currentReport.bestMicVolumePercent}%",
            subValue = "${currentReport.bestRmsDb} dBFS",
            accent =
              when {
                currentReport.bestMicVolumePercent >= 50 -> EmeraldBright
                currentReport.bestMicVolumePercent >= 25 -> AmberWarning
                else -> CoralError
              },
            modifier = Modifier.weight(1f),
          )
          DiagnosticMetricTile(
            label = "ভয়েস স্পষ্টতা",
            value = currentReport.overallClarity.labelBn,
            subValue = currentReport.deviceProfile.displayName,
            accent =
              when (currentReport.overallClarity) {
                VoiceClarityGrade.EXCELLENT, VoiceClarityGrade.GOOD -> EmeraldBright
                VoiceClarityGrade.LOW, VoiceClarityGrade.CLIPPING -> AmberWarning
                VoiceClarityGrade.NOT_IN_CALL -> CyanSecondary
                VoiceClarityGrade.SILENT, VoiceClarityGrade.BLOCKED -> CoralError
              },
            modifier = Modifier.weight(1f),
          )
          DiagnosticMetricTile(
            label = "সেরা সোর্স",
            value = compactSourceName(currentReport.bestWorkingSource),
            subValue = if (currentReport.isAccessibilityBound) "লাইভ ✓" else "অপেক্ষমাণ",
            accent = if (currentReport.bestWorkingSource != null) EmeraldBright else AmberWarning,
            modifier = Modifier.weight(1f),
          )
        }

        val lastTestedLabel =
          remember(currentReport.timestampMs) {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(currentReport.timestampMs))
          }

        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DiagnosticChip(
            label = "মোড: ${currentReport.audioModeLabel}",
            bgColor = CyanContainer.copy(alpha = 0.7f),
            fgColor = CyanSecondary,
          )
          DiagnosticChip(
            label = "টেস্ট: $lastTestedLabel",
            bgColor = MidnightNavy.copy(alpha = 0.8f),
            fgColor = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          DiagnosticChip(
            label =
              when {
                currentReport.isAccessibilityBound -> "Accessibility: লাইভ"
                currentReport.isAccessibilityListedInSettings -> "Accessibility: OS বন্ধ করেছে"
                else -> "Accessibility: বন্ধ"
              },
            bgColor =
              if (currentReport.isAccessibilityBound) EmeraldContainer.copy(alpha = 0.7f)
              else AmberContainer.copy(alpha = 0.7f),
            fgColor = if (currentReport.isAccessibilityBound) EmeraldBright else AmberWarning,
            icon = Icons.Rounded.AccessibilityNew,
          )
        }

        if (currentReport.results.isNotEmpty()) {
          val orderedResults =
            remember(currentReport.results) {
              currentReport.results.sortedWith(
                compareBy<AudioSourceProbeResult> {
                  when (it.status) {
                    AudioSourceProbeStatus.WORKING -> 0
                    AudioSourceProbeStatus.LOW_SIGNAL -> 1
                    AudioSourceProbeStatus.REQUIRES_ACTIVE_CALL -> 2
                    AudioSourceProbeStatus.SILENCED_BY_OS -> 3
                    AudioSourceProbeStatus.BLOCKED -> 4
                  }
                }.thenByDescending { it.rmsDb }
              )
            }
          val maxPeak = orderedResults.maxOfOrNull { it.peakAmplitude }.orEmptyOrOne()

          Surface(
            color = MidnightNavy,
            shape = RoundedCornerShape(12.dp),
            modifier =
              Modifier
                .fillMaxWidth()
                .border(1.dp, SlateBorder, RoundedCornerShape(12.dp)),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              orderedResults.forEach { entry ->
                ProbeResultRow(
                  entry = entry,
                  isBest = entry.label == currentReport.bestWorkingSource,
                  maxPeak = maxPeak,
                )
              }
            }
          }
        }

        val isHealthy = currentReport.bestWorkingSource != null && currentReport.isAccessibilityBound
        Surface(
          color =
            if (isHealthy) EmeraldContainer.copy(alpha = 0.35f)
            else AmberContainer.copy(alpha = 0.45f),
          shape = RoundedCornerShape(12.dp),
          modifier =
            Modifier
              .fillMaxWidth()
              .border(
                width = 1.dp,
                color =
                  if (isHealthy) EmeraldPrimary.copy(alpha = 0.4f)
                  else AmberWarning.copy(alpha = 0.4f),
                shape = RoundedCornerShape(12.dp),
              ),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = if (isHealthy) Icons.Rounded.Verified else Icons.Rounded.WarningAmber,
              contentDescription = null,
              tint = if (isHealthy) EmeraldBright else AmberWarning,
              modifier = Modifier.padding(top = 2.dp).size(18.dp),
            )
            Text(
              text = currentReport.summaryBn,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
          }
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

private fun Int?.orEmptyOrOne(): Int = (this ?: 0).coerceAtLeast(1)

private fun compactSourceName(raw: String?): String =
  when (raw) {
    "VOICE_COMMUNICATION" -> "VOICE_COMM"
    "VOICE_RECOGNITION" -> "VOICE_REC"
    null, "" -> "নেই"
    else -> raw
  }

@Composable
private fun DiagnosticMetricTile(
  label: String,
  value: String,
  subValue: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MidnightNavy.copy(alpha = 0.85f),
    shape = RoundedCornerShape(10.dp),
    modifier = modifier.border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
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
        style = MaterialTheme.typography.titleSmall,
        color = accent,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = subValue,
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun DiagnosticChip(
  label: String,
  bgColor: Color,
  fgColor: Color,
  icon: ImageVector? = null,
) {
  Surface(
    color = bgColor,
    shape = RoundedCornerShape(50),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = fgColor,
          modifier = Modifier.size(13.dp),
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = fgColor,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ProbeResultRow(
  entry: AudioSourceProbeResult,
  isBest: Boolean,
  maxPeak: Int,
) {
  val (icon, tint, bg) =
    when (entry.status) {
      AudioSourceProbeStatus.WORKING ->
        Triple(Icons.Rounded.CheckCircle, EmeraldBright, EmeraldContainer.copy(alpha = if (isBest) 0.42f else 0.24f))
      AudioSourceProbeStatus.LOW_SIGNAL ->
        Triple(Icons.Rounded.WarningAmber, AmberWarning, AmberContainer.copy(alpha = 0.24f))
      AudioSourceProbeStatus.REQUIRES_ACTIVE_CALL ->
        Triple(Icons.Rounded.Call, CyanSecondary, CyanContainer.copy(alpha = 0.28f))
      AudioSourceProbeStatus.SILENCED_BY_OS,
      AudioSourceProbeStatus.BLOCKED ->
        Triple(Icons.Rounded.ErrorOutline, CoralError, CoralContainer.copy(alpha = 0.28f))
    }

  val showBar =
    entry.status == AudioSourceProbeStatus.WORKING || entry.status == AudioSourceProbeStatus.LOW_SIGNAL
  val barFraction =
    if (showBar) (entry.volumePercent.toFloat() / 100f).coerceIn(0.06f, 1f)
      .let { volFrac ->
        val peakFrac = (entry.peakAmplitude.toFloat() / maxPeak.toFloat()).coerceIn(0.06f, 1f)
        ((volFrac * 0.65f) + (peakFrac * 0.35f)).coerceIn(0.06f, 1f)
      }
    else 0f

  Surface(
    color = bg,
    shape = RoundedCornerShape(10.dp),
    modifier =
      Modifier
        .fillMaxWidth()
        .then(
          if (isBest) {
            Modifier.border(1.dp, EmeraldBright.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
          } else if (entry.status == AudioSourceProbeStatus.REQUIRES_ACTIVE_CALL) {
            Modifier.border(1.dp, CyanSecondary.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
          } else {
            Modifier
          }
        ),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = entry.status.name,
          tint = tint,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = entry.label,
          style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
          color = MaterialTheme.colorScheme.onSurface,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          softWrap = false,
        )
        if (isBest) {
          Surface(
            color = EmeraldPrimary,
            shape = RoundedCornerShape(50),
          ) {
            Text(
              text = "সেরা ✓",
              style = MaterialTheme.typography.labelSmall,
              color = MidnightNavy,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }
        } else if (showBar) {
          Text(
            text = "${entry.volumePercent}% • ${entry.rmsDb} dBFS",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = tint,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }

      if (showBar) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 26.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text =
              if (entry.clippingPercent > 0) "${entry.clarityGrade.labelBn} • ক্লিপ ${entry.clippingPercent}%"
              else if (entry.snrDb > 0) "${entry.clarityGrade.labelBn} • SNR +${entry.snrDb}dB"
              else entry.clarityGrade.labelBn,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
          )
          LinearProgressIndicator(
            progress = { barFraction },
            modifier =
              Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = tint,
            trackColor = MidnightNavy.copy(alpha = 0.65f),
          )
          Text(
            text = if (isBest) "${entry.volumePercent}% • ${entry.rmsDb} dB" else "pk ${entry.peakAmplitude}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = if (isBest) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (isBest) FontWeight.Bold else FontWeight.Normal,
          )
        }
      } else {
        Text(
          text = entry.detailBn,
          style = MaterialTheme.typography.labelSmall,
          color = tint,
          modifier = Modifier.padding(start = 26.dp),
        )
      }
    }
  }
}
