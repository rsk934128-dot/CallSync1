package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CallRecording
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
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SearchFieldMode(val labelBn: String, val placeholderBn: String) {
  ALL("সব", "নাম, নম্বর বা নোট খুঁজুন..."),
  NAME("নাম", "কন্টাক্টের নাম লিখুন..."),
  PHONE("ফোন নম্বর", "ফোন নম্বর লিখুন (যেমন 017...)"),
}

/**
 * Strips punctuation/spaces and normalizes common country prefixes (+880 / 880) so searching
 * "01712345678" matches "+880 1712-345678" and vice-versa.
 */
fun normalizePhoneForSearch(raw: String): String {
  val digits = raw.filter { it.isDigit() }
  return when {
    digits.startsWith("880") && digits.length >= 11 -> "0" + digits.removePrefix("880")
    else -> digits
  }
}

fun matchesRealtimeSearch(
  item: CallRecording,
  resolvedDeviceName: String,
  rawQuery: String,
  mode: SearchFieldMode,
): Boolean {
  val tokens = rawQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
  if (tokens.isEmpty()) return true

  val rawPhoneLower = item.phoneNumber.lowercase()
  val rawPhoneDigits = item.phoneNumber.filter { it.isDigit() }
  val normalizedPhoneDigits = normalizePhoneForSearch(item.phoneNumber)
  val contactLower = item.contactName.lowercase()
  val notesLower = item.notes.lowercase()
  val fileLower = item.fileName.lowercase()
  val devLower = resolvedDeviceName.lowercase()

  return tokens.all { tok ->
    val tokRawDigits = tok.filter { it.isDigit() }
    val tokNormDigits = normalizePhoneForSearch(tok)
    val matchesPhone =
      rawPhoneLower.contains(tok) ||
        (tokRawDigits.length >= 2 && rawPhoneDigits.contains(tokRawDigits)) ||
        (tokNormDigits.length >= 2 && normalizedPhoneDigits.contains(tokNormDigits))
    val matchesName = contactLower.contains(tok)

    when (mode) {
      SearchFieldMode.NAME -> matchesName
      SearchFieldMode.PHONE -> matchesPhone
      SearchFieldMode.ALL ->
        matchesPhone ||
          matchesName ||
          notesLower.contains(tok) ||
          fileLower.contains(tok) ||
          devLower.contains(tok) ||
          item.tags.any { it.lowercase().contains(tok) }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RealtimeSearchFilterBar(
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  searchMode: SearchFieldMode,
  onSearchModeChange: (SearchFieldMode) -> Unit,
  rangeFilterState: VaultRangeFilterState,
  onRangeFilterStateChange: (VaultRangeFilterState) -> Unit,
  matchedCount: Int,
  totalCount: Int,
  isLiveRangeQueryLoading: Boolean,
  isLiveRangeQueryActive: Boolean,
  liveRangeQueryError: String?,
  isAlreadySavedSearch: Boolean,
  onSaveSearchQuery: (String) -> Unit,
  onClearAllFilters: () -> Unit,
  showAdvancedDrawer: Boolean,
  activeAdvancedFilterCount: Int,
  onToggleAdvancedDrawer: () -> Unit,
  hasAnyActiveFilter: Boolean,
  modifier: Modifier = Modifier,
) {
  var showStartPicker by remember { mutableStateOf(false) }
  var showEndPicker by remember { mutableStateOf(false) }
  val trimmedSearch = searchQuery.trim()

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    // Primary search input + advanced drawer toggle
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = {
          Text(
            text = searchMode.placeholderBn,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        leadingIcon = {
          Icon(
            imageVector =
              when (searchMode) {
                SearchFieldMode.NAME -> Icons.Rounded.Person
                SearchFieldMode.PHONE -> Icons.Rounded.Phone
                SearchFieldMode.ALL -> Icons.Rounded.Search
              },
            contentDescription = null,
            tint = if (trimmedSearch.isNotEmpty()) EmeraldBright else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              if (trimmedSearch.isNotEmpty()) {
                IconButton(
                  onClick = { onSaveSearchQuery(trimmedSearch) },
                  modifier =
                    Modifier.minimumInteractiveComponentSize().testTag("save_search_query_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.BookmarkAdd,
                    contentDescription = "সার্চ সংরক্ষণ করুন",
                    tint = if (isAlreadySavedSearch) CyanSecondary else EmeraldBright,
                  )
                }
              }
              IconButton(
                onClick = { onSearchQueryChange("") },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_search_button"),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = "সার্চ মুছুন")
              }
            }
          }
        },
        keyboardOptions =
          KeyboardOptions(
            keyboardType =
              if (searchMode == SearchFieldMode.PHONE) KeyboardType.Phone
              else KeyboardType.Text,
            imeAction = ImeAction.Search,
          ),
        keyboardActions =
          KeyboardActions(
            onSearch = {
              if (trimmedSearch.isNotEmpty()) {
                onSaveSearchQuery(trimmedSearch)
              }
            },
          ),
        singleLine = true,
        modifier = Modifier.weight(1f).testTag("recordings_search_input"),
        shape = MaterialTheme.shapes.medium,
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EmeraldPrimary,
            unfocusedBorderColor = SlateBorder,
            focusedContainerColor = SlateCard,
            unfocusedContainerColor = SlateCard,
          ),
      )

      Surface(
        color =
          if (showAdvancedDrawer || activeAdvancedFilterCount > 0) EmeraldContainer
          else SlateCard,
        shape = MaterialTheme.shapes.medium,
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .border(
              1.dp,
              if (showAdvancedDrawer || activeAdvancedFilterCount > 0) EmeraldBright
              else SlateBorder,
              MaterialTheme.shapes.medium,
            )
            .clip(MaterialTheme.shapes.medium)
            .clickable { onToggleAdvancedDrawer() }
            .testTag("toggle_filters_drawer_button"),
      ) {
        Box(
          modifier = Modifier.size(52.dp),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.Tune,
            contentDescription = "অতিরিক্ত ফিল্টার ও এক্সপোর্ট অপশন",
            tint =
              if (showAdvancedDrawer || activeAdvancedFilterCount > 0) EmeraldBright
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (activeAdvancedFilterCount > 0) {
            Box(
              modifier =
                Modifier.align(Alignment.TopEnd)
                  .padding(6.dp)
                  .size(16.dp)
                  .clip(CircleShape)
                  .background(EmeraldPrimary),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = activeAdvancedFilterCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MidnightNavy,
              )
            }
          }
        }
      }
    }

    // Inline search target chips (All / Name / Phone) + Date range quick chips
    LazyRow(
      modifier = Modifier.fillMaxWidth().testTag("realtime_search_filter_chips"),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      items(SearchFieldMode.entries) { mode ->
        FilterChip(
          selected = searchMode == mode,
          onClick = { onSearchModeChange(mode) },
          label = { Text(mode.labelBn) },
          leadingIcon = {
            Icon(
              imageVector =
                when (mode) {
                  SearchFieldMode.ALL -> Icons.Rounded.Search
                  SearchFieldMode.NAME -> Icons.Rounded.Person
                  SearchFieldMode.PHONE -> Icons.Rounded.Phone
                },
              contentDescription = null,
              modifier = Modifier.size(15.dp),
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
              .testTag("search_mode_${mode.name.lowercase()}_chip"),
        )
      }

      item(key = "divider_dot") {
        Text(
          text = "•",
          color = SlateBorder,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.padding(horizontal = 2.dp),
        )
      }

      items(DateRangePreset.entries) { preset ->
        val selected = rangeFilterState.datePreset == preset
        FilterChip(
          selected = selected,
          onClick = {
            if (preset == DateRangePreset.CUSTOM) {
              onRangeFilterStateChange(rangeFilterState.copy(datePreset = DateRangePreset.CUSTOM))
              if (rangeFilterState.customStartUtcMillis == null) {
                showStartPicker = true
              }
            } else {
              onRangeFilterStateChange(
                rangeFilterState.copy(
                  datePreset = preset,
                  customStartUtcMillis = null,
                  customEndUtcMillis = null,
                )
              )
            }
          },
          leadingIcon =
            if (preset == DateRangePreset.CUSTOM) {
              {
                Icon(
                  imageVector = Icons.Rounded.CalendarMonth,
                  contentDescription = null,
                  modifier = Modifier.size(15.dp),
                )
              }
            } else {
              null
            },
          label = { Text(preset.labelBn) },
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = CyanContainer,
              selectedLabelColor = CyanSecondary,
              selectedLeadingIconColor = CyanSecondary,
            ),
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .testTag("inline_date_preset_${preset.name.lowercase()}_chip"),
        )
      }
    }

    // Inline custom date range buttons when CUSTOM date range is active
    AnimatedVisibility(
      visible = rangeFilterState.datePreset == DateRangePreset.CUSTOM,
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
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("inline_date_from_button"),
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
            text = "শুরু: ${formatInlineUtcDay(rangeFilterState.customStartUtcMillis)}",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        OutlinedButton(
          onClick = { showEndPicker = true },
          modifier =
            Modifier.weight(1f)
              .minimumInteractiveComponentSize()
              .testTag("inline_date_to_button"),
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
            text = "শেষ: ${formatInlineUtcDay(rangeFilterState.customEndUtcMillis)}",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }

    // Live Firestore match summary strip whenever any search/mode/date filter is active
    AnimatedVisibility(
      visible =
        hasAnyActiveFilter ||
          isLiveRangeQueryLoading ||
          isLiveRangeQueryActive ||
          liveRangeQueryError != null ||
          searchMode != SearchFieldMode.ALL,
      enter = fadeIn() + expandVertically(),
      exit = fadeOut() + shrinkVertically(),
    ) {
      Surface(
        color = SlateCard.copy(alpha = 0.9f),
        shape = MaterialTheme.shapes.small,
        modifier =
          Modifier.fillMaxWidth()
            .border(
              1.dp,
              if (liveRangeQueryError != null) CoralError.copy(alpha = 0.5f)
              else EmeraldPrimary.copy(alpha = 0.35f),
              MaterialTheme.shapes.small,
            )
            .testTag("realtime_search_summary_strip"),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.Center,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              if (isLiveRangeQueryLoading) {
                CircularProgressIndicator(
                  modifier = Modifier.size(13.dp),
                  strokeWidth = 2.dp,
                  color = CyanSecondary,
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.CloudDone,
                  contentDescription = null,
                  tint = if (isLiveRangeQueryActive) CyanSecondary else EmeraldBright,
                  modifier = Modifier.size(14.dp),
                )
              }
              Text(
                text =
                  when {
                    isLiveRangeQueryLoading -> "Firestore থেকে তারিখ অনুযায়ী খোঁজা হচ্ছে..."
                    isLiveRangeQueryActive ->
                      "Firestore লাইভ রেঞ্জ: ${matchedCount}টি কল মিলেছে"
                    else ->
                      "মিল পাওয়া গেছে: ${matchedCount}টি (মোট ${totalCount}টি)"
                  },
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                color = if (isLiveRangeQueryActive) CyanSecondary else EmeraldBright,
              )
            }

            if (hasAnyActiveFilter || searchMode != SearchFieldMode.ALL) {
              TextButton(
                onClick = onClearAllFilters,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier =
                  Modifier.minimumInteractiveComponentSize()
                    .testTag("realtime_search_reset_all_button"),
              ) {
                Text(
                  text = "সব রিসেট",
                  style = MaterialTheme.typography.labelMedium,
                  color = CyanSecondary,
                )
              }
            }
          }

          if (!liveRangeQueryError.isNullOrBlank()) {
            Text(
              text = "লাইভ তারিখ কুয়েরি সমস্যা (ক্যাশ দেখানো হচ্ছে): $liveRangeQueryError",
              style = MaterialTheme.typography.labelSmall,
              color = CoralError,
            )
          }
        }
      }
    }
  }

  if (showStartPicker) {
    val pickerState =
      rememberDatePickerState(initialSelectedDateMillis = rangeFilterState.customStartUtcMillis)
    DatePickerDialog(
      onDismissRequest = { showStartPicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            onRangeFilterStateChange(
              rangeFilterState.copy(
                datePreset = DateRangePreset.CUSTOM,
                customStartUtcMillis = pickerState.selectedDateMillis,
              )
            )
            showStartPicker = false
          },
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text("নিশ্চিত করুন", color = EmeraldBright)
        }
      },
      dismissButton = {
        Row {
          if (rangeFilterState.customStartUtcMillis != null) {
            TextButton(
              onClick = {
                onRangeFilterStateChange(rangeFilterState.copy(customStartUtcMillis = null))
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
    val pickerState =
      rememberDatePickerState(initialSelectedDateMillis = rangeFilterState.customEndUtcMillis)
    DatePickerDialog(
      onDismissRequest = { showEndPicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            onRangeFilterStateChange(
              rangeFilterState.copy(
                datePreset = DateRangePreset.CUSTOM,
                customEndUtcMillis = pickerState.selectedDateMillis,
              )
            )
            showEndPicker = false
          },
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Text("নিশ্চিত করুন", color = EmeraldBright)
        }
      },
      dismissButton = {
        Row {
          if (rangeFilterState.customEndUtcMillis != null) {
            TextButton(
              onClick = {
                onRangeFilterStateChange(rangeFilterState.copy(customEndUtcMillis = null))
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

private fun formatInlineUtcDay(utcMidnightMillis: Long?): String {
  if (utcMidnightMillis == null) return "বাছুন"
  val localStart = utcDateMillisToLocalDayBound(utcMidnightMillis, endOfDay = false)
  return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(localStart))
}
