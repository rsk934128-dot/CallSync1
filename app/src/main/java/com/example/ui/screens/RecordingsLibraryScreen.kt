package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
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
import com.example.recording.BackupExportFormat
import com.example.recording.FlushProgress
import com.example.recording.HiddenVaultStorage
import com.example.recording.PlaybackState
import com.example.recording.StorageCleanupSummary
import com.example.ui.CallSyncViewModel
import com.example.ui.UiState
import com.example.ui.components.BackupExportScope
import com.example.ui.components.BatchTagDialog
import com.example.ui.components.CloudStorageUsageCard
import com.example.ui.components.EditRecordingDialog
import com.example.ui.components.ExportBackupDialog
import com.example.ui.components.NowPlayingQueueBar
import com.example.ui.components.RealtimeSearchFilterBar
import com.example.ui.components.RecordingItemCard
import com.example.ui.components.SavedVaultFiltersBar
import com.example.ui.components.SearchFieldMode
import com.example.ui.components.StorageCleanupControlCard
import com.example.ui.components.SyncHealthDashboardCard
import com.example.ui.components.SyncQueueControlBar
import com.example.ui.components.VaultRangeFilterBar
import com.example.ui.components.VaultRangeFilterState
import com.example.ui.components.matchesRealtimeSearch
import com.example.ui.components.matchesVaultRangeFilter
import com.example.ui.components.resolveDateBoundsMs
import com.example.ui.security.AppLockController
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

private data class PendingSafExportRequest(
  val format: BackupExportFormat,
  val scope: BackupExportScope,
  val recordings: List<CallRecording>,
  val useBengaliCsvHeaders: Boolean,
  val resolveDeviceLabel: (CallRecording) -> String,
)

