package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.CallRecording
import com.example.model.RegisteredDevice
import com.example.model.UploadStatus
import com.example.model.effectiveDisplayStatus
import com.example.model.hasCloudAudio
import com.example.model.isCloudStorageUploaded
import com.example.recording.FlushProgress
import com.example.recording.HiddenVaultStorage
import com.example.recording.PlaybackState
import com.example.recording.StorageCleanupSummary
import com.example.ui.UiState
import com.example.ui.components.BatchTagDialog
import com.example.ui.components.CloudStorageUsageCard
import com.example.ui.components.EditRecordingDialog
import com.example.ui.components.NowPlayingQueueBar
import com.example.ui.components.RecordingItemCard
import com.example.ui.components.SavedVaultFiltersBar
import com.example.ui.components.StorageCleanupControlCard
import com.example.ui.components.SyncHealthDashboardCard
import com.example.ui.components.SyncQueueControlBar
import com.example.ui.components.VaultRangeFilterBar
import com.example.ui.components.VaultRangeFilterState
import com.example.ui.components.matchesVaultRangeFilter
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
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
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class RecordingFilter(val labelBn: String) {
  ALL("সবগুলো"),
  STARRED("স্টার করা"),
  UPLOADED("সিঙ্কড"),
  PENDING("অপেক্ষমাণ"),
  FAILED("ব্যর্থ"),
  ANNOTATED("নোট/ট্যাগ"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordingsLibraryScreen(
  recordingsState: UiState<List<CallRecording>>,
  playbackState: PlaybackState,
  uploadingIds: Set<String>,
  starredIds: Set<String> = emptySet(),
  storageSummary: StorageCleanupSummary = StorageCleanupSummary(),
  autoDeleteAfter30Days: Boolean = true,
  isCleaningStorage: Boolean = false,
  cloudStorageQuotaMb: Int = 500,
  onCycleCloudStorageQuotaMb: () -> Unit = {},
  sharingRecordingId: String? = null,
  queuedUploadCount: Int = 0,
  flushProgress: FlushProgress? = null,
  lastSyncError: String? = null,
  isOnline: Boolean = true,
  webhookConfigured: Boolean = false,
  isExportingCsv: Boolean = false,
  downloadAllProgress: Pair<Int, Int>? = null,
  devices: List<RegisteredDevice> = emptyList(),
  currentDeviceId: String = "",
  lastSyncedEpochMs: Long = 0L,
  isVerifyingSyncHealth: Boolean = false,
  onVerifySyncHealthNow: () -> Unit = {},
  onPingAllDevices: () -> Unit = {},
  onCopyDeviceId: (String) -> Unit = {},
  requestedDeviceFilter: String? = null,
  onConsumeRequestedDeviceFilter: () -> Unit = {},
  requestedFailedFilter: Boolean = false,
  onConsumeRequestedFailedFilter: () -> Unit = {},
  savedSearches: List<String> = emptyList(),
  savedFilterTags: List<String> = emptyList(),
  onSaveSearchQuery: (String) -> Unit = {},
  onRemoveSavedSearch: (String) -> Unit = {},
  onClearSavedSearches: () -> Unit = {},
  onSaveFilterTag: (String) -> Unit = {},
  onRemoveSavedFilterTag: (String) -> Unit = {},
  onToggleStar: (String) -> Unit = {},
  onToggleAutoDeleteAfter30Days: (Boolean) -> Unit = {},
  onRunStorageCleanup: (List<CallRecording>) -> Unit = {},
  onShareRecording: (CallRecording) -> Unit = {},
  onTogglePlay: (CallRecording) -> Unit,
  onPlayWithQueue: (CallRecording, List<CallRecording>) -> Unit = { rec, _ -> onTogglePlay(rec) },
  onSkipPrevious: () -> Unit = {},
  onSkipNext: () -> Unit = {},
  onToggleAutoPlayNext: () -> Unit = {},
  onCycleRepeatMode: () -> Unit = {},
  onStopPlayback: () -> Unit = {},
  onSeekAudio: (Int) -> Unit,
  onSkipAudio: (Int) -> Unit = {},
  onCyclePlaybackSpeed: () -> Unit = {},
  onToggleSpeechBoost: () -> Unit = {},
  onUploadOne: (CallRecording) -> Unit,
  onUploadAllPending: (List<CallRecording>) -> Unit,
  onRetryFailed: (List<CallRecording>) -> Unit = onUploadAllPending,
  onRetryAllPending: (List<CallRecording>) -> Unit = onUploadAllPending,
  onExportCsvReport: (recordings: List<CallRecording>, resolver: (CallRecording) -> String) -> Unit = { _, _ -> },
  onDownloadAllRecent: (List<CallRecording>) -> Unit = {},
  onEditDetails: (
    recordingId: String,
    phoneNumber: String,
    contactName: String,
    notes: String,
    tags: List<String>,
  ) -> Unit,
  onDeleteRecording: (CallRecording) -> Unit,
  onBatchAddTags: (recordings: List<CallRecording>, tags: List<String>) -> Unit = { _, _ -> },
  onBatchDelete: (recordings: List<CallRecording>) -> Unit = {},
  onOpenRecorder: () -> Unit = {},
) {
  val context = LocalContext.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(RecordingFilter.ALL) }
  var selectedTagFilter by remember { mutableStateOf<String?>(null) }
  var selectedDeviceFilter by remember { mutableStateOf<String?>(null) }
  var rangeFilterState by remember { mutableStateOf(VaultRangeFilterState()) }
  var showAdvancedDrawer by remember { mutableStateOf(false) }
  var showStoragePanel by remember { mutableStateOf(false) }

  LaunchedEffect(requestedDeviceFilter) {
    if (!requestedDeviceFilter.isNullOrBlank()) {
      selectedDeviceFilter = requestedDeviceFilter
      showAdvancedDrawer = true
      onConsumeRequestedDeviceFilter()
    }
  }

  LaunchedEffect(requestedFailedFilter) {
    if (requestedFailedFilter) {
      selectedFilter = RecordingFilter.FAILED
      onConsumeRequestedFailedFilter()
    }
  }

  var selectedIds by remember { mutableStateOf(setOf<String>()) }
  var pendingExportPayload by remember { mutableStateOf<String?>(null) }
  var showBatchTagDialog by remember { mutableStateOf(false) }
  var showBatchDeleteConfirm by remember { mutableStateOf(false) }
  var editingTarget by remember { mutableStateOf<CallRecording?>(null) }
  var deletingTarget by remember { mutableStateOf<CallRecording?>(null) }

  val exportCsvLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      val content = pendingExportPayload
      pendingExportPayload = null
      if (uri != null && content != null) {
        try {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(StandardCharsets.UTF_8))
          }
          Toast.makeText(context, "CSV এক্সপোর্ট সংরক্ষিত হয়েছে", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
          Toast.makeText(context, "CSV এক্সপোর্ট ব্যর্থ: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
      }
    }

  val exportJsonLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      val content = pendingExportPayload
      pendingExportPayload = null
      if (uri != null && content != null) {
        try {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(StandardCharsets.UTF_8))
          }
          Toast.makeText(context, "JSON এক্সপোর্ট সংরক্ষিত হয়েছে", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
          Toast.makeText(context, "JSON এক্সপোর্ট ব্যর্থ: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
      }
    }

  val exportExcelLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.ms-excel")) { uri ->
      val content = pendingExportPayload
      pendingExportPayload = null
      if (uri != null && content != null) {
        try {
          context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(content.toByteArray(StandardCharsets.UTF_8))
          }
          Toast.makeText(context, "Excel (.xls) এক্সপোর্ট সংরক্ষিত হয়েছে", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
          Toast.makeText(context, "Excel এক্সপোর্ট ব্যর্থ: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
        }
      }
    }

  when (recordingsState) {
    is UiState.Loading -> {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CircularProgressIndicator(color = EmeraldPrimary)
          Text(
            text = "কল রেকর্ডিং লোড হচ্ছে...",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    is UiState.Error -> {
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.border(1.dp, CoralError.copy(alpha = 0.4f), MaterialTheme.shapes.medium),
        ) {
          Text(
            text = recordingsState.message,
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    }

    is UiState.Success -> {
      val allRecordings = recordingsState.data
      val tagCounts =
        remember(allRecordings) {
          val counts = linkedMapOf<String, Int>()
          allRecordings.forEach { rec ->
            rec.tags
              .map { it.trim().removePrefix("#") }
              .filter { it.isNotEmpty() }
              .distinctBy { it.lowercase() }
              .forEach { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
          }
          counts.entries.sortedByDescending { it.value }.map { it.key to it.value }
        }
      val deviceLookup = remember(devices) { devices.associateBy { it.deviceId } }
      val deviceCounts =
        remember(allRecordings, deviceLookup, devices, currentDeviceId) {
          val counts = linkedMapOf<String, Pair<String, Int>>()
          devices
            .filter { it.platform.equals("ANDROID", ignoreCase = true) && it.deviceId.isNotBlank() }
            .forEach { dev ->
              val label = dev.deviceName.ifBlank { dev.deviceModel.ifBlank { "ফোন" } }
              counts[dev.deviceId] = label to 0
            }
          allRecordings.forEach { rec ->
            val devId = rec.deviceId.trim()
            if (devId.isNotEmpty()) {
              val resolvedName =
                deviceLookup[devId]?.deviceName?.ifBlank { deviceLookup[devId]?.deviceModel.orEmpty() }
                  ?: rec.deviceName.ifBlank { "ফোন (${devId.take(6)})" }
              val prevCount = counts[devId]?.second ?: 0
              counts[devId] = resolvedName to (prevCount + 1)
            }
          }
          counts.entries
            .sortedWith(
              compareByDescending<Map.Entry<String, Pair<String, Int>>> {
                it.key == currentDeviceId
              }.thenByDescending { it.value.second }
            )
            .map { Triple(it.key, it.value.first, it.value.second) }
        }
      val searchTokens =
        remember(searchQuery) {
          searchQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

      val filtered =
        remember(
          allRecordings,
          searchTokens,
          selectedFilter,
          selectedTagFilter,
          selectedDeviceFilter,
          rangeFilterState,
          deviceLookup,
          starredIds,
        ) {
          allRecordings.filter { item ->
            val status = item.effectiveDisplayStatus()
            val matchesFilter =
              when (selectedFilter) {
                RecordingFilter.ALL -> true
                RecordingFilter.STARRED -> item.id in starredIds
                RecordingFilter.UPLOADED -> status == UploadStatus.UPLOADED
                RecordingFilter.PENDING ->
                  status == UploadStatus.PENDING || status == UploadStatus.UPLOADING
                RecordingFilter.FAILED -> status == UploadStatus.FAILED
                RecordingFilter.ANNOTATED -> item.notes.isNotBlank() || item.tags.isNotEmpty()
              }
            val matchesTag =
              selectedTagFilter == null ||
                item.tags.any { it.equals(selectedTagFilter, ignoreCase = true) }
            val matchesDevice =
              selectedDeviceFilter == null || item.deviceId == selectedDeviceFilter
            val matchesRange = matchesVaultRangeFilter(item, rangeFilterState)
            val resolvedDevName =
              deviceLookup[item.deviceId]?.deviceName?.ifBlank { item.deviceName } ?: item.deviceName
            val phoneDigits = item.phoneNumber.filter { it.isDigit() }
            val matchesSearch =
              searchTokens.isEmpty() ||
                searchTokens.all { tok ->
                  val tokDigits = tok.filter { it.isDigit() }
                  item.phoneNumber.lowercase().contains(tok) ||
                    item.contactName.lowercase().contains(tok) ||
                    item.notes.lowercase().contains(tok) ||
                    item.fileName.lowercase().contains(tok) ||
                    resolvedDevName.lowercase().contains(tok) ||
                    item.tags.any { it.lowercase().contains(tok) } ||
                    (tokDigits.length >= 2 && phoneDigits.contains(tokDigits))
                }
            matchesFilter && matchesTag && matchesDevice && matchesRange && matchesSearch
          }
        }

      val groupedByDate =
        remember(filtered) {
          filtered.groupBy { rec ->
            formatDateSectionLabel(rec.createdAt?.toDate() ?: rec.updatedAt?.toDate())
          }
        }

      val pendingCount =
        remember(allRecordings) {
          allRecordings.count {
            val st = it.effectiveDisplayStatus()
            st == UploadStatus.PENDING || st == UploadStatus.FAILED
          }
        }
      val failedCount =
        remember(allRecordings) {
          allRecordings.count { it.effectiveDisplayStatus() == UploadStatus.FAILED }
        }
      val firestoreSyncedCount =
        remember(allRecordings) {
          allRecordings.count { it.hasCloudAudio() }
        }
      val syncedCount =
        remember(allRecordings) {
          allRecordings.count {
            it.effectiveDisplayStatus() == UploadStatus.UPLOADED
          }
        }
      val uploadedCloudBytes =
        remember(allRecordings) {
          allRecordings
            .filter { it.isCloudStorageUploaded() }
            .sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
        }
      val totalDurationSeconds =
        remember(allRecordings) {
          allRecordings.sumOf { it.durationSeconds.coerceAtLeast(0L) }
        }
      val vaultSummary =
        remember(allRecordings) {
          HiddenVaultStorage.getHiddenVaultSummary(context)
        }
      val activeAdvancedFilterCount =
        (if (selectedTagFilter != null) 1 else 0) +
          (if (selectedDeviceFilter != null) 1 else 0) +
          (if (rangeFilterState.hasDurationFilter) 1 else 0) +
          (if (rangeFilterState.hasDateFilter) 1 else 0)
      val hasAnyActiveFilter =
        searchQuery.isNotBlank() ||
          selectedFilter != RecordingFilter.ALL ||
          activeAdvancedFilterCount > 0

      val resolveDeviceLabel: (CallRecording) -> String = { rec ->
        deviceLookup[rec.deviceId]
          ?.let { dev -> dev.deviceName.ifBlank { dev.deviceModel } }
          ?.ifBlank { rec.deviceName }
          ?: rec.deviceName
      }
      val cloudDownloadableCount =
        remember(allRecordings, downloadAllProgress) {
          allRecordings
            .asSequence()
            .filter { it.id.isNotBlank() && (it.audioUrl.isNotBlank() || it.audioChunkCount > 0L) }
            .take(20)
            .count { rec ->
              HiddenVaultStorage.resolvePlayableFile(
                context = context,
                localFilePath = rec.localFilePath,
                recordingId = rec.id,
                fileName = rec.fileName,
              ) == null
            }
        }

      val activePlaybackRecording =
        remember(allRecordings, playbackState.activeRecordingId, playbackState.loadingRecordingId) {
          val targetId = playbackState.activeRecordingId ?: playbackState.loadingRecordingId
          if (targetId.isNullOrBlank()) null else allRecordings.firstOrNull { it.id == targetId }
        }

      Box(modifier = Modifier.fillMaxSize()) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("recordings_list_lazy_column"),
        contentPadding =
          PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = if (activePlaybackRecording != null) 204.dp else 92.dp,
          ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Compact Summary Header Strip + Quick Storage Cleanup Toggle
        item(key = "summary_strip") {
          RecordingsSummaryHeader(
            totalCount = allRecordings.size,
            totalDurationSec = totalDurationSeconds,
            syncedCount = syncedCount,
            uploadedCloudBytes = uploadedCloudBytes,
            vaultFileCount = storageSummary.localFileCount.takeIf { it > 0 } ?: vaultSummary.fileCount,
            vaultTotalBytes = storageSummary.totalLocalBytes.takeIf { it > 0L } ?: vaultSummary.totalBytes,
            eligibleCleanupCount = storageSummary.eligibleCount,
            storageExpanded = showStoragePanel,
            onToggleStoragePanel = { showStoragePanel = !showStoragePanel },
          )
        }

        // Collapsible Cloud Storage Meter + 30-Day Local Cleanup Panel
        item(key = "storage_cleanup_panel") {
          AnimatedVisibility(
            visible = showStoragePanel,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              CloudStorageUsageCard(
                recordings = allRecordings,
                devices = devices,
                currentDeviceId = currentDeviceId,
                quotaMb = cloudStorageQuotaMb,
                onCycleQuotaMb = onCycleCloudStorageQuotaMb,
                onDeviceClick = { devId ->
                  selectedDeviceFilter = devId
                  showAdvancedDrawer = true
                },
              )
              StorageCleanupControlCard(
                summary = storageSummary,
                autoDeleteEnabled = autoDeleteAfter30Days,
                isCleaning = isCleaningStorage,
                onToggleAutoDelete = onToggleAutoDeleteAfter30Days,
                onRunCleanupNow = { onRunStorageCleanup(allRecordings) },
              )
            }
          }
        }

        // Real-Time Sync Health Dashboard (collapsible for compact Library view)
        item(key = "sync_health_dashboard_card") {
          SyncHealthDashboardCard(
            isOnline = isOnline,
            lastSyncedEpochMs = lastSyncedEpochMs,
            devices = devices,
            currentDeviceId = currentDeviceId,
            queuedUploadCount = queuedUploadCount,
            flushProgress = flushProgress,
            lastSyncError = lastSyncError,
            onVerifyAndSyncNow = onVerifySyncHealthNow,
            onPingAllDevices = onPingAllDevices,
            onCopyDeviceId = onCopyDeviceId,
            initiallyExpanded = false,
            isVerifying = isVerifyingSyncHealth,
          )
        }

        // Multi-device Sync Queue Controls + One-Tap CSV Export & Download All
        item(key = "sync_queue_control_bar") {
          SyncQueueControlBar(
            pendingCount = pendingCount,
            failedCount = failedCount,
            firestoreSyncedCount = firestoreSyncedCount,
            webhookConfigured = webhookConfigured,
            queuedCount = queuedUploadCount,
            flushProgress = flushProgress,
            lastSyncError = lastSyncError,
            isOnline = isOnline,
            isExportingCsv = isExportingCsv,
            downloadAllProgress = downloadAllProgress,
            cloudDownloadableCount = cloudDownloadableCount,
            totalRecordingsCount = allRecordings.size,
            onRetryFailed = { onRetryFailed(allRecordings) },
            onRetryAllPending = { onRetryAllPending(allRecordings) },
            onExportCsvReport = {
              onExportCsvReport(filtered.ifEmpty { allRecordings }, resolveDeviceLabel)
            },
            onDownloadAllRecent = { onDownloadAllRecent(allRecordings) },
          )
        }

        // Search Bar + Advanced Filter & Export Drawer Toggle
        item(key = "search_row") {
          val trimmedSearch = searchQuery.trim()
          val isAlreadySavedSearch =
            trimmedSearch.isNotEmpty() &&
              savedSearches.any { it.equals(trimmedSearch, ignoreCase = true) }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = searchQuery,
              onValueChange = { searchQuery = it },
              placeholder = { Text("নাম, নম্বর বা নোট খুঁজুন...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
              leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
              trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    if (trimmedSearch.isNotEmpty()) {
                      IconButton(
                        onClick = {
                          onSaveSearchQuery(trimmedSearch)
                          Toast.makeText(context, "সার্চ সংরক্ষিত হয়েছে ✓", Toast.LENGTH_SHORT).show()
                        },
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
                      onClick = { searchQuery = "" },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_search_button"),
                    ) {
                      Icon(Icons.Rounded.Close, contentDescription = "সার্চ মুছুন")
                    }
                  }
                }
              },
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
              keyboardActions =
                KeyboardActions(
                  onSearch = {
                    if (trimmedSearch.isNotEmpty()) {
                      onSaveSearchQuery(trimmedSearch)
                    }
                  }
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
                  .clickable { showAdvancedDrawer = !showAdvancedDrawer }
                  .testTag("toggle_filters_drawer_button"),
            ) {
              Box(
                modifier = Modifier.size(52.dp),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Tune,
                  contentDescription = "ফিল্টার ও এক্সপোর্ট অপশন",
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
        }

        // Primary Status Filter Chips + Quick Sync All Button
        item(key = "status_chips") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            LazyRow(
              modifier = Modifier.weight(1f),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(RecordingFilter.entries) { filter ->
                FilterChip(
                  selected = selectedFilter == filter,
                  onClick = { selectedFilter = filter },
                  label = { Text(filter.labelBn) },
                  colors =
                    FilterChipDefaults.filterChipColors(
                      selectedContainerColor = EmeraldContainer,
                      selectedLabelColor = EmeraldBright,
                    ),
                )
              }
            }

            if (pendingCount > 0) {
              Spacer(modifier = Modifier.width(8.dp))
              Button(
                onClick = { onRetryAllPending(allRecordings) },
                modifier = Modifier.minimumInteractiveComponentSize().testTag("upload_all_button"),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = MidnightNavy,
                  ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              ) {
                Icon(
                  Icons.Rounded.CloudUpload,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text("সিঙ্ক ($pendingCount)")
              }
            }
          }
        }

        // Collapsible Advanced Filters & Export Drawer
        item(key = "advanced_drawer") {
          AnimatedVisibility(
            visible = showAdvancedDrawer,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              val tagCountLookup =
                remember(tagCounts) {
                  tagCounts.associate { (tag, count) -> tag.lowercase() to count }
                }
              val suggestedTags =
                remember(tagCounts) {
                  (listOf("গুরুত্বপূর্ণ", "ফলো-আপ", "ক্লায়েন্ট", "অর্ডার", "ব্যক্তিগত") +
                      tagCounts.map { it.first })
                    .distinctBy { it.lowercase() }
                }
              SavedVaultFiltersBar(
                savedSearches = savedSearches,
                savedTags = savedFilterTags,
                currentSearchQuery = searchQuery,
                selectedTagFilter = selectedTagFilter,
                tagCountLookup = tagCountLookup,
                suggestedTags = suggestedTags,
                onApplySearchQuery = { query -> searchQuery = query },
                onRemoveSavedSearch = onRemoveSavedSearch,
                onClearSavedSearches = onClearSavedSearches,
                onSelectTagFilter = { tag -> selectedTagFilter = tag },
                onSaveTag = { tag ->
                  onSaveFilterTag(tag)
                  Toast.makeText(context, "#$tag সংরক্ষিত হয়েছে ✓", Toast.LENGTH_SHORT).show()
                },
                onRemoveSavedTag = onRemoveSavedFilterTag,
              )

              if (tagCounts.isNotEmpty()) {
                LazyRow(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  item {
                    FilterChip(
                      selected = selectedTagFilter == null,
                      onClick = { selectedTagFilter = null },
                      label = { Text("সব ট্যাগ") },
                      colors =
                        FilterChipDefaults.filterChipColors(
                          selectedContainerColor = CyanContainer,
                          selectedLabelColor = CyanSecondary,
                        ),
                    )
                  }
                  items(tagCounts, key = { it.first.lowercase() }) { (tag, count) ->
                    val isSelected = selectedTagFilter.equals(tag, ignoreCase = true)
                    FilterChip(
                      selected = isSelected,
                      onClick = { selectedTagFilter = if (isSelected) null else tag },
                      label = { Text("#$tag ($count)") },
                      colors =
                        FilterChipDefaults.filterChipColors(
                          selectedContainerColor = CyanContainer,
                          selectedLabelColor = CyanSecondary,
                        ),
                    )
                  }
                }
              }

              if (deviceCounts.isNotEmpty()) {
                LazyRow(
                  modifier = Modifier.fillMaxWidth().testTag("device_filter_bar"),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  item {
                    FilterChip(
                      selected = selectedDeviceFilter == null,
                      onClick = { selectedDeviceFilter = null },
                      label = { Text("সব ডিভাইস (${allRecordings.size})") },
                      colors =
                        FilterChipDefaults.filterChipColors(
                          selectedContainerColor = EmeraldContainer,
                          selectedLabelColor = EmeraldBright,
                        ),
                    )
                  }
                  items(deviceCounts, key = { it.first }) { (devId, devName, count) ->
                    val isSelected = selectedDeviceFilter == devId
                    val label =
                      if (devId == currentDeviceId) "এই ফোন • $devName ($count)"
                      else "$devName ($count)"
                    FilterChip(
                      selected = isSelected,
                      onClick = { selectedDeviceFilter = if (isSelected) null else devId },
                      label = { Text(label) },
                      colors =
                        FilterChipDefaults.filterChipColors(
                          selectedContainerColor = CyanContainer,
                          selectedLabelColor = CyanSecondary,
                        ),
                    )
                  }
                }
              }

              if (allRecordings.isNotEmpty()) {
                VaultRangeFilterBar(
                  state = rangeFilterState,
                  onStateChange = { rangeFilterState = it },
                )

                val hasFilteredSubset = filtered.size in 1 until allRecordings.size
                Surface(
                  color = SlateCard,
                  shape = MaterialTheme.shapes.medium,
                  modifier =
                    Modifier.fillMaxWidth()
                      .border(1.dp, EmeraldPrimary.copy(alpha = 0.32f), MaterialTheme.shapes.medium)
                      .testTag("cloud_vault_export_card"),
                ) {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(
                        text = "কল লগ এক্সপোর্ট",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                      )
                      Text(
                        text =
                          if (hasFilteredSubset) "মোট ${allRecordings.size} • ফিল্টার ${filtered.size}"
                          else "${allRecordings.size}টি কল",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldBright,
                      )
                    }
                    FlowRow(
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Button(
                        onClick = {
                          pendingExportPayload =
                            buildRecordingsExcelXml(allRecordings, resolveDeviceLabel)
                          val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                          exportExcelLauncher.launch("callsync-all-call-logs-$stamp.xls")
                        },
                        modifier =
                          Modifier.minimumInteractiveComponentSize().testTag("export_all_excel_button"),
                        colors =
                          ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = MidnightNavy,
                          ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                      ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Excel (.xls)")
                      }
                      OutlinedButton(
                        onClick = {
                          pendingExportPayload =
                            buildRecordingsCsv(allRecordings, resolveDeviceLabel)
                          val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                          exportCsvLauncher.launch("callsync-all-call-logs-$stamp.csv")
                        },
                        modifier =
                          Modifier.minimumInteractiveComponentSize().testTag("export_all_csv_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                      ) {
                        Icon(
                          Icons.Rounded.Download,
                          contentDescription = null,
                          modifier = Modifier.size(16.dp),
                          tint = CyanSecondary,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("CSV (.csv)", color = CyanSecondary)
                      }
                      if (hasFilteredSubset) {
                        OutlinedButton(
                          onClick = {
                            pendingExportPayload =
                              buildRecordingsExcelXml(filtered, resolveDeviceLabel)
                            val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                            exportExcelLauncher.launch("callsync-filtered-call-logs-$stamp.xls")
                          },
                          modifier =
                            Modifier.minimumInteractiveComponentSize()
                              .testTag("export_filtered_excel_button"),
                          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                          Text("ফিল্টার Excel (${filtered.size})", color = EmeraldBright)
                        }
                        OutlinedButton(
                          onClick = {
                            pendingExportPayload =
                              buildRecordingsCsv(filtered, resolveDeviceLabel)
                            val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                            exportCsvLauncher.launch("callsync-filtered-call-logs-$stamp.csv")
                          },
                          modifier =
                            Modifier.minimumInteractiveComponentSize()
                              .testTag("export_filtered_csv_button"),
                          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                          Text("ফিল্টার CSV (${filtered.size})", color = EmeraldBright)
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }

        if (filtered.isEmpty()) {
          item(key = "empty_state") {
            Card(
              modifier =
                Modifier.fillMaxWidth().border(1.dp, SlateBorder, MaterialTheme.shapes.large),
              shape = MaterialTheme.shapes.large,
              colors = CardDefaults.cardColors(containerColor = SlateCard),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Image(
                  painter = painterResource(id = R.drawable.img_empty_recordings),
                  contentDescription = "খালি রেকর্ডিং তালিকা",
                  modifier =
                    Modifier.fillMaxWidth()
                      .height(170.dp)
                      .clip(MaterialTheme.shapes.medium),
                  contentScale = ContentScale.Crop,
                )
                Text(
                  text =
                    if (allRecordings.isEmpty()) "এখনো কোনো কল রেকর্ড নেই"
                    else "মিলে যাওয়া কোনো রেকর্ডিং নেই",
                  style = MaterialTheme.typography.titleLarge,
                )
                Text(
                  text =
                    if (allRecordings.isEmpty())
                      "কল ও রেকর্ড ট্যাব থেকে কল করুন অথবা সরাসরি রেকর্ড শুরু করুন। সব রেকর্ডিং এখানে ফোন নম্বর, সময় ও দৈর্ঘ্যসহ জমা হবে।"
                    else "ফিল্টার পরিবর্তন করুন অথবা সার্চ মুছে আবার চেষ্টা করুন।",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (allRecordings.isEmpty()) {
                  Button(
                    onClick = onOpenRecorder,
                    modifier =
                      Modifier.minimumInteractiveComponentSize().testTag("empty_open_recorder_button"),
                    colors =
                      ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = MidnightNavy,
                      ),
                  ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("কল ও রেকর্ড শুরু করুন")
                  }
                } else {
                  OutlinedButton(
                    onClick = {
                      searchQuery = ""
                      selectedFilter = RecordingFilter.ALL
                      selectedTagFilter = null
                      selectedDeviceFilter = null
                      rangeFilterState = VaultRangeFilterState()
                    },
                    modifier =
                      Modifier.minimumInteractiveComponentSize().testTag("reset_all_filters_button"),
                  ) {
                    Text("সব ফিল্টার মুছুন")
                  }
                }
              }
            }
          }
        } else {
          // Batch selection strip (compact when nothing selected, expands actions when active)
          item(key = "batch_bar") {
            val filteredIds = remember(filtered) { filtered.map { it.id }.toSet() }
            val activeSelection =
              remember(selectedIds, allRecordings) {
                selectedIds.intersect(allRecordings.map { it.id }.toSet())
              }
            val selectedVisibleCount = filteredIds.count { it in activeSelection }
            val selectAllState =
              when {
                filteredIds.isNotEmpty() && selectedVisibleCount == filteredIds.size -> ToggleableState.On
                selectedVisibleCount > 0 -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
              }
            Surface(
              color =
                if (activeSelection.isNotEmpty()) EmeraldContainer.copy(alpha = 0.42f)
                else SlateElevated.copy(alpha = 0.55f),
              shape = MaterialTheme.shapes.medium,
              modifier =
                Modifier.fillMaxWidth()
                  .border(
                    1.dp,
                    if (activeSelection.isNotEmpty()) EmeraldPrimary.copy(alpha = 0.55f)
                    else SlateBorder.copy(alpha = 0.7f),
                    MaterialTheme.shapes.medium,
                  )
                  .testTag("batch_selection_bar"),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                      Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable {
                          selectedIds =
                            if (selectAllState == ToggleableState.On) selectedIds - filteredIds
                            else selectedIds + filteredIds
                        }
                        .padding(end = 8.dp),
                  ) {
                    TriStateCheckbox(
                      state = selectAllState,
                      onClick = {
                        selectedIds =
                          if (selectAllState == ToggleableState.On) selectedIds - filteredIds
                          else selectedIds + filteredIds
                      },
                      colors =
                        CheckboxDefaults.colors(
                          checkedColor = EmeraldPrimary,
                          checkmarkColor = MidnightNavy,
                          uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                      modifier = Modifier.testTag("select_all_recordings_checkbox"),
                    )
                    Text(
                      text =
                        when {
                          activeSelection.isNotEmpty() -> "${activeSelection.size}টি সিলেক্ট করা"
                          hasAnyActiveFilter -> "ফলাফল: ${filtered.size}টি রেকর্ডিং"
                          else -> "সব সিলেক্ট (${filtered.size})"
                        },
                      style = MaterialTheme.typography.labelLarge,
                      color =
                        if (activeSelection.isNotEmpty() || hasAnyActiveFilter) EmeraldBright
                        else MaterialTheme.colorScheme.onSurface,
                    )
                  }

                  Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasAnyActiveFilter && activeSelection.isEmpty()) {
                      TextButton(
                        onClick = {
                          searchQuery = ""
                          selectedFilter = RecordingFilter.ALL
                          selectedTagFilter = null
                          selectedDeviceFilter = null
                          rangeFilterState = VaultRangeFilterState()
                        },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                      ) {
                        Text("রিসেট", color = CyanSecondary)
                      }
                    }
                    if (activeSelection.isNotEmpty()) {
                      IconButton(
                        onClick = { selectedIds = emptySet() },
                        modifier =
                          Modifier.minimumInteractiveComponentSize().testTag("clear_selection_button"),
                      ) {
                        Icon(Icons.Rounded.Close, contentDescription = "সিলেকশন বাতিল")
                      }
                    }
                  }
                }

                AnimatedVisibility(visible = activeSelection.isNotEmpty()) {
                  val selectedList =
                    remember(allRecordings, activeSelection) {
                      allRecordings.filter { it.id in activeSelection }
                    }
                  FlowRow(
                    modifier = Modifier.padding(bottom = 6.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    OutlinedButton(
                      onClick = { showBatchTagDialog = true },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_tag_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanSecondary)
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("ট্যাগ", color = CyanSecondary)
                    }
                    OutlinedButton(
                      onClick = {
                        pendingExportPayload =
                          buildRecordingsExcelXml(selectedList, resolveDeviceLabel)
                        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                        exportExcelLauncher.launch("callsync-selected-logs-$stamp.xls")
                      },
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("batch_export_excel_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("Excel", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = {
                        pendingExportPayload =
                          buildRecordingsCsv(selectedList, resolveDeviceLabel)
                        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                        exportCsvLauncher.launch("callsync-selected-logs-$stamp.csv")
                      },
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("batch_export_csv_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("CSV", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = {
                        pendingExportPayload = buildRecordingsJson(selectedList)
                        val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
                        exportJsonLauncher.launch("callsync-selected-logs-$stamp.json")
                      },
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("batch_export_json_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("JSON", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = { showBatchDeleteConfirm = true },
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_delete_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = CoralError)
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("মুছুন", color = CoralError)
                    }
                  }
                }
              }
            }
          }

          // Date-grouped Call Recordings List
          groupedByDate.forEach { (dateLabel, itemsForDate) ->
            item(key = "section_$dateLabel") {
              Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = dateLabel,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = EmeraldBright,
                )
                Text(
                  text = "${itemsForDate.size}টি কল",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            items(itemsForDate, key = { it.id }) { recording ->
              val isThisPlaying = playbackState.activeRecordingId == recording.id
              val isThisLoadingAudio = playbackState.loadingRecordingId == recording.id
              val isUploading = uploadingIds.contains(recording.id)
              val isSelected = recording.id in selectedIds
              val resolvedDeviceLabel =
                deviceLookup[recording.deviceId]?.deviceName?.ifBlank {
                  deviceLookup[recording.deviceId]?.deviceModel.orEmpty()
                } ?: recording.deviceName
              val isFromCurrentDevice =
                recording.deviceId.isBlank() || recording.deviceId == currentDeviceId

              RecordingItemCard(
                modifier = Modifier.animateItem(),
                recording = recording,
                deviceLabel = resolvedDeviceLabel,
                isFromCurrentDevice = isFromCurrentDevice,
                searchTokens = searchTokens,
                selectedTagFilter = selectedTagFilter,
                isSelected = isSelected,
                isStarred = recording.id in starredIds,
                isThisActiveAudio = isThisPlaying,
                isLoadingAudio = isThisLoadingAudio,
                isPlaying = isThisPlaying && playbackState.playing,
                speechBoostEnabled = playbackState.speechBoostEnabled,
                playbackSpeed = playbackState.playbackSpeed,
                positionMs = if (isThisPlaying) playbackState.positionMs else 0,
                durationMs =
                  if (isThisPlaying && playbackState.durationMs > 0) playbackState.durationMs
                  else (recording.durationSeconds * 1000L).toInt().coerceAtLeast(1),
                isUploading = isUploading,
                isSharing = sharingRecordingId == recording.id,
                onToggleSelect = {
                  selectedIds =
                    if (recording.id in selectedIds) selectedIds - recording.id
                    else selectedIds + recording.id
                },
                onToggleStar = { onToggleStar(recording.id) },
                onTogglePlay = { onPlayWithQueue(recording, filtered) },
                onSeek = onSeekAudio,
                onSkipBackward = { onSkipAudio(-10_000) },
                onSkipForward = { onSkipAudio(10_000) },
                onCycleSpeed = onCyclePlaybackSpeed,
                onToggleSpeechBoost = onToggleSpeechBoost,
                onShare = { onShareRecording(recording) },
                onUpload = { onUploadOne(recording) },
                onTagClick = { clickedTag ->
                  selectedTagFilter =
                    if (selectedTagFilter.equals(clickedTag, ignoreCase = true)) null else clickedTag
                },
                onEdit = { editingTarget = recording },
                onDelete = { deletingTarget = recording },
              )
            }
          }
        }
      }

      AnimatedVisibility(
        visible = activePlaybackRecording != null,
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
      ) {
        activePlaybackRecording?.let { currentRec ->
          NowPlayingQueueBar(
            activeRecording = currentRec,
            playbackState = playbackState,
            onTogglePlayPause = { onPlayWithQueue(currentRec, filtered) },
            onSkipPrevious = onSkipPrevious,
            onSkipNext = onSkipNext,
            onToggleAutoPlayNext = onToggleAutoPlayNext,
            onCycleRepeatMode = onCycleRepeatMode,
            onClose = onStopPlayback,
          )
        }
      }
      }
    }
  }

  val allItemsForBatch = (recordingsState as? UiState.Success)?.data.orEmpty()
  val selectedRecordingsForBatch =
    remember(allItemsForBatch, selectedIds) { allItemsForBatch.filter { it.id in selectedIds } }
  val dialogSuggestedTags =
    remember(allItemsForBatch) {
      (listOf("গুরুত্বপূর্ণ", "ফলো-আপ", "ক্লায়েন্ট", "অর্ডার", "ব্যক্তিগত") +
          allItemsForBatch
            .flatMap { it.tags }
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotEmpty() })
        .distinctBy { it.lowercase() }
    }

  if (showBatchTagDialog && selectedRecordingsForBatch.isNotEmpty()) {
    BatchTagDialog(
      selectedCount = selectedRecordingsForBatch.size,
      suggestedTags = dialogSuggestedTags,
      onDismiss = { showBatchTagDialog = false },
      onApply = { tags ->
        onBatchAddTags(selectedRecordingsForBatch, tags)
        showBatchTagDialog = false
        selectedIds = emptySet()
      },
    )
  }

  if (showBatchDeleteConfirm && selectedRecordingsForBatch.isNotEmpty()) {
    AlertDialog(
      onDismissRequest = { showBatchDeleteConfirm = false },
      title = { Text("${selectedRecordingsForBatch.size}টি রেকর্ডিং মুছে ফেলবেন?") },
      text = {
        Text(
          "নির্বাচিত ${selectedRecordingsForBatch.size}টি কল রেকর্ডিংয়ের অডিও এবং ক্লাউড ডাটাবেস রেকর্ড স্থায়ীভাবে মুছে যাবে।"
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onBatchDelete(selectedRecordingsForBatch)
            showBatchDeleteConfirm = false
            selectedIds = emptySet()
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralError),
        ) {
          Text("সবগুলো মুছুন")
        }
      },
      dismissButton = {
        TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("বাতিল") }
      },
    )
  }

  editingTarget?.let { target ->
    EditRecordingDialog(
      recording = target,
      suggestedTags = dialogSuggestedTags,
      onDismiss = { editingTarget = null },
      onSave = { phoneNumber, name, notes, tags ->
        onEditDetails(target.id, phoneNumber, name, notes, tags)
        editingTarget = null
      },
    )
  }

  deletingTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { deletingTarget = null },
      title = { Text("রেকর্ডিং মুছে ফেলবেন?") },
      text = {
        Text(
          "${target.contactName.ifBlank { target.phoneNumber }} এর অডিও ফাইল এবং ডাটাবেস রেকর্ড স্থায়ীভাবে মুছে যাবে।"
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onDeleteRecording(target)
            deletingTarget = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralError),
        ) {
          Text("মুছে ফেলুন")
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingTarget = null }) { Text("বাতিল") }
      },
    )
  }
}

