package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PhoneCallback
import androidx.compose.material.icons.rounded.PhoneForwarded
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.CallDirectionFilter
import com.example.model.CallRecordingFilterConfig
import com.example.model.ContactFilterMode
import com.example.ui.security.AppLockController
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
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

private val MIN_DURATION_OPTIONS = listOf(0, 5, 10, 15, 30)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartRecordingRulesCard(
  minDurationSeconds: Int,
  onSelectMinDuration: (Int) -> Unit,
  skipSilentRecordings: Boolean = false,
  onToggleSkipSilentRecordings: (Boolean) -> Unit = {},
  callFilterConfig: CallRecordingFilterConfig = CallRecordingFilterConfig(),
  onSelectDirectionFilter: (CallDirectionFilter) -> Unit = {},
  onSelectContactFilterMode: (ContactFilterMode) -> Unit = {},
  onAddFilteredNumber: (String) -> Unit = {},
  onRemoveFilteredNumber: (String) -> Unit = {},
  onClearFilteredNumbers: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var customInput by remember(minDurationSeconds) {
    mutableStateOf(if (minDurationSeconds > 0) minDurationSeconds.toString() else "")
  }
  var numberInput by remember { mutableStateOf("") }
  val isCustomActive = minDurationSeconds > 0 && minDurationSeconds !in MIN_DURATION_OPTIONS

  val applyCustomValue: () -> Unit = {
    val parsed = customInput.trim().toIntOrNull()?.coerceIn(0, 120) ?: 0
    customInput = if (parsed > 0) parsed.toString() else ""
    onSelectMinDuration(parsed)
  }

  val submitFilterNumber: () -> Unit = {
    val candidate = numberInput.trim()
    if (candidate.isNotEmpty()) {
      onAddFilteredNumber(candidate)
      numberInput = ""
    }
  }

  val contactPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        try {
          context.contentResolver
            .query(
              uri,
              arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
              null,
              null,
              null,
            )
            ?.use { cursor ->
              if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (idx >= 0) {
                  val pickedNumber = cursor.getString(idx)?.trim().orEmpty()
                  if (pickedNumber.isNotEmpty()) {
                    onAddFilteredNumber(pickedNumber)
                  }
                }
              }
            }
        } catch (_: Exception) {}
      }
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
            text = "স্মার্ট রেকর্ডিং ও ফিল্টারিং রুল",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (minDurationSeconds > 0) {
                "${minDurationSeconds} সেকেন্ডের কম স্থায়ী কল অটো-বাদ ও কিউ থেকে পরিষ্কার হবে (ম্যানুয়াল বাদে)"
              } else {
                "ছোট কল, নীরব অডিও ও নির্দিষ্ট কল ফিল্টার করে অপ্রয়োজনীয় ডাটাবেজ রাইট কমান"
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

      HorizontalDivider(color = SlateBorder.copy(alpha = 0.7f))

      // Call Direction & Contact Number Filtering Section
      Column(
        modifier = Modifier.fillMaxWidth().testTag("call_filter_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Surface(
            color = if (callFilterConfig.hasActiveFilter) EmeraldContainer else SlateElevated,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.size(36.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.FilterList,
              contentDescription = null,
              tint =
                if (callFilterConfig.hasActiveFilter) EmeraldBright
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(8.dp),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "কল ফিল্টার (ইনকামিং / আউটগোয়িং / নম্বর)",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "ফিল্টারকৃত কল রেকর্ড বা Firestore-এ আপলোড হবে না (ম্যানুয়াল ভয়েস নোট বাদে)",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Surface(
            color =
              if (callFilterConfig.hasActiveFilter) EmeraldContainer.copy(alpha = 0.8f)
              else SlateElevated,
            shape = RoundedCornerShape(50),
          ) {
            Text(
              text = callFilterConfig.summaryBadgeBn(),
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color =
                if (callFilterConfig.hasActiveFilter) EmeraldBright
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }

        // Direction Filter Chips
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          CallDirectionFilter.entries.forEach { dir ->
            val selected = callFilterConfig.directionFilter == dir
            val icon =
              when (dir) {
                CallDirectionFilter.ALL -> Icons.Rounded.PhoneInTalk
                CallDirectionFilter.INCOMING_ONLY -> Icons.Rounded.PhoneCallback
                CallDirectionFilter.OUTGOING_ONLY -> Icons.Rounded.PhoneForwarded
              }
            FilterChip(
              selected = selected,
              onClick = { onSelectDirectionFilter(dir) },
              leadingIcon = {
                Icon(
                  imageVector = icon,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              },
              label = {
                Text(
                  text = dir.labelBn,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = EmeraldContainer,
                  selectedLabelColor = EmeraldBright,
                  selectedLeadingIconColor = EmeraldBright,
                ),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("call_direction_filter_${dir.name.lowercase()}"),
            )
          }
        }

        // Contact Filter Mode Chips
        Text(
          text = "নম্বর ভিত্তিক ফিল্টার",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ContactFilterMode.entries.forEach { mode ->
            val selected = callFilterConfig.contactFilterMode == mode
            FilterChip(
              selected = selected,
              onClick = { onSelectContactFilterMode(mode) },
              label = {
                Text(
                  text = mode.labelBn,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = CyanContainer,
                  selectedLabelColor = CyanSecondary,
                ),
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .testTag("contact_filter_mode_${mode.name.lowercase()}"),
            )
          }
        }

        // Specific Number Allowlist / Blocklist Editor
        AnimatedVisibility(
          visible = callFilterConfig.contactFilterMode != ContactFilterMode.ALL_NUMBERS,
          enter = fadeIn() + expandVertically(),
          exit = fadeOut() + shrinkVertically(),
        ) {
          Surface(
            color = SlateElevated.copy(alpha = 0.72f),
            shape = MaterialTheme.shapes.medium,
            modifier =
              Modifier.fillMaxWidth()
                .border(1.dp, SlateBorder, MaterialTheme.shapes.medium),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = callFilterConfig.contactFilterMode.helperBn,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              if (callFilterConfig.contactFilterMode == ContactFilterMode.ONLY_LISTED &&
                callFilterConfig.targetNumbers.isEmpty()
              ) {
                Surface(
                  color = AmberContainer.copy(alpha = 0.5f),
                  shape = MaterialTheme.shapes.small,
                  modifier =
                    Modifier.fillMaxWidth()
                      .border(1.dp, AmberWarning.copy(alpha = 0.45f), MaterialTheme.shapes.small),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.WarningAmber,
                      contentDescription = null,
                      tint = AmberWarning,
                      modifier = Modifier.size(16.dp),
                    )
                    Text(
                      text = "কোনো নম্বর যোগ করা হয়নি — কমপক্ষে ১টি নম্বর যোগ না করা পর্যন্ত অটো-রেকর্ড স্কিপ হবে",
                      style = MaterialTheme.typography.labelSmall,
                      color = AmberWarning,
                    )
                  }
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                OutlinedTextField(
                  value = numberInput,
                  onValueChange = { raw ->
                    numberInput = raw.filter { it.isDigit() || it in "+- ()" }.take(24)
                  },
                  label = { Text("ফোন নম্বর") },
                  placeholder = { Text("017XXXXXXXX") },
                  singleLine = true,
                  keyboardOptions =
                    KeyboardOptions(
                      keyboardType = KeyboardType.Phone,
                      imeAction = ImeAction.Done,
                    ),
                  keyboardActions = KeyboardActions(onDone = { submitFilterNumber() }),
                  modifier = Modifier.weight(1f).testTag("filter_contact_number_input"),
                  colors =
                    OutlinedTextFieldDefaults.colors(
                      focusedBorderColor = CyanSecondary,
                      unfocusedBorderColor = SlateBorder,
                      focusedContainerColor = SlateCard,
                      unfocusedContainerColor = SlateCard,
                    ),
                )
                IconButton(
                  onClick = {
                    try {
                      AppLockController.suppressNextBackgroundLock()
                      val pickIntent =
                        Intent(
                          Intent.ACTION_PICK,
                          ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        )
                      contactPickerLauncher.launch(pickIntent)
                    } catch (_: Exception) {}
                  },
                  modifier = Modifier.testTag("pick_filter_contact_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Contacts,
                    contentDescription = "কন্টাক্ট থেকে নম্বর বাছাই করুন",
                    tint = CyanSecondary,
                  )
                }
                Button(
                  onClick = submitFilterNumber,
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = CyanSecondary,
                      contentColor = MidnightNavy,
                    ),
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                  modifier =
                    Modifier.minimumInteractiveComponentSize()
                      .testTag("add_filter_contact_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(3.dp))
                  Text("যোগ", fontWeight = FontWeight.Bold)
                }
              }

              Text(
                text = "+880 ও 017... উভয় ফরম্যাট স্বয়ংক্রিয়ভাবে ম্যাচ হবে",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )

              if (callFilterConfig.targetNumbers.isNotEmpty()) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "তালিকাভুক্ত নম্বর (${callFilterConfig.targetNumbers.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  if (callFilterConfig.targetNumbers.size >= 2) {
                    TextButton(
                      onClick = onClearFilteredNumbers,
                      modifier =
                        Modifier.minimumInteractiveComponentSize()
                          .testTag("clear_filter_contacts_button"),
                    ) {
                      Text("সব মুছুন", color = AmberWarning)
                    }
                  }
                }

                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  callFilterConfig.targetNumbers.forEach { num ->
                    InputChip(
                      selected = true,
                      onClick = { onRemoveFilteredNumber(num) },
                      label = {
                        Text(
                          text = num,
                          style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                        )
                      },
                      trailingIcon = {
                        Icon(
                          imageVector = Icons.Rounded.Close,
                          contentDescription = "$num সরান",
                          modifier = Modifier.size(16.dp),
                        )
                      },
                      colors =
                        InputChipDefaults.inputChipColors(
                          selectedContainerColor = SlateCard,
                          selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                          selectedTrailingIconColor = AmberWarning,
                        ),
                      modifier =
                        Modifier.minimumInteractiveComponentSize()
                          .testTag("filter_number_chip_${num.filter { it.isDigit() }.takeLast(6)}"),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
