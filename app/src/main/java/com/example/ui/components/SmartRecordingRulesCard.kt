package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated

private val MIN_DURATION_OPTIONS = listOf(0, 5, 10, 15, 30)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartRecordingRulesCard(
  minDurationSeconds: Int,
  onSelectMinDuration: (Int) -> Unit,
  skipSilentRecordings: Boolean = false,
  onToggleSkipSilentRecordings: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var customInput by remember(minDurationSeconds) {
    mutableStateOf(if (minDurationSeconds > 0) minDurationSeconds.toString() else "")
  }
  val isCustomActive = minDurationSeconds > 0 && minDurationSeconds !in MIN_DURATION_OPTIONS

  val applyCustomValue: () -> Unit = {
    val parsed = customInput.trim().toIntOrNull()?.coerceIn(0, 120) ?: 0
    customInput = if (parsed > 0) parsed.toString() else ""
    onSelectMinDuration(parsed)
  }

  Card(
    modifier =
      modifier
        .fillMaxWidth()
        .border(1.dp, SlateBorder, MaterialTheme.shapes.large)
        .testTag("smart_recording_rules_card"),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = SlateCard),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = CyanContainer,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.size(38.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Timer,
            contentDescription = null,
            tint = CyanSecondary,
            modifier = Modifier.padding(8.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "স্মার্ট রেকর্ডিং রুল",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (minDurationSeconds > 0) {
                "${minDurationSeconds} সেকেন্ডের কম স্থায়ী কল অটো-বাদ ও কিউ থেকে পরিষ্কার হবে (ম্যানুয়াল বাদে)"
              } else {
                "সব কল সংরক্ষিত হচ্ছে — ছোট কল বাদ দিতে প্রিসেট বা কাস্টম সেকেন্ড দিন"
              },
            style = MaterialTheme.typography.bodySmall,
            color = if (isCustomActive) CyanSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MIN_DURATION_OPTIONS.forEach { seconds ->
          val selected = minDurationSeconds == seconds
          val label = if (seconds == 0) "সব সেভ" else "${seconds} সে."
          FilterChip(
            selected = selected,
            onClick = { onSelectMinDuration(seconds) },
            label = {
              Text(
                text = label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
              )
            },
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = EmeraldContainer,
                selectedLabelColor = EmeraldBright,
              ),
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("min_duration_chip_$seconds"),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = customInput,
          onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(3)
            val clamped = digits.toIntOrNull()?.coerceAtMost(120)?.toString() ?: ""
            customInput = if (digits.isEmpty()) "" else clamped
          },
          label = { Text("কাস্টম সেকেন্ড (০–১২০)") },
          placeholder = { Text("যেমন: 7") },
          singleLine = true,
          keyboardOptions =
            KeyboardOptions(
              keyboardType = KeyboardType.Number,
              imeAction = ImeAction.Done,
            ),
          keyboardActions = KeyboardActions(onDone = { applyCustomValue() }),
          modifier = Modifier.weight(1f).testTag("custom_min_duration_input"),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = EmeraldPrimary,
              unfocusedBorderColor = SlateBorder,
              focusedContainerColor = SlateElevated,
              unfocusedContainerColor = SlateElevated,
            ),
        )
        Button(
          onClick = applyCustomValue,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = EmeraldPrimary,
              contentColor = MidnightNavy,
            ),
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("save_custom_min_duration_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = " সেট",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      HorizontalDivider(color = SlateBorder.copy(alpha = 0.7f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = if (skipSilentRecordings) EmeraldContainer else SlateElevated,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.size(36.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.VolumeOff,
            contentDescription = null,
            tint = if (skipSilentRecordings) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(8.dp),
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "নীরব / OS-মিউট রেকর্ডিং অটো-বাদ",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Android/VoIP-এ মাইক মিউট থাকলে শূন্য-অডিও ফাইল সেভ ও আপলোড হবে না",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = skipSilentRecordings,
          onCheckedChange = onToggleSkipSilentRecordings,
          modifier = Modifier.testTag("skip_silent_recordings_switch"),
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
