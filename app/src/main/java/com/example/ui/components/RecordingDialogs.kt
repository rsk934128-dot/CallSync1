package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.model.CallRecording
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright

private fun mergeTagInputs(existing: List<String>, rawInput: String): List<String> {
  val parsed =
    rawInput
      .split(',', '\n')
      .map { it.trim().removePrefix("#").take(32) }
      .filter { it.isNotEmpty() }
  if (parsed.isEmpty()) return existing
  val next = existing.toMutableList()
  for (item in parsed) {
    if (next.size >= 10) break
    if (next.none { it.equals(item, ignoreCase = true) }) {
      next.add(item)
    }
  }
  return next
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditRecordingDialog(
  recording: CallRecording,
  suggestedTags: List<String>,
  onDismiss: () -> Unit,
  onSave: (phoneNumber: String, contactName: String, notes: String, tags: List<String>) -> Unit,
) {
  var phoneNumber by remember(recording.id) { mutableStateOf(recording.phoneNumber) }
  var contactName by remember(recording.id) { mutableStateOf(recording.contactName) }
  var notes by remember(recording.id) { mutableStateOf(recording.notes) }
  var tags by remember(recording.id) { mutableStateOf(recording.tags) }
  var newTagInput by remember(recording.id) { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("নম্বর, নোট ও ট্যাগ সম্পাদনা") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = phoneNumber,
          onValueChange = { if (it.length <= 60) phoneNumber = it },
          label = { Text("ফোন নম্বর") },
          placeholder = { Text("যেমন: 017XXXXXXXX") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("edit_phone_number_input"),
        )
        OutlinedTextField(
          value = contactName,
          onValueChange = { if (it.length <= 100) contactName = it },
          label = { Text("নাম / শিরোনাম") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("edit_recording_name_input"),
        )
        OutlinedTextField(
          value = notes,
          onValueChange = { if (it.length <= 500) notes = it },
          label = { Text("সার্চেবল নোট (${notes.length}/500)") },
          placeholder = { Text("পরে সার্চ করে খুঁজে পাওয়ার মতো নোট লিখুন...") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth().testTag("edit_recording_notes_input"),
        )
        Text(
          text = "ট্যাগ (${tags.size}/10)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          suggestedTags.forEach { preset ->
            val selected = tags.any { it.equals(preset, ignoreCase = true) }
            FilterChip(
              selected = selected,
              onClick = {
                tags =
                  if (selected) tags.filterNot { it.equals(preset, ignoreCase = true) }
                  else if (tags.size < 10) tags + preset
                  else tags
              },
              label = { Text(preset) },
            )
          }
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = newTagInput,
            onValueChange = { if (it.length <= 64) newTagInput = it },
            placeholder = { Text("কাস্টম ট্যাগ (কমা দিয়ে একাধিক)...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val merged = mergeTagInputs(tags, newTagInput)
              if (merged.size > tags.size) {
                tags = merged
                newTagInput = ""
              }
            },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "ট্যাগ যোগ করুন", tint = EmeraldBright)
          }
        }
        if (tags.isNotEmpty()) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            tags.forEach { tag ->
              Surface(
                color = CyanContainer,
                shape = RoundedCornerShape(50),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(start = 12.dp, end = 2.dp),
                ) {
                  Text(
                    text = "#$tag",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanSecondary,
                  )
                  IconButton(
                    onClick = { tags = tags.filterNot { it == tag } },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = "ট্যাগ সরান",
                      modifier = Modifier.size(16.dp),
                      tint = CoralError,
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val resolvedPhone = phoneNumber.trim().take(60).ifBlank { recording.phoneNumber }
          onSave(resolvedPhone, contactName, notes, mergeTagInputs(tags, newTagInput))
        },
        modifier = Modifier.testTag("save_recording_details_button"),
      ) {
        Text("সংরক্ষণ")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchTagDialog(
  selectedCount: Int,
  suggestedTags: List<String>,
  onDismiss: () -> Unit,
  onApply: (List<String>) -> Unit,
) {
  var chosenTags by remember { mutableStateOf(listOf<String>()) }
  var customInput by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("${selectedCount}টি রেকর্ডিংয়ে ট্যাগ দিন") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          suggestedTags.forEach { preset ->
            val selected = chosenTags.any { it.equals(preset, ignoreCase = true) }
            FilterChip(
              selected = selected,
              onClick = {
                chosenTags =
                  if (selected) chosenTags.filterNot { it.equals(preset, ignoreCase = true) }
                  else if (chosenTags.size < 10) chosenTags + preset
                  else chosenTags
              },
              label = { Text(preset) },
            )
          }
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = customInput,
            onValueChange = { if (it.length <= 64) customInput = it },
            placeholder = { Text("কাস্টম ট্যাগ (কমা দিয়ে একাধিক)...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val merged = mergeTagInputs(chosenTags, customInput)
              if (merged.size > chosenTags.size) {
                chosenTags = merged
                customInput = ""
              }
            },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "ট্যাগ যোগ করুন", tint = EmeraldBright)
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val finalTags = mergeTagInputs(chosenTags, customInput)
          if (finalTags.isNotEmpty()) {
            onApply(finalTags)
          }
        },
        modifier = Modifier.testTag("apply_batch_tags_button"),
      ) {
        Text("ট্যাগ যুক্ত করুন")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}