private data class ExportDialogState(
  val initialScope: BackupExportScope,
  val initialFormat: BackupExportFormat,
  val allRecordings: List<CallRecording>,
  val filteredRecordings: List<CallRecording>,
  val selectedRecordings: List<CallRecording>,
  val resolveDeviceLabel: (CallRecording) -> String,
)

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
  downloadingRecordingId: String? = null,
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
  onDownloadRecording: (
    recording: CallRecording,
    onRequestLegacyPicker: (sourceFile: java.io.File, fileName: String, mimeType: String) -> Unit,
  ) -> Unit = { _, _ -> },
  onFinishLegacyAudioDownload: (sourceFile: java.io.File, uri: Uri, displayName: String) -> Unit = { _, _, _ -> },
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
  onExportBackupToUri: (
    destinationUri: Uri,
    format: BackupExportFormat,
    scopeKey: String,
    scopeLabelBn: String,
    recordings: List<CallRecording>,
    useBengaliCsvHeaders: Boolean,
    resolver: (CallRecording) -> String,
  ) -> Unit = { _, _, _, _, _, _, _ -> },
  onShareBackup: (
    format: BackupExportFormat,
    scopeKey: String,
    scopeLabelBn: String,
    recordings: List<CallRecording>,
    useBengaliCsvHeaders: Boolean,
    resolver: (CallRecording) -> String,
  ) -> Unit = { _, _, _, _, _, _ -> },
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
  onBatchDeleteLocalOnly: (recordings: List<CallRecording>) -> Unit = {},
  isBatchDeleting: Boolean = false,
  dateRangeQueryState: CallSyncViewModel.DateRangeQueryUiState =
    CallSyncViewModel.DateRangeQueryUiState.Idle,
  onDateRangeQueryChange: (startEpochMs: Long?, endEpochMs: Long?) -> Unit = { _, _ -> },
  onOpenRecorder: () -> Unit = {},
) {
  val context = LocalContext.current
  var searchQuery by remember { mutableStateOf("") }
  var searchMode by remember { mutableStateOf(SearchFieldMode.ALL) }
  var selectedFilter by remember { mutableStateOf(RecordingFilter.ALL) }
  var selectedTagFilter by remember { mutableStateOf<String?>(null) }
  var selectedDeviceFilter by remember { mutableStateOf<String?>(null) }
  var rangeFilterState by remember { mutableStateOf(VaultRangeFilterState()) }
  var showAdvancedDrawer by remember { mutableStateOf(false) }
  var showStoragePanel by remember { mutableStateOf(false) }

  LaunchedEffect(
    rangeFilterState.datePreset,
    rangeFilterState.customStartUtcMillis,
    rangeFilterState.customEndUtcMillis,
  ) {
    val (startMs, endMs) = resolveDateBoundsMs(rangeFilterState)
    onDateRangeQueryChange(startMs, endMs)
  }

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
  var showQuickCleanupPresets by remember { mutableStateOf(false) }
  var pendingSafExport by remember { mutableStateOf<PendingSafExportRequest?>(null) }
  var pendingLegacyDownload by remember { mutableStateOf<Pair<java.io.File, String>?>(null) }
  var exportDialogState by remember { mutableStateOf<ExportDialogState?>(null) }
  var showBatchTagDialog by remember { mutableStateOf(false) }
  var showBatchDeleteConfirm by remember { mutableStateOf(false) }
  var editingTarget by remember { mutableStateOf<CallRecording?>(null) }
  var deletingTarget by remember { mutableStateOf<CallRecording?>(null) }

  BackHandler(enabled = selectedIds.isNotEmpty()) {
    selectedIds = emptySet()
  }

  val exportCsvLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      val req = pendingSafExport
      pendingSafExport = null
      if (uri != null && req != null) {
        onExportBackupToUri(
          uri,
          BackupExportFormat.CSV,
          req.scope.key,
          req.scope.labelBn,
          req.recordings,
          req.useBengaliCsvHeaders,
          req.resolveDeviceLabel,
        )
      }
    }

  val exportJsonLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      val req = pendingSafExport
      pendingSafExport = null
      if (uri != null && req != null) {
        onExportBackupToUri(
          uri,
          BackupExportFormat.JSON,
          req.scope.key,
          req.scope.labelBn,
          req.recordings,
          false,
          req.resolveDeviceLabel,
        )
      }
    }

  val exportExcelLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.ms-excel")) { uri ->
      val req = pendingSafExport
      pendingSafExport = null
      if (uri != null && req != null) {
        onExportBackupToUri(
          uri,
          BackupExportFormat.EXCEL,
          req.scope.key,
          req.scope.labelBn,
          req.recordings,
          false,
          req.resolveDeviceLabel,
        )
      }
    }

  val legacyAudioDownloadLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/*")) { uri ->
      val pending = pendingLegacyDownload
      pendingLegacyDownload = null
      if (uri != null && pending != null) {
        onFinishLegacyAudioDownload(pending.first, uri, pending.second)
      }
    }

  fun launchSafExport(
    format: BackupExportFormat,
    scope: BackupExportScope,
    recordings: List<CallRecording>,
    useBengaliCsvHeaders: Boolean,
    resolver: (CallRecording) -> String,
  ) {
    if (recordings.isEmpty() || isExportingCsv) return
    pendingSafExport =
      PendingSafExportRequest(
        format = format,
        scope = scope,
        recordings = recordings,
        useBengaliCsvHeaders = useBengaliCsvHeaders,
        resolveDeviceLabel = resolver,
      )
    val fileName = buildBackupFileName("${scope.key}-backup", format.extension)
    AppLockController.suppressNextBackgroundLock()
    when (format) {
      BackupExportFormat.CSV -> exportCsvLauncher.launch(fileName)
      BackupExportFormat.JSON -> exportJsonLauncher.launch(fileName)
      BackupExportFormat.EXCEL -> exportExcelLauncher.launch(fileName)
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

      val isLiveRangeQueryLoading =
        rangeFilterState.hasDateFilter &&
          dateRangeQueryState is CallSyncViewModel.DateRangeQueryUiState.Loading
      val liveRangeQueryError =
        (dateRangeQueryState as? CallSyncViewModel.DateRangeQueryUiState.Error)?.message
      val liveRangeSuccessRecords =
        if (rangeFilterState.hasDateFilter &&
          dateRangeQueryState is CallSyncViewModel.DateRangeQueryUiState.Success
        ) {
          dateRangeQueryState.records
        } else {
          null
        }
      val isLiveRangeQueryActive = liveRangeSuccessRecords != null

      val searchSourceRecords =
        remember(allRecordings, liveRangeSuccessRecords, rangeFilterState) {
          if (liveRangeSuccessRecords == null) {
            allRecordings
          } else {
            val remoteIds =
              liveRangeSuccessRecords.mapTo(HashSet(liveRangeSuccessRecords.size)) { it.id }
            val matchingLocalOrRecent =
              allRecordings.filter { rec ->
                rec.id !in remoteIds && matchesVaultRangeFilter(rec, rangeFilterState)
              }
            (matchingLocalOrRecent + liveRangeSuccessRecords)
              .sortedByDescending {
                it.createdAt?.toDate()?.time ?: it.updatedAt?.toDate()?.time ?: 0L
              }
          }
        }

      val filtered =
        remember(
          searchSourceRecords,
          searchQuery,
          searchMode,
          selectedFilter,
          selectedTagFilter,
          selectedDeviceFilter,
          rangeFilterState,
          deviceLookup,
          starredIds,
        ) {
          searchSourceRecords.filter { item ->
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
            val matchesSearch =
              matchesRealtimeSearch(
                item = item,
                resolvedDeviceName = resolvedDevName,
                rawQuery = searchQuery,
                mode = searchMode,
              )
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

        // Real-Time Firestore Search & Filter Bar (phone number, contact name, date range)
        item(key = "search_row") {
          val trimmedSearch = searchQuery.trim()
          val isAlreadySavedSearch =
            trimmedSearch.isNotEmpty() &&
              savedSearches.any { it.equals(trimmedSearch, ignoreCase = true) }

          RealtimeSearchFilterBar(
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            searchMode = searchMode,
            onSearchModeChange = { searchMode = it },
            rangeFilterState = rangeFilterState,
            onRangeFilterStateChange = { rangeFilterState = it },
            matchedCount = filtered.size,
            totalCount = allRecordings.size,
            isLiveRangeQueryLoading = isLiveRangeQueryLoading,
            isLiveRangeQueryActive = isLiveRangeQueryActive,
            liveRangeQueryError = liveRangeQueryError,
            isAlreadySavedSearch = isAlreadySavedSearch,
            onSaveSearchQuery = { query ->
              onSaveSearchQuery(query)
              Toast.makeText(context, "সার্চ সংরক্ষিত হয়েছে ✓", Toast.LENGTH_SHORT).show()
            },
            onClearAllFilters = {
              searchQuery = ""
              searchMode = SearchFieldMode.ALL
              selectedFilter = RecordingFilter.ALL
              selectedTagFilter = null
              selectedDeviceFilter = null
              rangeFilterState = VaultRangeFilterState()
            },
            showAdvancedDrawer = showAdvancedDrawer,
            activeAdvancedFilterCount = activeAdvancedFilterCount,
            onToggleAdvancedDrawer = { showAdvancedDrawer = !showAdvancedDrawer },
            hasAnyActiveFilter = hasAnyActiveFilter,
          )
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
                          val defaultScope =
                            if (hasFilteredSubset) BackupExportScope.FILTERED
                            else BackupExportScope.ALL
                          exportDialogState =
                            ExportDialogState(
                              initialScope = defaultScope,
                              initialFormat = BackupExportFormat.CSV,
                              allRecordings = allRecordings,
                              filteredRecordings = filtered,
                              selectedRecordings = emptyList(),
                              resolveDeviceLabel = resolveDeviceLabel,
                            )
                        },
                        enabled = allRecordings.isNotEmpty() && !isExportingCsv,
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("open_backup_export_dialog_button"),
                        colors =
                          ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = MidnightNavy,
                          ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                      ) {
                        Icon(
                          Icons.Rounded.Share,
                          contentDescription = null,
                          modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ব্যাকআপ / শেয়ার")
                      }
                      OutlinedButton(
                        onClick = {
                          launchSafExport(
                            format = BackupExportFormat.CSV,
                            scope =
                              if (hasFilteredSubset) BackupExportScope.FILTERED
                              else BackupExportScope.ALL,
                            recordings = if (hasFilteredSubset) filtered else allRecordings,
                            useBengaliCsvHeaders = true,
                            resolver = resolveDeviceLabel,
                          )
                        },
                        enabled = (if (hasFilteredSubset) filtered else allRecordings).isNotEmpty() && !isExportingCsv,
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
                        Text(
                          if (hasFilteredSubset) "ফিল্টার CSV (${filtered.size})" else "CSV (.csv)",
                          color = CyanSecondary,
                        )
                      }
                      OutlinedButton(
                        onClick = {
                          launchSafExport(
                            format = BackupExportFormat.JSON,
                            scope =
                              if (hasFilteredSubset) BackupExportScope.FILTERED
                              else BackupExportScope.ALL,
                            recordings = if (hasFilteredSubset) filtered else allRecordings,
                            useBengaliCsvHeaders = false,
                            resolver = resolveDeviceLabel,
                          )
                        },
                        enabled = (if (hasFilteredSubset) filtered else allRecordings).isNotEmpty() && !isExportingCsv,
                        modifier =
                          Modifier.minimumInteractiveComponentSize().testTag("export_all_json_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                      ) {
                        Icon(
                          Icons.Rounded.Download,
                          contentDescription = null,
                          modifier = Modifier.size(16.dp),
                          tint = EmeraldBright,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                          if (hasFilteredSubset) "ফিল্টার JSON (${filtered.size})" else "JSON (.json)",
                          color = EmeraldBright,
                        )
                      }
                      OutlinedButton(
                        onClick = {
                          launchSafExport(
                            format = BackupExportFormat.EXCEL,
                            scope = BackupExportScope.ALL,
                            recordings = allRecordings,
                            useBengaliCsvHeaders = false,
                            resolver = resolveDeviceLabel,
                          )
                        },
                        enabled = allRecordings.isNotEmpty() && !isExportingCsv,
                        modifier =
                          Modifier.minimumInteractiveComponentSize().testTag("export_all_excel_button"),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                      ) {
                        Text("Excel (.xls)", color = EmeraldBright)
                      }
                      if (hasFilteredSubset) {
                        OutlinedButton(
                          onClick = {
                            launchSafExport(
                              format = BackupExportFormat.EXCEL,
                              scope = BackupExportScope.FILTERED,
                              recordings = filtered,
                              useBengaliCsvHeaders = false,
                              resolver = resolveDeviceLabel,
                            )
                          },
                          enabled = !isExportingCsv,
                          modifier =
                            Modifier.minimumInteractiveComponentSize()
                              .testTag("export_filtered_excel_button"),
                          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                          Text("ফিল্টার Excel (${filtered.size})", color = EmeraldBright)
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
          // Batch selection strip with smart quick-select cleanup presets & live storage estimate
          item(key = "batch_bar") {
            val filteredIds = remember(filtered) { filtered.map { it.id }.toSet() }
            val activeSelection =
              remember(selectedIds, allRecordings) {
                selectedIds.intersect(allRecordings.map { it.id }.toSet())
              }
            val selectedList =
              remember(allRecordings, activeSelection) {
                allRecordings.filter { it.id in activeSelection }
              }
            val selectedBytes =
              remember(selectedList) { selectedList.sumOf { it.fileSizeBytes.coerceAtLeast(0L) } }
            val selectedChunks =
              remember(selectedList) { selectedList.sumOf { it.audioChunkCount.coerceAtLeast(0L) } }
            val selectedVisibleCount = filteredIds.count { it in activeSelection }
            val selectAllState =
              when {
                filteredIds.isNotEmpty() && selectedVisibleCount == filteredIds.size -> ToggleableState.On
                selectedVisibleCount > 0 -> ToggleableState.Indeterminate
                else -> ToggleableState.Off
              }

            val nowMs = System.currentTimeMillis()
            val dayMs = 24L * 60L * 60L * 1000L
            val older30SyncedIds =
              remember(filtered, starredIds) {
                filtered
                  .filter { rec ->
                    val tsMs = rec.createdAt?.toDate()?.time ?: rec.updatedAt?.toDate()?.time ?: 0L
                    rec.id !in starredIds && !rec.starred && rec.hasCloudAudio() &&
                      tsMs in 1L..(nowMs - 30L * dayMs)
                  }
                  .map { it.id }
                  .toSet()
              }
            val older7SyncedIds =
              remember(filtered, starredIds) {
                filtered
                  .filter { rec ->
                    val tsMs = rec.createdAt?.toDate()?.time ?: rec.updatedAt?.toDate()?.time ?: 0L
                    rec.id !in starredIds && !rec.starred && rec.hasCloudAudio() &&
                      tsMs in 1L..(nowMs - 7L * dayMs)
                  }
                  .map { it.id }
                  .toSet()
              }
            val allSyncedUnstarredIds =
              remember(filtered, starredIds) {
                filtered
                  .filter { rec -> rec.id !in starredIds && !rec.starred && rec.hasCloudAudio() }
                  .map { it.id }
                  .toSet()
              }
            val allUnstarredIds =
              remember(filtered, starredIds) {
                filtered
                  .filter { rec -> rec.id !in starredIds && !rec.starred }
                  .map { it.id }
                  .toSet()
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
                      Modifier.weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                          selectedIds =
                            if (selectAllState == ToggleableState.On) selectedIds - filteredIds
                            else selectedIds + filteredIds
                        }
                        .padding(end = 6.dp),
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
                    Column {
                      Text(
                        text =
                          when {
                            activeSelection.isNotEmpty() ->
                              "${activeSelection.size}টি সিলেক্ট • ${formatFileSize(selectedBytes)}"
                            hasAnyActiveFilter -> "ফলাফল: ${filtered.size}টি রেকর্ডিং"
                            else -> "সব সিলেক্ট (${filtered.size})"
                          },
                        style = MaterialTheme.typography.labelLarge,
                        color =
                          if (activeSelection.isNotEmpty() || hasAnyActiveFilter) EmeraldBright
                          else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      if (activeSelection.isNotEmpty() && selectedChunks > 0L) {
                        Text(
                          text = "${selectedChunks}টি ক্লাউড অডিও চ্যাঙ্ক",
                          style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                          color = CyanSecondary,
                          maxLines = 1,
                        )
                      }
                    }
                  }

                  Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                      selected = showQuickCleanupPresets,
                      onClick = { showQuickCleanupPresets = !showQuickCleanupPresets },
                      leadingIcon = {
                        Icon(
                          Icons.Rounded.CleaningServices,
                          contentDescription = null,
                          modifier = Modifier.size(15.dp),
                        )
                      },
                      label = {
                        Text("ক্লিনআপ", style = MaterialTheme.typography.labelSmall)
                      },
                      colors =
                        FilterChipDefaults.filterChipColors(
                          selectedContainerColor = CyanContainer,
                          selectedLabelColor = CyanSecondary,
                          selectedLeadingIconColor = CyanSecondary,
                        ),
                      modifier =
                        Modifier.minimumInteractiveComponentSize()
                          .testTag("toggle_quick_cleanup_presets_chip"),
                    )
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

                // Quick-Select Cleanup Presets Row
                AnimatedVisibility(visible = showQuickCleanupPresets) {
                  Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                      Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = CyanSecondary,
                        modifier = Modifier.size(14.dp),
                      )
                      Text(
                        text = "পুরোনো সিঙ্কড কল দ্রুত সিলেক্ট (স্টার্ড কল স্বয়ংক্রিয়ভাবে সুরক্ষিত)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    FlowRow(
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      FilterChip(
                        selected =
                          older30SyncedIds.isNotEmpty() && selectedIds == older30SyncedIds,
                        enabled = older30SyncedIds.isNotEmpty(),
                        onClick = { selectedIds = older30SyncedIds },
                        label = { Text("৩০+ দিন সিঙ্কড (${older30SyncedIds.size})") },
                        colors =
                          FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AmberContainer,
                            selectedLabelColor = AmberWarning,
                          ),
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("quick_select_30d_synced"),
                      )
                      FilterChip(
                        selected =
                          older7SyncedIds.isNotEmpty() && selectedIds == older7SyncedIds,
                        enabled = older7SyncedIds.isNotEmpty(),
                        onClick = { selectedIds = older7SyncedIds },
                        label = { Text("৭+ দিন সিঙ্কড (${older7SyncedIds.size})") },
                        colors =
                          FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = CyanSecondary,
                          ),
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("quick_select_7d_synced"),
                      )
                      FilterChip(
                        selected =
                          allSyncedUnstarredIds.isNotEmpty() &&
                            selectedIds == allSyncedUnstarredIds,
                        enabled = allSyncedUnstarredIds.isNotEmpty(),
                        onClick = { selectedIds = allSyncedUnstarredIds },
                        label = { Text("সব সিঙ্কড আনস্টার্ড (${allSyncedUnstarredIds.size})") },
                        colors =
                          FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldContainer,
                            selectedLabelColor = EmeraldBright,
                          ),
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("quick_select_all_synced_unstarred"),
                      )
                      FilterChip(
                        selected =
                          allUnstarredIds.isNotEmpty() && selectedIds == allUnstarredIds,
                        enabled = allUnstarredIds.isNotEmpty(),
                        onClick = { selectedIds = allUnstarredIds },
                        label = { Text("সব আনস্টার্ড (${allUnstarredIds.size})") },
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .testTag("quick_select_all_unstarred"),
                      )
                    }
                  }
                }

                AnimatedVisibility(visible = isBatchDeleting) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    CircularProgressIndicator(
                      modifier = Modifier.size(16.dp),
                      color = CoralError,
                      strokeWidth = 2.dp,
                    )
                    Text(
                      text = "নির্বাচিত রেকর্ডিং ও অডিও চ্যাঙ্ক মুছে ফেলা হচ্ছে...",
                      style = MaterialTheme.typography.labelSmall,
                      color = CoralError,
                    )
                  }
                }

                AnimatedVisibility(visible = activeSelection.isNotEmpty()) {
                  FlowRow(
                    modifier = Modifier.padding(bottom = 6.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    OutlinedButton(
                      onClick = { showBatchTagDialog = true },
                      enabled = !isBatchDeleting,
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_tag_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = CyanSecondary)
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("ট্যাগ", color = CyanSecondary)
                    }
                    OutlinedButton(
                      onClick = {
                        exportDialogState =
                          ExportDialogState(
                            initialScope = BackupExportScope.SELECTED,
                            initialFormat = BackupExportFormat.CSV,
                            allRecordings = allRecordings,
                            filteredRecordings = filtered,
                            selectedRecordings = selectedList,
                            resolveDeviceLabel = resolveDeviceLabel,
                          )
                      },
                      enabled = !isBatchDeleting && !isExportingCsv,
                      modifier =
                        Modifier.minimumInteractiveComponentSize()
                          .testTag("batch_export_share_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(
                        Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = EmeraldBright,
                      )
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("এক্সপোর্ট / শেয়ার", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = {
                        launchSafExport(
                          format = BackupExportFormat.EXCEL,
                          scope = BackupExportScope.SELECTED,
                          recordings = selectedList,
                          useBengaliCsvHeaders = false,
                          resolver = resolveDeviceLabel,
                        )
                      },
                      enabled = !isBatchDeleting && !isExportingCsv,
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("batch_export_excel_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("Excel", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = {
                        launchSafExport(
                          format = BackupExportFormat.CSV,
                          scope = BackupExportScope.SELECTED,
                          recordings = selectedList,
                          useBengaliCsvHeaders = true,
                          resolver = resolveDeviceLabel,
                        )
                      },
                      enabled = !isBatchDeleting && !isExportingCsv,
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("batch_export_csv_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("CSV", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = {
                        launchSafExport(
                          format = BackupExportFormat.JSON,
                          scope = BackupExportScope.SELECTED,
                          recordings = selectedList,
                          useBengaliCsvHeaders = false,
                          resolver = resolveDeviceLabel,
                        )
                      },
                      enabled = !isBatchDeleting && !isExportingCsv,
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("batch_export_json_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Text("JSON", color = EmeraldBright)
                    }
                    OutlinedButton(
                      onClick = { showBatchDeleteConfirm = true },
                      enabled = !isBatchDeleting,
                      modifier = Modifier.minimumInteractiveComponentSize().testTag("batch_delete_button"),
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = CoralError)
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("মুছুন (${activeSelection.size})", color = CoralError)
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
                waveformAmplitudes =
                  if (isThisPlaying) playbackState.waveformAmplitudes else emptyList(),
                isWaveformLoading = isThisPlaying && playbackState.isWaveformLoading,
                isWaveformReal = isThisPlaying && playbackState.isWaveformReal,
                isUploading = isUploading,
                isSharing = sharingRecordingId == recording.id,
                isDownloading = downloadingRecordingId == recording.id,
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
                onDownload = {
                  onDownloadRecording(recording) { sourceFile, fileName, _ ->
                    pendingLegacyDownload = sourceFile to fileName
                    AppLockController.suppressNextBackgroundLock()
                    legacyAudioDownloadLauncher.launch(fileName)
                  }
                },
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

  exportDialogState?.let { dialogState ->
    ExportBackupDialog(
      allRecordings = dialogState.allRecordings,
      filteredRecordings = dialogState.filteredRecordings,
      selectedRecordings = dialogState.selectedRecordings,
      starredIds = starredIds,
      initialScope = dialogState.initialScope,
      initialFormat = dialogState.initialFormat,
      isExporting = isExportingCsv,
      onDismiss = { exportDialogState = null },
      onSaveToDevice = { format, scope, recordings, useBnHeaders ->
        launchSafExport(
          format = format,
          scope = scope,
          recordings = recordings,
          useBengaliCsvHeaders = useBnHeaders,
          resolver = dialogState.resolveDeviceLabel,
        )
        exportDialogState = null
      },
      onShareFile = { format, scope, recordings, useBnHeaders ->
        onShareBackup(
          format,
          scope.key,
          scope.labelBn,
          recordings,
          useBnHeaders,
          dialogState.resolveDeviceLabel,
        )
        exportDialogState = null
      },
    )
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
    val totalSelectedBytes =
      selectedRecordingsForBatch.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
    val totalSelectedChunks =
      selectedRecordingsForBatch.sumOf { it.audioChunkCount.coerceAtLeast(0L) }
    val starredInSelection =
      selectedRecordingsForBatch.filter { it.starred || it.id in starredIds }
    val unstarredInSelection =
      selectedRecordingsForBatch.filterNot { it.starred || it.id in starredIds }
    val syncedCloudCount = selectedRecordingsForBatch.count { it.hasCloudAudio() }

    AlertDialog(
      onDismissRequest = { showBatchDeleteConfirm = false },
      title = {
        Text("${selectedRecordingsForBatch.size}টি রেকর্ডিং পরিষ্কার করবেন?")
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text =
              "মোট আনুমানিক সাইজ: ${formatFileSize(totalSelectedBytes)}" +
                if (totalSelectedChunks > 0L) " • ${totalSelectedChunks}টি ক্লাউড চ্যাঙ্ক" else "",
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
            color = CyanSecondary,
          )
          Text(
            text =
              "আপনি চাইলে শুধু ফোনের লোকাল কপি মুছে ক্লাউডে ব্যাকআপ রাখতে পারেন, অথবা লোকাল ও ক্লাউড দুই জায়গা থেকেই স্থায়ীভাবে মুছতে পারেন।",
            style = MaterialTheme.typography.bodySmall,
          )

          if (starredInSelection.isNotEmpty()) {
            Surface(
              color = AmberContainer.copy(alpha = 0.5f),
              shape = MaterialTheme.shapes.small,
              modifier =
                Modifier.fillMaxWidth()
                  .border(1.dp, AmberWarning.copy(alpha = 0.5f), MaterialTheme.shapes.small),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  Icons.Rounded.WarningAmber,
                  contentDescription = null,
                  tint = AmberWarning,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text =
                    "সতর্কতা: সিলেকশনে ${starredInSelection.size}টি স্টার্ড (গুরুত্বপূর্ণ) কল আছে!",
                  style = MaterialTheme.typography.labelSmall,
                  color = AmberWarning,
                )
              }
            }
          }

          if (syncedCloudCount > 0) {
            OutlinedButton(
              onClick = {
                val targetList =
                  if (starredInSelection.isNotEmpty() && unstarredInSelection.isNotEmpty()) {
                    unstarredInSelection
                  } else {
                    selectedRecordingsForBatch
                  }
                onBatchDeleteLocalOnly(targetList)
                showBatchDeleteConfirm = false
                selectedIds = emptySet()
              },
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("batch_delete_local_only_button"),
            ) {
              Text(
                text =
                  if (starredInSelection.isNotEmpty() && unstarredInSelection.isNotEmpty()) {
                    "আনস্টার্ড লোকাল কপি মুছুন (${unstarredInSelection.size}টি)"
                  } else {
                    "শুধু লোকাল কপি মুছুন (ক্লাউডে রাখুন)"
                  },
                color = EmeraldBright,
              )
            }
          }

          if (starredInSelection.isNotEmpty() && unstarredInSelection.isNotEmpty()) {
            OutlinedButton(
              onClick = {
                onBatchDelete(unstarredInSelection)
                showBatchDeleteConfirm = false
                selectedIds = emptySet()
              },
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .testTag("batch_delete_unstarred_only_button"),
            ) {
              Icon(
                Icons.Rounded.Star,
                contentDescription = null,
                tint = AmberWarning,
                modifier = Modifier.size(15.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "স্টার্ড বাদ দিয়ে স্থায়ী মুছুন (${unstarredInSelection.size}টি)",
                color = AmberWarning,
              )
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onBatchDelete(selectedRecordingsForBatch)
            showBatchDeleteConfirm = false
            selectedIds = emptySet()
          },
          colors = ButtonDefaults.buttonColors(containerColor = CoralError),
          modifier = Modifier.testTag("confirm_batch_delete_button"),
        ) {
          Text("স্থায়ীভাবে মুছুন (${selectedRecordingsForBatch.size})")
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