@Composable
private fun RecordingsSummaryHeader(
  totalCount: Int,
  totalDurationSec: Long,
  syncedCount: Int,
  uploadedCloudBytes: Long,
  vaultFileCount: Int,
  vaultTotalBytes: Long,
  eligibleCleanupCount: Int,
  storageExpanded: Boolean,
  onToggleStoragePanel: () -> Unit,
) {
  Surface(
    color = SlateCard,
    shape = MaterialTheme.shapes.large,
    modifier =
      Modifier.fillMaxWidth()
        .border(
          width = 1.dp,
          brush =
            Brush.linearGradient(
              listOf(EmeraldPrimary.copy(alpha = 0.55f), CyanSecondary.copy(alpha = 0.35f))
            ),
          shape = MaterialTheme.shapes.large,
        )
        .testTag("recordings_summary_card"),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.linearGradient(
              listOf(EmeraldContainer.copy(alpha = 0.35f), SlateCard)
            )
          )
          .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SummaryMetricTile(
          label = "মোট কল",
          value = totalCount.toString(),
          accent = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        Box(
          modifier = Modifier.width(1.dp).height(30.dp).background(SlateBorder.copy(alpha = 0.7f))
        )
        SummaryMetricTile(
          label = "মোট সময়",
          value = formatTotalDurationSummary(totalDurationSec),
          accent = EmeraldBright,
          modifier = Modifier.weight(1f),
        )
        Box(
          modifier = Modifier.width(1.dp).height(30.dp).background(SlateBorder.copy(alpha = 0.7f))
        )
        SummaryMetricTile(
          label = "সিঙ্কড",
          value = syncedCount.toString(),
          accent = CyanSecondary,
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onToggleStoragePanel() }
            .padding(vertical = 4.dp, horizontal = 4.dp)
            .testTag("toggle_storage_panel_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = EmeraldBright,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text =
              "ক্লাউড: ${formatFileSize(uploadedCloudBytes)} · ভল্ট: ${formatFileSize(vaultTotalBytes)}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = EmeraldBright,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Surface(
          color =
            when {
              eligibleCleanupCount > 0 -> AmberContainer
              storageExpanded -> EmeraldContainer
              else -> SlateElevated
            },
          shape = RoundedCornerShape(50),
        ) {
          Text(
            text =
              when {
                eligibleCleanupCount > 0 -> "ক্লিন ($eligibleCleanupCount)"
                storageExpanded -> "বন্ধ করুন"
                else -> "৩০ দিন রুল"
              },
            style = MaterialTheme.typography.labelSmall,
            color =
              when {
                eligibleCleanupCount > 0 -> AmberWarning
                else -> EmeraldBright
              },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun SummaryMetricTile(
  label: String,
  value: String,
  accent: androidx.compose.ui.graphics.Color,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.padding(horizontal = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
      text = value,
      style =
        MaterialTheme.typography.titleLarge.copy(
          fontFamily = MonoFontFamily,
          fontWeight = FontWeight.Bold,
        ),
      color = accent,
      maxLines = 1,
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
  }
}
