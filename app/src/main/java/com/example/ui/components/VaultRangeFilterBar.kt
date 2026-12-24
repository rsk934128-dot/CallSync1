package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallRecording
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard
import com.example.ui.theme.SlateElevated
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class DurationRangePreset(val labelBn: String) {
  ALL("সব সময়"),
  SHORT("< ৩০ সেঃ"),
  MEDIUM("৩০সে – ২মি"),
  LONG("২ – ৫ মিঃ"),
  EXTENDED("৫+ মিঃ"),
  CUSTOM("কাস্টম (সেঃ)"),
}

enum class DateRangePreset(val labelBn: String) {
  ALL("সব তারিখ"),
  TODAY("আজ"),
  LAST_7("গত ৭ দিন"),
  LAST_30("গত ৩০ দিন"),
  CUSTOM("নির্দিষ্ট তারিখ"),
}

data class VaultRangeFilterState(
  val durationPreset: DurationRangePreset = DurationRangePreset.ALL,
  val minDurationText: String = "",
  val maxDurationText: String = "",
  val datePreset: DateRangePreset = DateRangePreset.ALL,
  val customStartUtcMillis: Long? = null,
  val customEndUtcMillis: Long? = null,
) {
  val hasDurationFilter: Boolean
    get() {
      val (minSec, maxSec) = resolveDurationBoundsSec(this)
      return minSec != null || maxSec != null
    }

  val hasDateFilter: Boolean
    get() {
      val (startMs, endMs) = resolveDateBoundsMs(this)
      return startMs != null || endMs != null
    }

  val hasAnyRangeFilter: Boolean
    get() = hasDurationFilter || hasDateFilter
}

fun resolveDurationBoundsSec(state: VaultRangeFilterState): Pair<Long?, Long?> =
  when (state.durationPreset) {
    DurationRangePreset.ALL -> null to null
    DurationRangePreset.SHORT -> 0L to 29L
    DurationRangePreset.MEDIUM -> 30L to 120L
    DurationRangePreset.LONG -> 121L to 300L
    DurationRangePreset.EXTENDED -> 301L to null
    DurationRangePreset.CUSTOM -> {
      val rawMin = state.minDurationText.trim().toLongOrNull()?.coerceAtLeast(0L)
      val rawMax = state.maxDurationText.trim().toLongOrNull()?.coerceAtLeast(0L)
      if (rawMin != null && rawMax != null && rawMin > rawMax) {
        rawMax to rawMin
      } else {
        rawMin to rawMax
      }
    }
  }

fun utcDateMillisToLocalDayBound(utcMidnightMillis: Long, endOfDay: Boolean): Long {
  val utcCal =
    Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      timeInMillis = utcMidnightMillis
    }
  val localCal =
    Calendar.getInstance().apply {
      set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
      set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
      set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
      if (endOfDay) {
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
      } else {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }
    }
  return localCal.timeInMillis
}

fun resolveDateBoundsMs(state: VaultRangeFilterState): Pair<Long?, Long?> {
  val endOfToday =
    Calendar.getInstance().apply {
      set(Calendar.HOUR_OF_DAY, 23)
      set(Calendar.MINUTE, 59)
      set(Calendar.SECOND, 59)
      set(Calendar.MILLISECOND, 999)
    }.timeInMillis

  return when (state.datePreset) {
    DateRangePreset.ALL -> null to null
    DateRangePreset.TODAY -> {
      val start =
        Calendar.getInstance().apply {
          set(Calendar.HOUR_OF_DAY, 0)
          set(Calendar.MINUTE, 0)
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
        }.timeInMillis
      start to endOfToday
    }
    DateRangePreset.LAST_7 -> {
      val start =
        Calendar.getInstance().apply {
          add(Calendar.DAY_OF_YEAR, -6)
          set(Calendar.HOUR_OF_DAY, 0)
          set(Calendar.MINUTE, 0)
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
        }.timeInMillis
      start to endOfToday
    }
    DateRangePreset.LAST_30 -> {
      val start =
        Calendar.getInstance().apply {
          add(Calendar.DAY_OF_YEAR, -29)
          set(Calendar.HOUR_OF_DAY, 0)
          set(Calendar.MINUTE, 0)
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
        }.timeInMillis
      start to endOfToday
    }
    DateRangePreset.CUSTOM -> {
      val startUtc = state.customStartUtcMillis
      val endUtc = state.customEndUtcMillis
      val orderedStart =
        if (startUtc != null && endUtc != null && startUtc > endUtc) endUtc else startUtc
      val orderedEnd =
        if (startUtc != null && endUtc != null && startUtc > endUtc) startUtc else endUtc
      val minMs = orderedStart?.let { utcDateMillisToLocalDayBound(it, endOfDay = false) }
      val maxMs = orderedEnd?.let { utcDateMillisToLocalDayBound(it, endOfDay = true) }
      minMs to maxMs
    }
  }
}

