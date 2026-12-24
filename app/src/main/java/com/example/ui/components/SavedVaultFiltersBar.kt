package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateCard

@Composable
fun SavedVaultFiltersBar(
  savedSearches: List<String>,
  savedTags: List<String>,
  currentSearchQuery: String,
  selectedTagFilter: String?,
  tagCountLookup: Map<String, Int>,
  suggestedTags: List<String>,
  onApplySearchQuery: (String) -> Unit,
  onRemoveSavedSearch: (String) -> Unit,
  onClearSavedSearches: () -> Unit,
  onSelectTagFilter: (String?) -> Unit,
  onSaveTag: (String) -> Unit,
  onRemoveSavedTag: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showAddTagInput by remember { mutableStateOf(false) }
  var newTagDraft by remember { mutableStateOf("") }

  val activeUnsavedTag =
    remember(selectedTagFilter, savedTags) {
      val clean = selectedTagFilter?.trim()?.removePrefix("#")?.trim().orEmpty()
      if (clean.isNotEmpty() && savedTags.none { it.equals(clean, ignoreCase = true) }) clean
      else null
    }

  val hasAnySaved = savedSearches.isNotEmpty() || savedTags.isNotEmpty()

  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.medium,
    modifier =
      modifier
        .fillMaxWidth()
        .border(
          1.dp,
          if (hasAnySaved) CyanSecondary.copy(alpha = 0.35f) else SlateBorder,
          MaterialTheme.shapes.medium,
        )
        .testTag("saved_vault_filters_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (savedSearches.isNotEmpty()) {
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
              imageVector = Icons.Rounded.History,
              contentDescription = null,
              tint = EmeraldBright,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "সাম্প্রতিক ও সংরক্ষিত সার্চ (${savedSearches.size})",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          TextButton(
            onClick = onClearSavedSearches,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("clear_saved_searches_button"),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
          ) {
            Text("সব মুছুন", style = MaterialTheme.typography.labelMedium, color = CyanSecondary)
          }
        }

        LazyRow(
          modifier = Modifier.fillMaxWidth().testTag("saved_searches_row"),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(savedSearches, key = { "search_${it.lowercase()}" }) { query ->
            val isSelected = currentSearchQuery.trim().equals(query, ignoreCase = true)
            InputChip(
              selected = isSelected,
              onClick = { onApplySearchQuery(if (isSelected) "" else query) },
              label = {
                Text(
                  text = query,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Rounded.History,
                  contentDescription = null,
                  modifier = Modifier.size(15.dp),
                )
              },
              trailingIcon = {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "$query সার্চ সরান",
                  modifier =
                    Modifier
                      .size(18.dp)
                      .clickable { onRemoveSavedSearch(query) }
                      .testTag("remove_saved_search_${query.hashCode()}"),
                )
              },
              modifier = Modifier.testTag("saved_search_chip_${query.hashCode()}"),
              colors =
                InputChipDefaults.inputChipColors(
                  selectedContainerColor = EmeraldContainer,
                  selectedLabelColor = EmeraldBright,
                  selectedLeadingIconColor = EmeraldBright,
                  selectedTrailingIconColor = EmeraldBright,
                ),
            )
          }
        }
      }

      // Saved quick-filter tags section
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Bookmark,
            contentDescription = null,
            tint = CyanSecondary,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text =
              if (savedTags.isNotEmpty()) "সংরক্ষিত ট্যাগ (${savedTags.size})"
              else "দ্রুত ফিল্টারের জন্য ট্যাগ সংরক্ষণ করুন",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Row(
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (activeUnsavedTag != null) {
            OutlinedButton(
              onClick = { onSaveTag(activeUnsavedTag) },
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("pin_active_tag_button"),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.BookmarkAdd,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = EmeraldBright,
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "#$activeUnsavedTag সেভ",
                style = MaterialTheme.typography.labelMedium,
                color = EmeraldBright,
              )
            }
          }
          TextButton(
            onClick = { showAddTagInput = !showAddTagInput },
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("toggle_add_saved_tag_button"),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
          ) {
            Icon(
              imageVector = if (showAddTagInput) Icons.Rounded.Close else Icons.Rounded.Add,
              contentDescription = null,
              modifier = Modifier.size(15.dp),
              tint = CyanSecondary,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (showAddTagInput) "বন্ধ" else "ট্যাগ সেভ",
              style = MaterialTheme.typography.labelMedium,
              color = CyanSecondary,
            )
          }
        }
      }

      if (savedTags.isNotEmpty()) {
        LazyRow(
          modifier = Modifier.fillMaxWidth().testTag("saved_tags_row"),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(savedTags, key = { "saved_tag_${it.lowercase()}" }) { tag ->
            val isSelected = selectedTagFilter.equals(tag, ignoreCase = true)
            val matchCount = tagCountLookup[tag.lowercase()] ?: 0
            InputChip(
              selected = isSelected,
              onClick = { onSelectTagFilter(if (isSelected) null else tag) },
              label = { Text("#$tag ($matchCount)") },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Rounded.Bookmark,
                  contentDescription = null,
                  modifier = Modifier.size(14.dp),
                )
              },
              trailingIcon = {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "#$tag সংরক্ষিত ট্যাগ সরান",
                  modifier =
                    Modifier
                      .size(18.dp)
                      .clickable { onRemoveSavedTag(tag) }
                      .testTag("remove_saved_tag_${tag.lowercase()}"),
                )
              },
              modifier = Modifier.testTag("saved_tag_chip_${tag.lowercase()}"),
              colors =
                InputChipDefaults.inputChipColors(
                  selectedContainerColor = CyanContainer,
                  selectedLabelColor = CyanSecondary,
                  selectedLeadingIconColor = CyanSecondary,
                  selectedTrailingIconColor = CyanSecondary,
                ),
            )
          }
        }
      }

      AnimatedVisibility(
        visible = showAddTagInput,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedTextField(
              value = newTagDraft,
              onValueChange = { newTagDraft = it.take(32) },
              placeholder = { Text("ট্যাগের নাম (যেমন: জরুরি, ক্লায়েন্ট)") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
              keyboardActions =
                KeyboardActions(
                  onDone = {
                    val clean = newTagDraft.trim().removePrefix("#").trim()
                    if (clean.isNotEmpty()) {
                      onSaveTag(clean)
                      newTagDraft = ""
                      showAddTagInput = false
                    }
                  }
                ),
              modifier = Modifier.weight(1f).testTag("new_saved_tag_input"),
              shape = MaterialTheme.shapes.small,
              colors =
                OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = CyanSecondary,
                  unfocusedBorderColor = SlateBorder,
                ),
            )
            Button(
              onClick = {
                val clean = newTagDraft.trim().removePrefix("#").trim()
                if (clean.isNotEmpty()) {
                  onSaveTag(clean)
                  newTagDraft = ""
                  showAddTagInput = false
                }
              },
              enabled = newTagDraft.trim().removePrefix("#").trim().isNotEmpty(),
              modifier =
                Modifier.minimumInteractiveComponentSize().testTag("confirm_save_tag_button"),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = EmeraldPrimary,
                  contentColor = MidnightNavy,
                ),
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
              Text("সেভ")
            }
          }

          val quickSuggestions =
            remember(suggestedTags, savedTags) {
              suggestedTags.filter { cand ->
                savedTags.none { it.equals(cand, ignoreCase = true) }
              }
            }
          if (quickSuggestions.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(quickSuggestions, key = { "suggest_${it.lowercase()}" }) { tag ->
                FilterChip(
                  selected = false,
                  onClick = { onSaveTag(tag) },
                  label = { Text("+ #$tag") },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      containerColor = EmeraldContainer.copy(alpha = 0.25f),
                      labelColor = EmeraldBright,
                    ),
                )
              }
            }
          }
        }
      }
    }
  }
}