fun matchesVaultRangeFilter(recording: CallRecording, state: VaultRangeFilterState): Boolean {
  val (minSec, maxSec) = resolveDurationBoundsSec(state)
  if (minSec != null || maxSec != null) {
    val dur = recording.durationSeconds.coerceAtLeast(0L)
    if (minSec != null && dur < minSec) return false
    if (maxSec != null && dur > maxSec) return false
  }

  val (minDateMs, maxDateMs) = resolveDateBoundsMs(state)
  if (minDateMs != null || maxDateMs != null) {
    val createdMs =
      recording.createdAt?.toDate()?.time
        ?: recording.updatedAt?.toDate()?.time
        ?: return false
    if (minDateMs != null && createdMs < minDateMs) return false
    if (maxDateMs != null && createdMs > maxDateMs) return false
  }
  return true
}

private fun formatUtcDayLabel(utcMidnightMillis: Long?): String {
  if (utcMidnightMillis == null) return "বাছুন"
  val localStart = utcDateMillisToLocalDayBound(utcMidnightMillis, endOfDay = false)
  val fmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
  return fmt.format(Date(localStart))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultRangeFilterBar(
  state: VaultRangeFilterState,
  onStateChange: (VaultRangeFilterState) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showStartPicker by remember { mutableStateOf(false) }
  var showEndPicker by remember { mutableStateOf(false) }
  val isAnyActive = state.hasAnyRangeFilter

  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.medium,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          1.dp,
          if (isAnyActive) EmeraldPrimary.copy(alpha = 0.5f) else SlateBorder,
          MaterialTheme.shapes.medium,
        )
        .testTag("vault_range_filter_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = if (isAnyActive) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "সময়কাল ও তারিখ ফিল্টার",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (isAnyActive) EmeraldBright else MaterialTheme.colorScheme.onSurface,
          )
        }
        if (isAnyActive) {
          TextButton(
            onClick = { onStateChange(VaultRangeFilterState()) },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("reset_range_filters_button"),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = null,
              modifier = Modifier.size(14.dp),
              tint = CyanSecondary,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("রেঞ্জ রিসেট", style = MaterialTheme.typography.labelMedium, color = CyanSecondary)
          }
        }
      }

      // Duration range chips
      LazyRow(
        modifier = Modifier.fillMaxWidth().testTag("duration_filter_chips"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(DurationRangePreset.entries) { preset ->
          val isSelected = state.durationPreset == preset
          FilterChip(
            selected = isSelected,
            onClick = {
              onStateChange(
                if (preset == DurationRangePreset.CUSTOM) {
                  state.copy(durationPreset = DurationRangePreset.CUSTOM)
                } else {
                  state.copy(
                    durationPreset = preset,
                    minDurationText = "",
                    maxDurationText = "",
                  )
                }
              )
            },
            label = { Text(preset.labelBn) },
            modifier = Modifier.testTag("duration_preset_${preset.name.lowercase()}"),
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = EmeraldContainer,
                selectedLabelColor = EmeraldBright,
              ),
          )
        }
      }

      AnimatedVisibility(
        visible = state.durationPreset == DurationRangePreset.CUSTOM,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = state.minDurationText,
            onValueChange = { raw ->
              val digits = raw.filter { it.isDigit() }.take(6)
              onStateChange(
                state.copy(
                  durationPreset = DurationRangePreset.CUSTOM,
                  minDurationText = digits,
                )
              )
            },
            label = { Text("ন্যূনতম (সেঃ)") },
            placeholder = { Text("0") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f).testTag("min_duration_input"),
            shape = MaterialTheme.shapes.small,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )
          Text(
            text = "–",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = state.maxDurationText,
            onValueChange = { raw ->
              val digits = raw.filter { it.isDigit() }.take(6)
              onStateChange(
                state.copy(
                  durationPreset = DurationRangePreset.CUSTOM,
                  maxDurationText = digits,
                )
              )
            },
            label = { Text("সর্বোচ্চ (সেঃ)") },
            placeholder = { Text("যেকোনো") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f).testTag("max_duration_input"),
            shape = MaterialTheme.shapes.small,
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = EmeraldPrimary,
                unfocusedBorderColor = SlateBorder,
              ),
          )
        }
      }

      // Date range chips
      LazyRow(
        modifier = Modifier.fillMaxWidth().testTag("date_range_filter_chips"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(DateRangePreset.entries) { preset ->
          val isSelected = state.datePreset == preset
          FilterChip(
            selected = isSelected,
            onClick = {
              if (preset == DateRangePreset.CUSTOM) {
                onStateChange(state.copy(datePreset = DateRangePreset.CUSTOM))
                if (state.customStartUtcMillis == null) {
                  showStartPicker = true
                }
              } else {
                onStateChange(
                  state.copy(
                    datePreset = preset,
                    customStartUtcMillis = null,
                    customEndUtcMillis = null,
                  )
                )
              }
            },
            label = { Text(preset.labelBn) },
            modifier = Modifier.testTag("date_preset_${preset.name.lowercase()}"),
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = CyanContainer,
                selectedLabelColor = CyanSecondary,
              ),
          )
        }
      }

      AnimatedVisibility(
        visible = state.datePreset == DateRangePreset.CUSTOM,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(
            onClick = { showStartPicker = true },
            modifier =
              Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("date_from_picker_button"),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CalendarMonth,
              contentDescription = "শুরুর তারিখ বাছুন",
              modifier = Modifier.size(16.dp),
              tint = CyanSecondary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "শুরু: ${formatUtcDayLabel(state.customStartUtcMillis)}",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          OutlinedButton(
            onClick = { showEndPicker = true },
            modifier =
              Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .testTag("date_to_picker_button"),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CalendarMonth,
              contentDescription = "শেষের তারিখ বাছুন",
              modifier = Modifier.size(16.dp),
              tint = CyanSecondary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "শেষ: ${formatUtcDayLabel(state.customEndUtcMillis)}",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }
  }

  if (showStartPicker) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = state.customStartUtcMillis)
    DatePickerDialog(
      onDismissRequest = { showStartPicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            onStateChange(
              state.copy(
                datePreset = DateRangePreset.CUSTOM,
                customStartUtcMillis = pickerState.selectedDateMillis,
              )
            )
            showStartPicker = false
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_start_date_button"),
        ) {
          Text("নিশ্চিত করুন", color = EmeraldBright)
        }
      },
      dismissButton = {
        Row {
          if (state.customStartUtcMillis != null) {
            TextButton(
              onClick = {
                onStateChange(state.copy(customStartUtcMillis = null))
                showStartPicker = false
              },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Text("মুছুন")
            }
          }
          TextButton(
            onClick = { showStartPicker = false },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Text("বাতিল")
          }
        }
      },
      colors = DatePickerDefaults.colors(containerColor = SlateElevated),
    ) {
      DatePicker(
        state = pickerState,
        title = {
          Text(
            text = "শুরুর তারিখ নির্বাচন করুন",
            modifier = Modifier.padding(start = 24.dp, top = 16.dp),
          )
        },
        colors = DatePickerDefaults.colors(containerColor = SlateElevated),
      )
    }
  }

  if (showEndPicker) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = state.customEndUtcMillis)
    DatePickerDialog(
      onDismissRequest = { showEndPicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            onStateChange(
              state.copy(
                datePreset = DateRangePreset.CUSTOM,
                customEndUtcMillis = pickerState.selectedDateMillis,
              )
            )
            showEndPicker = false
          },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("confirm_end_date_button"),
        ) {
          Text("নিশ্চিত করুন", color = EmeraldBright)
        }
      },
      dismissButton = {
        Row {
          if (state.customEndUtcMillis != null) {
            TextButton(
              onClick = {
                onStateChange(state.copy(customEndUtcMillis = null))
                showEndPicker = false
              },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Text("মুছুন")
            }
          }
          TextButton(
            onClick = { showEndPicker = false },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Text("বাতিল")
          }
        }
      },
      colors = DatePickerDefaults.colors(containerColor = SlateElevated),
    ) {
      DatePicker(
        state = pickerState,
        title = {
          Text(
            text = "শেষের তারিখ নির্বাচন করুন",
            modifier = Modifier.padding(start = 24.dp, top = 16.dp),
          )
        },
        colors = DatePickerDefaults.colors(containerColor = SlateElevated),
      )
    }
  }
}
