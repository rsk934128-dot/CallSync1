package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CallSyncRepository
import com.example.data.FirestoreDiagnosticsState
import com.example.data.GitHubUpdateChecker
import com.example.data.GitHubUpdateUiState
import com.example.data.LocalPrefsStore
import com.example.data.WebsiteWebhookUploader
import com.example.data.describeFirestoreErrorBn
import com.example.model.AudioQuality
import com.example.model.BackupFrequency
import com.example.model.BackupNetworkPolicy
import com.example.model.BackupScheduleConfig
import com.example.model.BackupWorkStatus
import com.example.model.CallDirection
import com.example.model.CallDirectionFilter
import com.example.model.CallRecording
import com.example.model.CallRecordingFilterConfig
import com.example.model.CallRecordingFilterEvaluator
import com.example.model.ContactFilterMode
import com.example.model.DevicePlatform
import com.example.model.RegisteredDevice
import com.example.model.UploadStatus
import com.example.model.UserConfig
import com.example.model.WebhookLog
import com.example.model.hasCloudAudio
import com.example.recording.AudioPlaybackManager
import com.example.recording.AudioShareHelper
import com.example.recording.BackupExportFormat
import com.example.recording.CallMonitorService
import com.example.recording.CallRecorderService
import com.example.recording.CsvReportExporter
import com.example.recording.DeviceCallFolderImporter
import com.example.recording.DeviceIdentityManager
import com.example.recording.FlushProgress
import com.example.recording.HiddenVaultStorage
import com.example.recording.LiveRecorderState
import com.example.recording.PendingCloudUploadManager
import com.example.recording.PendingUploadSyncScheduler
import com.example.recording.PlaybackState
import com.example.recording.RecorderStateHolder
import com.example.recording.RepeatMode
import com.example.recording.StorageCleanupManager
import com.example.recording.StorageCleanupScheduler
import com.example.recording.StorageCleanupSummary
import com.example.recording.SyncNotificationHelper
import com.example.ui.screens.buildBackupFileName
import com.example.ui.screens.buildRecordingsCsv
import com.example.ui.screens.buildRecordingsExcelXml
import com.example.ui.screens.buildRecordingsJson
import com.example.ui.screens.formatFileSize
import com.example.ui.security.AppLockController
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

data class DeviceFolderUiState(
  val folderUri: String = "",
  val folderLabel: String = "",
  val autoImport: Boolean = true,
  val hideFolderNomedia: Boolean = true,
  val moveAndHideOriginal: Boolean = false,
  val preferSystemRecorderOverMic: Boolean = false,
  val isScanning: Boolean = false,
  val pendingBackupCount: Int = 0,
  val isSyncingCloud: Boolean = false,
  val isOnline: Boolean = true,
) {
  val isConnected: Boolean
    get() = folderUri.isNotBlank()
}

class CallSyncViewModel(
  appContext: Context,
  private val repository: CallSyncRepository,
  private val webhookUploader: WebsiteWebhookUploader,
  private val prefsStore: LocalPrefsStore,
  private val currentUserId: String,
  userEmail: String,
  userDisplayName: String,
) : ViewModel() {

  private val appContext = appContext.applicationContext
  private val playbackManager = AudioPlaybackManager(viewModelScope)
  val currentDeviceId: String = DeviceIdentityManager.getDeviceId(this.appContext)
  val playbackState: StateFlow<PlaybackState> = playbackManager.state
  val liveRecorderState: StateFlow<LiveRecorderState> = RecorderStateHolder.state

  private val _autoSpeakerDuringCall = MutableStateFlow(prefsStore.autoSpeakerDuringCall)
  val autoSpeakerDuringCall: StateFlow<Boolean> = _autoSpeakerDuringCall.asStateFlow()

  private val _notifyOnWebsiteSync = MutableStateFlow(prefsStore.notifyOnWebsiteSync)
  val notifyOnWebsiteSync: StateFlow<Boolean> = _notifyOnWebsiteSync.asStateFlow()

  private val _actionMessage = MutableStateFlow<String?>(null)
  val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

  private val _uploadingIds = MutableStateFlow<Set<String>>(emptySet())
  val uploadingIds: StateFlow<Set<String>> = _uploadingIds.asStateFlow()

  private val _isTestingWebhook = MutableStateFlow(false)
  val isTestingWebhook: StateFlow<Boolean> = _isTestingWebhook.asStateFlow()

  private val _lastTestResult = MutableStateFlow<String?>(null)
  val lastTestResult: StateFlow<String?> = _lastTestResult.asStateFlow()

  private val _githubRepoSlug = MutableStateFlow(prefsStore.githubRepoSlug)
  val githubRepoSlug: StateFlow<String> = _githubRepoSlug.asStateFlow()

  private val _updateCheckState = MutableStateFlow<GitHubUpdateUiState>(GitHubUpdateUiState.Idle)
  val updateCheckState: StateFlow<GitHubUpdateUiState> = _updateCheckState.asStateFlow()

  private val _deviceFolderState =
    MutableStateFlow(
      DeviceFolderUiState(
        folderUri = prefsStore.deviceCallFolderUri,
        folderLabel = prefsStore.deviceCallFolderLabel,
        autoImport = prefsStore.autoImportDeviceCallFolder,
        hideFolderNomedia = prefsStore.hideDeviceCallFolderNomedia,
        moveAndHideOriginal = prefsStore.moveAndHideImportedFiles,
        preferSystemRecorderOverMic = prefsStore.preferDeviceRecorderOverMic,
      )
    )
  val deviceFolderState: StateFlow<DeviceFolderUiState> = _deviceFolderState.asStateFlow()

  private val _savedSearches = MutableStateFlow(prefsStore.getSavedSearches(currentUserId))
  val savedSearches: StateFlow<List<String>> = _savedSearches.asStateFlow()

  private val _savedFilterTags = MutableStateFlow(prefsStore.getSavedFilterTags(currentUserId))
  val savedFilterTags: StateFlow<List<String>> = _savedFilterTags.asStateFlow()

  private val _starredIds = MutableStateFlow(prefsStore.getStarredRecordingIds(currentUserId))
  val starredIds: StateFlow<Set<String>> = _starredIds.asStateFlow()

  private val _autoDeleteAfter30Days =
    MutableStateFlow(prefsStore.autoDeleteUnstarredAfter30Days)
  val autoDeleteAfter30Days: StateFlow<Boolean> = _autoDeleteAfter30Days.asStateFlow()

  private val _storageSummary = MutableStateFlow(StorageCleanupSummary())
  val storageSummary: StateFlow<StorageCleanupSummary> = _storageSummary.asStateFlow()

  private val _isCleaningStorage = MutableStateFlow(false)
  val isCleaningStorage: StateFlow<Boolean> = _isCleaningStorage.asStateFlow()

  private val _sharingRecordingId = MutableStateFlow<String?>(null)
  val sharingRecordingId: StateFlow<String?> = _sharingRecordingId.asStateFlow()

  private val _downloadingRecordingId = MutableStateFlow<String?>(null)
  val downloadingRecordingId: StateFlow<String?> = _downloadingRecordingId.asStateFlow()

  private val _isExportingCsv = MutableStateFlow(false)
  val isExportingCsv: StateFlow<Boolean> = _isExportingCsv.asStateFlow()

  private val _isBatchDeleting = MutableStateFlow(false)
  val isBatchDeleting: StateFlow<Boolean> = _isBatchDeleting.asStateFlow()

  private val _downloadAllProgress = MutableStateFlow<Pair<Int, Int>?>(null)
  val downloadAllProgress: StateFlow<Pair<Int, Int>?> = _downloadAllProgress.asStateFlow()

  val flushProgress: StateFlow<FlushProgress?> = PendingCloudUploadManager.flushProgressFlow
  val lastSyncError: StateFlow<String?> = PendingCloudUploadManager.lastErrorFlow
  val pendingQueueCount: StateFlow<Int> = PendingCloudUploadManager.pendingCountFlow
  val isOnlineFlow: StateFlow<Boolean> = PendingCloudUploadManager.isOnlineFlow
  val lastSyncedEpochMs: StateFlow<Long> = PendingCloudUploadManager.lastSyncedEpochMsFlow

  private val _isVerifyingSyncHealth = MutableStateFlow(false)
  val isVerifyingSyncHealth: StateFlow<Boolean> = _isVerifyingSyncHealth.asStateFlow()

  private val _firestoreDiagnostics = MutableStateFlow(FirestoreDiagnosticsState())
  val firestoreDiagnostics: StateFlow<FirestoreDiagnosticsState> = _firestoreDiagnostics.asStateFlow()

  private val _minRecordingDurationSeconds =
    MutableStateFlow(prefsStore.minRecordingDurationSeconds)
  val minRecordingDurationSeconds: StateFlow<Int> = _minRecordingDurationSeconds.asStateFlow()

  private val _skipSilentRecordings =
    MutableStateFlow(prefsStore.skipSilentRecordings)
  val skipSilentRecordings: StateFlow<Boolean> = _skipSilentRecordings.asStateFlow()

  private val _callFilterConfig =
    MutableStateFlow(prefsStore.getCallRecordingFilterConfig())
  val callFilterConfig: StateFlow<CallRecordingFilterConfig> = _callFilterConfig.asStateFlow()

  private val _cloudStorageQuotaMb = MutableStateFlow(prefsStore.cloudStorageQuotaMb)
  val cloudStorageQuotaMb: StateFlow<Int> = _cloudStorageQuotaMb.asStateFlow()

  private val _backupScheduleConfig =
    MutableStateFlow(prefsStore.getBackupScheduleConfig())
  val backupScheduleConfig: StateFlow<BackupScheduleConfig> =
    _backupScheduleConfig.asStateFlow()

  val backupWorkStatus: StateFlow<BackupWorkStatus> =
    PendingUploadSyncScheduler.observePeriodicWorkStatus(appContext)
      .onEach {
        // Keep last-run metadata fresh after a worker execution finishes.
        val latest = prefsStore.getBackupScheduleConfig()
        if (_backupScheduleConfig.value != latest) {
          _backupScheduleConfig.value = latest
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = BackupWorkStatus(),
      )

  private var pendingVaultPrefWrites = 0
  private var autoCleanupAttemptedThisSession = false
  private val cloudSyncMutex = Mutex()
  private val autoSyncedAttemptIds = HashSet<String>()
  private val reconciledStatusIds = HashSet<String>()
  private val inFlightStarOverrides = mutableMapOf<String, Boolean>()
  private var playbackQueue: List<CallRecording> = emptyList()
  private var batchUploadJob: kotlinx.coroutines.Job? = null
  private var downloadAllJob: kotlinx.coroutines.Job? = null

  val userConfigState: StateFlow<UiState<UserConfig?>> =
    repository
      .observeUserConfig(currentUserId)
      .onEach { cfg ->
        if (cfg != null) {
          prefsStore.autoUploadToWebsite = cfg.autoUploadToWebsite
          prefsStore.webhookUrl = cfg.webhookUrl
          prefsStore.webhookAuthToken = cfg.webhookAuthToken
          prefsStore.audioQuality = AudioQuality.safeValueOf(cfg.audioQuality)
          if (pendingVaultPrefWrites == 0) {
            _savedSearches.value = cfg.savedSearches
            prefsStore.setSavedSearches(currentUserId, cfg.savedSearches)
            _savedFilterTags.value = cfg.savedTags
            prefsStore.setSavedFilterTags(currentUserId, cfg.savedTags)
          }
          if (cfg.remoteSyncNonce > 0L) {
            DeviceCallFolderImporter.handleRemoteSyncRequestIfNeeded(
              appContext,
              cfg.remoteSyncNonce,
            )
          }
        }
      }
      .map<UserConfig?, UiState<UserConfig?>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing user config", rootError)
        emit(UiState.Error(rootError.message ?: "সেটিংস লোড করা যায়নি"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val recordingsState: StateFlow<UiState<List<CallRecording>>> =
    combine(
      repository.observeRecordings(currentUserId).onEach { list -> autoSyncMissingCloudChunks(list) },
      PendingCloudUploadManager.pendingItemsFlow,
      PendingCloudUploadManager.isFlushingFlow,
      PendingCloudUploadManager.lastErrorFlow,
    ) { remoteList, pendingItems, isFlushing, lastSyncErr ->
      val remoteIds = remoteList.mapTo(HashSet(remoteList.size)) { it.id }
      val deviceName = DeviceIdentityManager.getDeviceName(appContext)
      val localOnlyRecords =
        pendingItems
          .asSequence()
          .filter { item ->
            (item.ownerUserId.isBlank() || item.ownerUserId == currentUserId) &&
              item.targetRecordingId !in remoteIds
          }
          .sortedByDescending { it.createdAtEpochMs }
          .map { item ->
            val ts = Timestamp(Date(item.createdAtEpochMs.coerceAtLeast(1L)))
            val displayStatus =
              when {
                isFlushing -> UploadStatus.UPLOADING.name
                item.syncAttempts >= 3 -> UploadStatus.FAILED.name
                else -> UploadStatus.PENDING.name
              }
            val displayMessage =
              if (item.syncAttempts > 0 && !lastSyncErr.isNullOrBlank()) {
                lastSyncErr
              } else {
                item.serverInfo
              }
            CallRecording(
              id = item.targetRecordingId,
              userId = currentUserId,
              phoneNumber = item.phoneNumber,
              contactName = item.contactName,
              callDirection = item.callDirection,
              durationSeconds = item.durationSeconds,
              fileSizeBytes = item.fileSizeBytes,
              localFilePath = item.localVaultPath,
              fileName = item.displayFileName,
              notes = item.notes,
              tags = item.tags,
              uploadStatus = displayStatus,
              webhookEndpoint = prefsStore.webhookUrl.trim(),
              httpResponseCode = 0L,
              serverResponse = displayMessage,
              uploadedAtEpochMs = 0L,
              audioUrl = "",
              audioChunkCount = 0L,
              audioMimeType = item.audioMimeType,
              deviceId = currentDeviceId,
              deviceName = deviceName,
              starred = item.starred || item.targetRecordingId in prefsStore.getStarredRecordingIds(currentUserId),
              createdAt = ts,
              updatedAt = ts,
            )
          }
          .toList()
      val combined = localOnlyRecords + remoteList
      val mergedStars = LinkedHashSet<String>()
      for (rec in combined) {
        val override = inFlightStarOverrides[rec.id]
        val isStarred = override ?: rec.starred
        if (isStarred) mergedStars.add(rec.id)
      }
      if (_starredIds.value != mergedStars) {
        _starredIds.value = mergedStars
        prefsStore.setStarredRecordingIds(currentUserId, mergedStars)
      }
      val newestCloudUploadMs =
        remoteList.maxOfOrNull { rec ->
          if (rec.uploadedAtEpochMs > 0L) rec.uploadedAtEpochMs
          else if (rec.hasCloudAudio()) rec.updatedAt?.toDate()?.time ?: rec.createdAt?.toDate()?.time ?: 0L
          else 0L
        } ?: 0L
      if (newestCloudUploadMs > 0L) {
        PendingCloudUploadManager.recordSuccessfulSync(appContext, newestCloudUploadMs)
      }
      maybeRunDailyAutoCleanupAndRefreshSummary(combined)
      UiState.Success(combined) as UiState<List<CallRecording>>
    }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing recordings", rootError)
        emit(UiState.Error(rootError.message ?: "রেকর্ডিং তালিকা লোড করা যায়নি"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  data class FirestoreDateRangeQuery(
    val startEpochMs: Long?,
    val endEpochMs: Long?,
  )

  sealed interface DateRangeQueryUiState {
    data object Idle : DateRangeQueryUiState
    data object Loading : DateRangeQueryUiState
    data class Success(val records: List<CallRecording>) : DateRangeQueryUiState
    data class Error(val message: String) : DateRangeQueryUiState
  }

  private val _activeDateRangeQuery = MutableStateFlow<FirestoreDateRangeQuery?>(null)
  val activeDateRangeQuery: StateFlow<FirestoreDateRangeQuery?> =
    _activeDateRangeQuery.asStateFlow()

  @OptIn(ExperimentalCoroutinesApi::class)
  val dateRangeQueryState: StateFlow<DateRangeQueryUiState> =
    _activeDateRangeQuery
      .flatMapLatest { range ->
        if (range == null || (range.startEpochMs == null && range.endEpochMs == null)) {
          flowOf(DateRangeQueryUiState.Idle)
        } else {
          repository
            .observeRecordingsByDateRange(
              userId = currentUserId,
              startEpochMs = range.startEpochMs,
              endEpochMs = range.endEpochMs,
            )
            .map<List<CallRecording>, DateRangeQueryUiState> { DateRangeQueryUiState.Success(it) }
            .onStartLoading()
            .catch { error ->
              val firestoreError =
                generateSequence(error) { it.cause }
                  .filterIsInstance<FirebaseFirestoreException>()
                  .firstOrNull()
              if (firestoreError == null && error is CancellationException) throw error
              val rootError = firestoreError ?: error
              Log.w(TAG, "Error observing recordings date range", rootError)
              emit(DateRangeQueryUiState.Error(describeFirestoreErrorBn(rootError)))
            }
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = DateRangeQueryUiState.Idle,
      )

  private fun kotlinx.coroutines.flow.Flow<DateRangeQueryUiState>.onStartLoading():
    kotlinx.coroutines.flow.Flow<DateRangeQueryUiState> =
    kotlinx.coroutines.flow.flow {
      emit(DateRangeQueryUiState.Loading)
      collect { emit(it) }
    }

  fun updateFirestoreDateRangeQuery(startEpochMs: Long?, endEpochMs: Long?) {
    val next =
      if (startEpochMs == null && endEpochMs == null) {
        null
      } else {
        FirestoreDateRangeQuery(startEpochMs = startEpochMs, endEpochMs = endEpochMs)
      }
    if (_activeDateRangeQuery.value != next) {
      _activeDateRangeQuery.value = next
    }
  }

  val uploadLogsState: StateFlow<UiState<List<WebhookLog>>> =
    repository
      .observeUploadLogs(currentUserId)
      .map<List<WebhookLog>, UiState<List<WebhookLog>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing upload logs", rootError)
        emit(UiState.Error(rootError.message ?: "আপলোড লগ লোড করা যায়নি"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val devicesState: StateFlow<UiState<List<RegisteredDevice>>> =
    repository
      .observeDevices(currentUserId)
      .onEach { list ->
        val mine = list.firstOrNull { it.deviceId == currentDeviceId }
        if (mine != null) {
          if (mine.deviceName.isNotBlank()) {
            DeviceIdentityManager.saveDeviceAlias(appContext, mine.deviceName)
          }
          if (prefsStore.autoRecordCalls != mine.autoRecordEnabled) {
            prefsStore.autoRecordCalls = mine.autoRecordEnabled
          }
          if (mine.remoteSyncNonce > 0L) {
            DeviceCallFolderImporter.handleRemoteSyncRequestIfNeeded(
              appContext,
              mine.remoteSyncNonce,
            )
          }
        }
      }
      .map<List<RegisteredDevice>, UiState<List<RegisteredDevice>>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing devices", rootError)
        emit(UiState.Error(rootError.message ?: "ডিভাইস তালিকা লোড করা যায়নি"))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  init {
    if (currentUserId.isNotBlank()) {
      prefsStore.lastSignedInUserId = currentUserId
    }
    playbackManager.setAutoPlayNext(prefsStore.autoPlayNextRecording)
    playbackManager.setRepeatMode(RepeatMode.safeValueOf(prefsStore.playbackRepeatMode))
    playbackManager.onTrackCompleted = { finishedId ->
      viewModelScope.launch {
        handleTrackCompleted(finishedId)
      }
    }
    viewModelScope.launch {
      PendingCloudUploadManager.pendingCountFlow.collect { pending ->
        _deviceFolderState.update { it.copy(pendingBackupCount = pending) }
      }
    }
    viewModelScope.launch {
      PendingCloudUploadManager.isFlushingFlow.collect { flushing ->
        _deviceFolderState.update { it.copy(isSyncingCloud = flushing) }
      }
    }
    viewModelScope.launch {
      PendingCloudUploadManager.isOnlineFlow.collect { online ->
        _deviceFolderState.update { it.copy(isOnline = online) }
      }
    }
    viewModelScope.launch {
      PendingCloudUploadManager.refreshState(appContext)
      repository.ensureDefaultConfig(currentUserId, userEmail, userDisplayName)
      registerCurrentDeviceHeartbeat()
      if (prefsStore.deviceCallFolderUri.isNotBlank()) {
        DeviceCallFolderImporter.publishConnectedFolderState(appContext)
        if (prefsStore.autoImportDeviceCallFolder) {
          DeviceCallFolderImporter.importNewRecordings(
            context = appContext,
            maxFiles = 25,
            onlyModifiedWithinMs = null,
            refreshNoMedia = false,
          )
        }
      }
      if (PendingCloudUploadManager.isNetworkAvailable(appContext)) {
        runCompositeIndexVerification(showToast = false)
      }
      if (PendingCloudUploadManager.hasPendingItems(appContext) &&
        PendingCloudUploadManager.isNetworkAvailable(appContext)
      ) {
        PendingCloudUploadManager.flushPendingUploads(appContext)
      }
    }
  }

  fun onForegroundResumed() {
    viewModelScope.launch {
      PendingCloudUploadManager.refreshState(appContext)
      if (prefsStore.deviceCallFolderUri.isNotBlank() && prefsStore.autoImportDeviceCallFolder) {
        DeviceCallFolderImporter.importNewRecordings(
          context = appContext,
          maxFiles = 25,
          onlyModifiedWithinMs = null,
          refreshNoMedia = false,
        )
      }
      if (PendingCloudUploadManager.hasPendingItems(appContext) &&
        PendingCloudUploadManager.isNetworkAvailable(appContext)
      ) {
        PendingCloudUploadManager.flushPendingUploads(appContext)
      }
      registerCurrentDeviceHeartbeat()
    }
  }

  private suspend fun registerCurrentDeviceHeartbeat(autoRecordOverride: Boolean? = null): Result<String> {
    val pendingCount = PendingCloudUploadManager.pendingCountFlow.value
    val lastErr = PendingCloudUploadManager.lastErrorFlow.value?.trim().orEmpty()
    val heartbeatStatus: String? =
      if (pendingCount > 0) {
        if (lastErr.isNotEmpty()) {
          "${pendingCount}টি অপেক্ষমাণ • $lastErr".take(195)
        } else {
          "${pendingCount}টি ব্যাকআপ আপলোডের অপেক্ষায় আছে..."
        }
      } else {
        null
      }
    val result =
      repository.upsertCurrentDevice(
        userId = currentUserId,
        deviceId = currentDeviceId,
        localDeviceName = DeviceIdentityManager.getDeviceName(appContext),
        deviceModel = DeviceIdentityManager.getDeviceModel(),
        osVersion = DeviceIdentityManager.getOsVersionLabel(),
        autoRecordEnabled = autoRecordOverride ?: prefsStore.autoRecordCalls,
        folderLabel = prefsStore.deviceCallFolderLabel,
        pendingBackupCount = pendingCount.toLong(),
        remoteSyncStatus = heartbeatStatus,
      )
    result.getOrNull()?.let { authoritativeName ->
      if (authoritativeName.isNotBlank()) {
        DeviceIdentityManager.saveDeviceAlias(appContext, authoritativeName)
      }
    }
    return result
  }

  private fun autoSyncMissingCloudChunks(recordings: List<CallRecording>) {
    if (!PendingCloudUploadManager.isNetworkAvailable(appContext)) return
    val hasValidWebhook = WebsiteWebhookUploader.isValidHttpUrl(prefsStore.webhookUrl.trim())
    val staleStatusCandidates =
      if (!hasValidWebhook) {
        recordings.filter { rec ->
          rec.id.isNotBlank() &&
            (rec.audioChunkCount > 0L || rec.audioUrl.isNotBlank()) &&
            UploadStatus.safeValueOf(rec.uploadStatus) == UploadStatus.PENDING &&
            !reconciledStatusIds.contains(rec.id)
        }
      } else {
        emptyList()
      }

    val candidates =
      recordings
        .filter { rec ->
          rec.id.isNotBlank() &&
            rec.audioChunkCount == 0L &&
            rec.audioUrl.isBlank() &&
            !PendingCloudUploadManager.isRecordingQueued(rec.id) &&
            !autoSyncedAttemptIds.contains(rec.id)
        }
        .sortedBy { it.fileSizeBytes }
    if (staleStatusCandidates.isEmpty() && candidates.isEmpty()) return

    viewModelScope.launch {
      cloudSyncMutex.withLock {
        val targetUrl = prefsStore.webhookUrl.trim()
        for (rec in staleStatusCandidates) {
          if (reconciledStatusIds.contains(rec.id)) continue
          reconciledStatusIds.add(rec.id)
          repository.updateRecordingUploadStatus(
            userId = currentUserId,
            recordingId = rec.id,
            status = UploadStatus.UPLOADED,
            endpoint = targetUrl,
            httpCode = 200,
            serverResponse = "ক্লাউড ভল্টে অডিও সিঙ্ক সম্পন্ন ✓",
            uploadedAtEpochMs = rec.uploadedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
          )
        }
        for (rec in candidates) {
          if (autoSyncedAttemptIds.contains(rec.id)) continue
          val localFile =
            HiddenVaultStorage.resolvePlayableFile(
              context = appContext,
              localFilePath = rec.localFilePath,
              recordingId = rec.id,
              fileName = rec.fileName,
            ) ?: continue
          autoSyncedAttemptIds.add(rec.id)
          val chunkRes =
            repository.syncRecordingAudioChunks(
              userId = currentUserId,
              recordingId = rec.id,
              file = localFile,
              mimeType = rec.audioMimeType.ifBlank { "audio/mp4" },
            )
          if (chunkRes.isSuccess && !hasValidWebhook &&
            UploadStatus.safeValueOf(rec.uploadStatus) == UploadStatus.PENDING
          ) {
            reconciledStatusIds.add(rec.id)
            repository.updateRecordingUploadStatus(
              userId = currentUserId,
              recordingId = rec.id,
              status = UploadStatus.UPLOADED,
              endpoint = targetUrl,
              httpCode = 200,
              serverResponse = "ক্লাউড ভল্টে অডিও সিঙ্ক সম্পন্ন ✓",
              uploadedAtEpochMs = System.currentTimeMillis(),
            )
          }
        }
      }
    }
  }

  fun dialNumber(context: Context, phoneNumber: String, contactName: String) {
    val cleanNumber = phoneNumber.trim()
    if (cleanNumber.isBlank()) {
      _actionMessage.value = "কল করতে একটি ফোন নম্বর লিখুন"
      return
    }
    prefsStore.savePendingDial(cleanNumber, contactName)
    val dialIntent =
      Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(cleanNumber)}")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    try {
      context.startActivity(dialIntent)
    } catch (_: Exception) {
      _actionMessage.value = "ডিভাইসের ডায়ালার চালু করা যায়নি"
    }
  }

  fun startManualRecording(context: Context, phoneNumber: String, contactName: String) {
    val label = phoneNumber.trim().ifBlank { "সরাসরি রেকর্ডিং" }
    val direction = if (phoneNumber.isNotBlank()) CallDirection.OUTGOING else CallDirection.MANUAL
    CallRecorderService.startRecording(
      context = context,
      phoneNumber = label,
      contactName = contactName.trim(),
      direction = direction,
    )
  }

  fun stopRecording(context: Context) {
    CallRecorderService.stopRecording(context)
  }

  fun togglePlay(recording: CallRecording, queueContext: List<CallRecording> = emptyList()) {
    if (queueContext.isNotEmpty()) {
      playbackQueue = queueContext
    } else if (playbackQueue.isEmpty()) {
      playbackQueue = (recordingsState.value as? UiState.Success)?.data.orEmpty()
    }
    val localFile =
      HiddenVaultStorage.resolvePlayableFile(
        context = appContext,
        localFilePath = recording.localFilePath,
        recordingId = recording.id,
        fileName = recording.fileName,
      )
    if (localFile != null) {
      playbackManager.togglePlay(appContext, recording.id, localFile)
      return
    }

    val canProbeCloud =
      recording.audioUrl.isNotBlank() ||
        recording.audioChunkCount > 0L ||
        PendingCloudUploadManager.isNetworkAvailable(appContext)
    if (canProbeCloud) {
      playbackManager.setLoading(recording.id)
      viewModelScope.launch {
        val result = repository.downloadCloudAudioToVault(appContext, currentUserId, recording)
        result
          .onSuccess { cachedVaultFile ->
            playbackManager.togglePlay(appContext, recording.id, cachedVaultFile)
          }
          .onFailure { err ->
            playbackManager.reportError(
              recording.id,
              describeFirestoreErrorBn(err),
            )
          }
      }
      return
    }

    playbackManager.togglePlay(appContext, recording.id, null)
  }

  private fun playRecordingFresh(recording: CallRecording) {
    val localFile =
      HiddenVaultStorage.resolvePlayableFile(
        context = appContext,
        localFilePath = recording.localFilePath,
        recordingId = recording.id,
        fileName = recording.fileName,
      )
    if (localFile != null) {
      playbackManager.playFresh(appContext, recording.id, localFile)
      return
    }

    val canProbeCloud =
      recording.audioUrl.isNotBlank() ||
        recording.audioChunkCount > 0L ||
        PendingCloudUploadManager.isNetworkAvailable(appContext)
    if (canProbeCloud) {
      playbackManager.setLoading(recording.id)
      viewModelScope.launch {
        val result = repository.downloadCloudAudioToVault(appContext, currentUserId, recording)
        result
          .onSuccess { cachedVaultFile ->
            playbackManager.playFresh(appContext, recording.id, cachedVaultFile)
          }
          .onFailure { err ->
            playbackManager.reportError(
              recording.id,
              describeFirestoreErrorBn(err),
            )
          }
      }
      return
    }

    playbackManager.playFresh(appContext, recording.id, null)
  }

  private fun handleTrackCompleted(finishedId: String) {
    val state = playbackState.value
    val queue = effectivePlaybackQueue()
    if (queue.isEmpty()) {
      playbackManager.stop()
      return
    }
    if (state.repeatMode == RepeatMode.ONE) {
      val current = queue.firstOrNull { it.id == finishedId }
      if (current != null) {
        playRecordingFresh(current)
      } else {
        playbackManager.stop()
      }
      return
    }
    if (!state.autoPlayNext) {
      playbackManager.stop()
      return
    }
    val idx = queue.indexOfFirst { it.id == finishedId }
    val nextIdx = idx + 1
    when {
      nextIdx in queue.indices -> playRecordingFresh(queue[nextIdx])
      state.repeatMode == RepeatMode.ALL && queue.isNotEmpty() -> playRecordingFresh(queue.first())
      else -> playbackManager.stop()
    }
  }

  private fun effectivePlaybackQueue(): List<CallRecording> {
    if (playbackQueue.isNotEmpty()) return playbackQueue
    return (recordingsState.value as? UiState.Success)?.data.orEmpty()
  }

  fun playNextInQueue() {
    val queue = effectivePlaybackQueue()
    if (queue.isEmpty()) return
    val currentId = playbackState.value.activeRecordingId ?: playbackState.value.loadingRecordingId
    val idx = queue.indexOfFirst { it.id == currentId }
    val nextIdx = if (idx < 0) 0 else (idx + 1) % queue.size
    playRecordingFresh(queue[nextIdx])
  }

  fun playPreviousInQueue() {
    val queue = effectivePlaybackQueue()
    if (queue.isEmpty()) return
    val currentId = playbackState.value.activeRecordingId ?: playbackState.value.loadingRecordingId
    val idx = queue.indexOfFirst { it.id == currentId }
    val prevIdx = if (idx <= 0) queue.lastIndex else idx - 1
    playRecordingFresh(queue[prevIdx])
  }

  fun stopPlayback() {
    playbackManager.stop()
  }

  fun toggleAutoPlayNext() {
    val enabled = playbackManager.toggleAutoPlayNext()
    prefsStore.autoPlayNextRecording = enabled
    _actionMessage.value =
      if (enabled) "অটো-পরবর্তী কল প্লে চালু হয়েছে ✓"
      else "অটো-পরবর্তী কল প্লে বন্ধ করা হয়েছে"
  }

  fun cycleRepeatMode() {
    val mode = playbackManager.cycleRepeatMode()
    prefsStore.playbackRepeatMode = mode.name
    _actionMessage.value = mode.labelBn
  }

  fun setMinRecordingDurationSeconds(seconds: Int) {
    val clean = seconds.coerceIn(0, 120)
    prefsStore.minRecordingDurationSeconds = clean
    _minRecordingDurationSeconds.value = clean
    if (clean > 0) {
      viewModelScope.launch {
        val pruned = PendingCloudUploadManager.pruneShortQueuedItems(appContext, clean)
        _actionMessage.value =
          if (pruned > 0) {
            "${clean} সেকেন্ডের কম কল অটো-বাদ যাবে ✓ (কিউ থেকে ${pruned}টি ছোট কল পরিষ্কার হয়েছে)"
          } else {
            "${clean} সেকেন্ডের কম স্থায়ী কল অটো-বাদ যাবে ✓"
          }
      }
    } else {
      _actionMessage.value = "সব কলই সংরক্ষিত হবে"
    }
  }

  fun setSkipSilentRecordings(enabled: Boolean) {
    prefsStore.skipSilentRecordings = enabled
    _skipSilentRecordings.value = enabled
    _actionMessage.value =
      if (enabled) "OS-মিউট বা পুরোপুরি নীরব রেকর্ডিং অটো-বাদ যাবে ✓"
      else "সব রেকর্ডিংই সংরক্ষিত হবে (নীরব ফাইলসহ)"
  }

  fun setCallDirectionFilter(filter: CallDirectionFilter) {
    prefsStore.callDirectionFilter = filter
    _callFilterConfig.update { it.copy(directionFilter = filter) }
    _actionMessage.value = "কল দিকনির্দেশ ফিল্টার: ${filter.labelBn} ✓"
  }

  fun setContactFilterMode(mode: ContactFilterMode) {
    prefsStore.contactFilterMode = mode
    _callFilterConfig.update { it.copy(contactFilterMode = mode) }
    _actionMessage.value = "নম্বর ফিল্টার মোড: ${mode.labelBn} ✓"
  }

  fun addFilteredContactNumber(rawNumber: String) {
    val clean = CallRecordingFilterEvaluator.sanitizeNumberEntry(rawNumber)
    if (clean == null) {
      _actionMessage.value = "সঠিক ফোন নম্বর লিখুন (কমপক্ষে ৩ ডিজিট)"
      return
    }
    val current = _callFilterConfig.value.targetNumbers
    val updated = CallRecordingFilterEvaluator.sanitizeNumberList(listOf(clean) + current)
    if (updated.size == current.size &&
      current.any { CallRecordingFilterEvaluator.matchesNumber(it, clean) }
    ) {
      _actionMessage.value = "$clean আগেই তালিকায় আছে"
      return
    }
    prefsStore.filteredContactNumbers = updated
    _callFilterConfig.update { it.copy(targetNumbers = updated) }
    _actionMessage.value = "ফিল্টার তালিকায় যোগ হয়েছে: $clean ✓"
  }

  fun removeFilteredContactNumber(number: String) {
    val updated =
      _callFilterConfig.value.targetNumbers.filterNot {
        it == number || CallRecordingFilterEvaluator.matchesNumber(it, number)
      }
    prefsStore.filteredContactNumbers = updated
    _callFilterConfig.update { it.copy(targetNumbers = updated) }
    _actionMessage.value = "তালিকা থেকে সরানো হয়েছে: $number"
  }

  fun clearFilteredContactNumbers() {
    prefsStore.filteredContactNumbers = emptyList()
    _callFilterConfig.update { it.copy(targetNumbers = emptyList()) }
    _actionMessage.value = "ফিল্টার নম্বর তালিকা পরিষ্কার করা হয়েছে"
  }

  fun cycleCloudStorageQuotaMb() {
    val next = com.example.ui.components.nextCloudStorageQuotaMb(_cloudStorageQuotaMb.value)
    prefsStore.cloudStorageQuotaMb = next
    _cloudStorageQuotaMb.value = next
    val label = com.example.ui.components.formatQuotaLabel(next)
    _actionMessage.value = "ক্লাউড স্টোরেজ লক্ষ্যমাত্রা: $label"
  }

  fun updateBackupSchedule(
    frequency: BackupFrequency = _backupScheduleConfig.value.frequency,
    networkPolicy: BackupNetworkPolicy = _backupScheduleConfig.value.networkPolicy,
    requireCharging: Boolean = _backupScheduleConfig.value.requireCharging,
    requireBatteryNotLow: Boolean = _backupScheduleConfig.value.requireBatteryNotLow,
  ) {
    val updated =
      _backupScheduleConfig.value.copy(
        frequency = frequency,
        networkPolicy = networkPolicy,
        requireCharging = requireCharging,
        requireBatteryNotLow = requireBatteryNotLow,
        lastScheduledAtEpochMs = System.currentTimeMillis(),
      )
    prefsStore.saveBackupScheduleConfig(updated)
    _backupScheduleConfig.value = updated
    PendingUploadSyncScheduler.applySchedule(appContext, updated, replaceExisting = true)
    _actionMessage.value =
      if (frequency == BackupFrequency.MANUAL) {
        "অটো ব্যাকআপ শিডিউল বন্ধ করা হয়েছে (ম্যানুয়াল মোড)"
      } else {
        "অটো ব্যাকআপ আপডেট: ${frequency.labelBn} • ${networkPolicy.labelBn} ✓"
      }
  }

  fun triggerBackupNowFromSchedule() {
    PendingUploadSyncScheduler.enqueueImmediateSync(appContext, forceRetry = true)
    _actionMessage.value =
      if (PendingCloudUploadManager.isNetworkAvailable(appContext)) {
        "তাৎক্ষণিক ব্যাকআপ শুরু হয়েছে..."
      } else {
        "ইন্টারনেট নেই — সংযোগ এলেই স্বয়ংক্রিয়ভাবে ব্যাকআপ হবে"
      }
  }

  fun seekAudio(positionMs: Int) {
    playbackManager.seekTo(positionMs)
  }

  fun skipAudio(deltaMs: Int) {
    playbackManager.skipBy(deltaMs)
  }

  fun setPlaybackSpeed(speed: Float) {
    playbackManager.setPlaybackSpeed(speed)
  }

  fun cyclePlaybackSpeed() {
    playbackManager.cyclePlaybackSpeed()
  }

  fun toggleSpeechBoost() {
    playbackManager.toggleSpeechBoost()
  }

  fun toggleStarRecording(recordingId: String) {
    if (recordingId.isBlank()) return
    val prevStarred = recordingId in _starredIds.value
    val nextStarred = !prevStarred
    inFlightStarOverrides[recordingId] = nextStarred
    _starredIds.value = prefsStore.setRecordingStarred(currentUserId, recordingId, nextStarred)
    _actionMessage.value =
      if (nextStarred) "কলটি স্টার করা হয়েছে — দুই ফোনেই সিঙ্ক ও অটো-ডিলিট থেকে সুরক্ষিত ★"
      else "স্টার চিহ্ন সরানো হয়েছে"
    refreshStorageSummary()

    viewModelScope.launch {
      try {
        if (PendingCloudUploadManager.isRecordingQueued(recordingId)) {
          PendingCloudUploadManager.updateStarredByRecordingId(appContext, recordingId, nextStarred)
        } else {
          val res = repository.updateRecordingStarred(currentUserId, recordingId, nextStarred)
          if (res.isFailure) {
            _starredIds.value = prefsStore.setRecordingStarred(currentUserId, recordingId, prevStarred)
            _actionMessage.value = "স্টার ক্লাউডে সিঙ্ক করা যায়নি — ইন্টারনেট চেক করুন"
          }
        }
      } finally {
        inFlightStarOverrides.remove(recordingId)
      }
    }
  }

  fun toggleAutoDeleteAfter30Days(enabled: Boolean) {
    prefsStore.autoDeleteUnstarredAfter30Days = enabled
    _autoDeleteAfter30Days.value = enabled
    StorageCleanupScheduler.setEnabled(appContext, enabled)
    _actionMessage.value =
      if (enabled) "৩০ দিনের বেশি পুরোনো আনস্টার্ড লোকাল অডিও অটো-ডিলিট চালু হয়েছে (দৈনিক স্বয়ংক্রিয়) ✓"
      else "অটো-ডিলিট বন্ধ করা হয়েছে"
    if (enabled) {
      val currentList = (recordingsState.value as? UiState.Success)?.data.orEmpty()
      if (currentList.isNotEmpty()) {
        runStorageCleanupInternal(currentList, showSummaryToast = true)
      }
    }
  }

  fun runManualStorageCleanup(recordings: List<CallRecording>) {
    if (_isCleaningStorage.value) return
    runStorageCleanupInternal(recordings, showSummaryToast = true)
  }

  fun refreshStorageSummary(recordingsOverride: List<CallRecording>? = null) {
    val list =
      recordingsOverride ?: (recordingsState.value as? UiState.Success)?.data.orEmpty()
    viewModelScope.launch(Dispatchers.IO) {
      if (list.isNotEmpty()) {
        StorageCleanupManager.syncProtectedStarredPaths(appContext, currentUserId, list)
      }
      _storageSummary.value =
        StorageCleanupManager.computeSummary(
          context = appContext,
          userId = currentUserId,
          recordings = list,
        )
    }
  }

  private fun maybeRunDailyAutoCleanupAndRefreshSummary(recordings: List<CallRecording>) {
    viewModelScope.launch(Dispatchers.IO) {
      if (recordings.isNotEmpty()) {
        StorageCleanupManager.syncProtectedStarredPaths(appContext, currentUserId, recordings)
      }
      val now = System.currentTimeMillis()
      val lastCleanup = prefsStore.lastAutoCleanupEpochMs
      val dueForAutoCleanup =
        !autoCleanupAttemptedThisSession &&
          prefsStore.autoDeleteUnstarredAfter30Days &&
          recordings.isNotEmpty() &&
          now - lastCleanup >= StorageCleanupManager.DAY_MS
      if (dueForAutoCleanup) {
        autoCleanupAttemptedThisSession = true
        val res =
          StorageCleanupManager.cleanupExpiredUnstarredLocalFiles(
            context = appContext,
            userId = currentUserId,
            recordings = recordings,
            activeRecordingId = playbackState.value.activeRecordingId,
            nowEpochMs = now,
          )
        if (res.deletedCount > 0) {
          val freedMb = String.format(java.util.Locale.US, "%.1f", res.freedBytes / (1024f * 1024f))
          _actionMessage.value =
            "৩০ দিনের পুরোনো ${res.deletedCount}টি আনস্টার্ড লোকাল ফাইল ক্লিন হয়েছে ($freedMb MB মুক্ত)"
        }
      }
      _storageSummary.value =
        StorageCleanupManager.computeSummary(
          context = appContext,
          userId = currentUserId,
          recordings = recordings,
        )
    }
  }

  private fun runStorageCleanupInternal(
    recordings: List<CallRecording>,
    showSummaryToast: Boolean,
  ) {
    viewModelScope.launch {
      _isCleaningStorage.value = true
      try {
        val result =
          withContext(Dispatchers.IO) {
            StorageCleanupManager.cleanupExpiredUnstarredLocalFiles(
              context = appContext,
              userId = currentUserId,
              recordings = recordings,
              activeRecordingId = playbackState.value.activeRecordingId,
            )
          }
        val refreshed =
          withContext(Dispatchers.IO) {
            StorageCleanupManager.computeSummary(
              context = appContext,
              userId = currentUserId,
              recordings = recordings,
            )
          }
        _storageSummary.value = refreshed
        if (showSummaryToast) {
          _actionMessage.value =
            if (result.deletedCount > 0) {
              val freedMb =
                String.format(java.util.Locale.US, "%.1f", result.freedBytes / (1024f * 1024f))
              "${result.deletedCount}টি পুরোনো আনস্টার্ড অডিও ফাইল মুছে $freedMb MB জায়গা খালি হয়েছে ✓"
            } else {
              "৩০ দিনের বেশি পুরোনো কোনো আনস্টার্ড লোকাল ফাইল পাওয়া যায়নি"
            }
        }
      } finally {
        _isCleaningStorage.value = false
      }
    }
  }

  fun shareRecording(activityContext: Context, recording: CallRecording) {
    if (_sharingRecordingId.value != null) return
    viewModelScope.launch {
      _sharingRecordingId.value = recording.id
      try {
        var playable =
          withContext(Dispatchers.IO) {
            HiddenVaultStorage.resolvePlayableFile(
              context = appContext,
              localFilePath = recording.localFilePath,
              recordingId = recording.id,
              fileName = recording.fileName,
            )
          }
        if (playable == null && (recording.audioUrl.isNotBlank() || recording.audioChunkCount > 0L)) {
          val downloadRes = repository.downloadCloudAudioToVault(appContext, currentUserId, recording)
          playable = downloadRes.getOrNull()
          if (playable == null) {
            _actionMessage.value =
              downloadRes.exceptionOrNull()?.localizedMessage ?: "শেয়ার করার জন্য ক্লাউড থেকে অডিও নামানো যায়নি"
            return@launch
          }
        }
        if (playable == null || !playable.exists() || playable.length() <= 0L) {
          _actionMessage.value = "শেয়ার করার মতো অডিও ফাইল পাওয়া যায়নি"
          return@launch
        }
        val shareFile = AudioShareHelper.prepareShareFile(appContext, playable, recording)
        val launched = AudioShareHelper.launchShareSheet(activityContext, shareFile, recording)
        if (launched.isFailure) {
          _actionMessage.value = "শেয়ার স্ক্রিন খোলা যায়নি: ${launched.exceptionOrNull()?.localizedMessage ?: "ত্রুটি"}"
        }
      } catch (e: Exception) {
        _actionMessage.value = "অডিও শেয়ার করতে সমস্যা হয়েছে: ${e.localizedMessage ?: "ত্রুটি"}"
      } finally {
        _sharingRecordingId.value = null
      }
    }
  }

  fun downloadRecordingToDevice(
    recording: CallRecording,
    onRequestLegacyPicker: ((sourceFile: java.io.File, fileName: String, mimeType: String) -> Unit)? = null,
  ) {
    if (_downloadingRecordingId.value != null) return
    viewModelScope.launch {
      _downloadingRecordingId.value = recording.id
      try {
        var playable =
          withContext(Dispatchers.IO) {
            HiddenVaultStorage.resolvePlayableFile(
              context = appContext,
              localFilePath = recording.localFilePath,
              recordingId = recording.id,
              fileName = recording.fileName,
            )
          }
        if (playable == null && (recording.audioUrl.isNotBlank() || recording.audioChunkCount > 0L)) {
          val downloadRes = repository.downloadCloudAudioToVault(appContext, currentUserId, recording)
          playable = downloadRes.getOrNull()
          if (playable == null) {
            _actionMessage.value =
              downloadRes.exceptionOrNull()?.localizedMessage ?: "ক্লাউড থেকে অডিও ডাউনলোড করা যায়নি"
            return@launch
          }
        }
        if (playable == null || !playable.exists() || playable.length() <= 0L) {
          _actionMessage.value = "ডাউনলোড করার মতো অডিও ফাইল পাওয়া যায়নি"
          return@launch
        }
        val outcomeRes = AudioShareHelper.saveToDeviceDownloads(appContext, playable, recording)
        outcomeRes
          .onSuccess { outcome ->
            when (outcome) {
              is AudioShareHelper.DownloadOutcome.SavedToDownloads -> {
                _actionMessage.value =
                  "${outcome.folderLabel} ফোল্ডারে সেভ হয়েছে: ${outcome.fileName} ✓"
              }
              is AudioShareHelper.DownloadOutcome.NeedsDocumentPicker -> {
                if (onRequestLegacyPicker != null) {
                  onRequestLegacyPicker(outcome.sourceFile, outcome.fileName, outcome.mimeType)
                } else {
                  _actionMessage.value = "এই ফোনে ফাইল সেভ লোকেশন নির্বাচন করা সম্ভব হয়নি"
                }
              }
            }
          }
          .onFailure { err ->
            _actionMessage.value =
              "অডিও ডাউনলোড ব্যর্থ: ${err.localizedMessage ?: "ত্রুটি"}"
          }
      } catch (e: Exception) {
        _actionMessage.value = "অডিও ডাউনলোড করতে সমস্যা হয়েছে: ${e.localizedMessage ?: "ত্রুটি"}"
      } finally {
        _downloadingRecordingId.value = null
      }
    }
  }

  fun finishLegacyAudioDownload(
    sourceFile: java.io.File,
    targetUri: android.net.Uri,
    displayName: String,
  ) {
    viewModelScope.launch {
      AudioShareHelper.copyFileToUri(appContext, sourceFile, targetUri)
        .onSuccess {
          _actionMessage.value = "অডিও সেভ হয়েছে: $displayName ✓"
        }
        .onFailure { err ->
          _actionMessage.value = "অডিও সেভ ব্যর্থ: ${err.localizedMessage ?: "ত্রুটি"}"
        }
    }
  }

  fun exportCsvReport(
    activityContext: Context,
    recordings: List<CallRecording>,
    deviceNameResolver: (CallRecording) -> String = { it.deviceName },
  ) {
    if (_isExportingCsv.value) return
    if (recordings.isEmpty()) {
      _actionMessage.value = "এক্সপোর্ট করার মতো কোনো কল রেকর্ডিং নেই"
      return
    }
    viewModelScope.launch {
      _isExportingCsv.value = true
      try {
        val file =
          CsvReportExporter.writeReportFile(
            context = appContext,
            recordings = recordings,
            deviceNameResolver = deviceNameResolver,
          )
        val res =
          CsvReportExporter.launchShareChooser(
            activityContext = activityContext,
            reportFile = file,
            recordCount = recordings.size,
          )
        if (res.isFailure) {
          _actionMessage.value =
            "CSV শেয়ার স্ক্রিন খোলা যায়নি: ${res.exceptionOrNull()?.localizedMessage ?: "ত্রুটি"}"
        } else {
          _actionMessage.value = "${recordings.size}টি কলের CSV রিপোর্ট তৈরি হয়েছে ✓"
        }
      } catch (e: Exception) {
        _actionMessage.value = "CSV রিপোর্ট তৈরি ব্যর্থ: ${e.localizedMessage ?: "ত্রুটি"}"
      } finally {
        _isExportingCsv.value = false
      }
    }
  }

  private fun generateBackupPayload(
    format: BackupExportFormat,
    recordings: List<CallRecording>,
    scopeKey: String,
    useBengaliCsvHeaders: Boolean,
    deviceNameResolver: (CallRecording) -> String,
  ): String {
    val starredSnapshot = _starredIds.value
    return when (format) {
      BackupExportFormat.CSV ->
        if (useBengaliCsvHeaders) {
          CsvReportExporter.buildCsvContent(recordings, deviceNameResolver, starredSnapshot)
        } else {
          buildRecordingsCsv(recordings, deviceNameResolver, starredSnapshot)
        }
      BackupExportFormat.JSON ->
        buildRecordingsJson(
          recordings = recordings,
          resolveDeviceLabel = deviceNameResolver,
          starredIds = starredSnapshot,
          scope = scopeKey,
        )
      BackupExportFormat.EXCEL ->
        buildRecordingsExcelXml(recordings, deviceNameResolver)
    }
  }

  fun exportBackupToUri(
    destinationUri: Uri,
    format: BackupExportFormat,
    scopeKey: String,
    scopeLabelBn: String,
    recordings: List<CallRecording>,
    useBengaliCsvHeaders: Boolean = true,
    deviceNameResolver: (CallRecording) -> String = { it.deviceName },
  ) {
    if (_isExportingCsv.value) return
    if (recordings.isEmpty()) {
      _actionMessage.value = "এক্সপোর্ট করার মতো কোনো কল রেকর্ডিং নেই"
      return
    }
    viewModelScope.launch {
      _isExportingCsv.value = true
      try {
        val payload =
          withContext(Dispatchers.Default) {
            generateBackupPayload(
              format = format,
              recordings = recordings,
              scopeKey = scopeKey,
              useBengaliCsvHeaders = useBengaliCsvHeaders,
              deviceNameResolver = deviceNameResolver,
            )
          }
        val res = CsvReportExporter.writeBackupToUri(appContext, destinationUri, payload)
        if (res.isSuccess) {
          val sizeText = formatFileSize(res.getOrDefault(0L))
          _actionMessage.value =
            "${scopeLabelBn} (${recordings.size}টি) ${format.labelBn} ব্যাকআপ সেভ হয়েছে ($sizeText) ✓"
        } else {
          _actionMessage.value =
            "${format.labelBn} ব্যাকআপ সেভ ব্যর্থ: ${res.exceptionOrNull()?.localizedMessage ?: "ত্রুটি"}"
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _actionMessage.value =
          "${format.labelBn} ব্যাকআপ তৈরি ব্যর্থ: ${e.localizedMessage ?: "ত্রুটি"}"
      } finally {
        _isExportingCsv.value = false
      }
    }
  }

  fun shareBackupFile(
    activityContext: Context,
    format: BackupExportFormat,
    scopeKey: String,
    scopeLabelBn: String,
    recordings: List<CallRecording>,
    useBengaliCsvHeaders: Boolean = true,
    deviceNameResolver: (CallRecording) -> String = { it.deviceName },
  ) {
    if (_isExportingCsv.value) return
    if (recordings.isEmpty()) {
      _actionMessage.value = "শেয়ার করার মতো কোনো কল রেকর্ডিং নেই"
      return
    }
    viewModelScope.launch {
      _isExportingCsv.value = true
      try {
        val payload =
          withContext(Dispatchers.Default) {
            generateBackupPayload(
              format = format,
              recordings = recordings,
              scopeKey = scopeKey,
              useBengaliCsvHeaders = useBengaliCsvHeaders,
              deviceNameResolver = deviceNameResolver,
            )
          }
        val fileName =
          buildBackupFileName(
            scopeKey = "$scopeKey-backup",
            extension = format.extension,
          )
        val file = CsvReportExporter.writeBackupFile(appContext, fileName, payload)
        val res =
          CsvReportExporter.launchBackupShareChooser(
            activityContext = activityContext,
            backupFile = file,
            format = format,
            recordCount = recordings.size,
            scopeLabelBn = scopeLabelBn,
          )
        if (res.isFailure) {
          _actionMessage.value =
            "${format.labelBn} শেয়ার স্ক্রিন খোলা যায়নি: ${res.exceptionOrNull()?.localizedMessage ?: "ত্রুটি"}"
        } else {
          val sizeText = formatFileSize(file.length())
          _actionMessage.value =
            "${scopeLabelBn} (${recordings.size}টি) ${format.labelBn} ব্যাকআপ প্রস্তুত ($sizeText) ✓"
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _actionMessage.value =
          "${format.labelBn} ব্যাকআপ শেয়ার ব্যর্থ: ${e.localizedMessage ?: "ত্রুটি"}"
      } finally {
        _isExportingCsv.value = false
      }
    }
  }

  fun downloadRecentCloudRecordings(
    recordings: List<CallRecording>,
    maxCount: Int = 20,
  ) {
    if (downloadAllJob?.isActive == true) {
      _actionMessage.value = "সাম্প্রতিক কল ডাউনলোড ইতিমধ্যেই চলছে..."
      return
    }
    if (!PendingCloudUploadManager.isNetworkAvailable(appContext)) {
      _actionMessage.value = "ইন্টারনেট নেই — অফলাইন ডাউনলোডের জন্য Wi-Fi বা মোবাইল ডাটা চালু করুন"
      return
    }
    downloadAllJob =
      viewModelScope.launch {
        val targets =
          withContext(Dispatchers.IO) {
            recordings
              .asSequence()
              .filter { it.id.isNotBlank() && (it.audioUrl.isNotBlank() || it.audioChunkCount > 0L) }
              .take(maxCount)
              .filter { rec ->
                HiddenVaultStorage.resolvePlayableFile(
                  context = appContext,
                  localFilePath = rec.localFilePath,
                  recordingId = rec.id,
                  fileName = rec.fileName,
                ) == null
              }
              .toList()
          }

        if (targets.isEmpty()) {
          _actionMessage.value = "সাম্প্রতিক সব ক্লাউড কল ইতিমধ্যেই অফলাইনে সংরক্ষিত আছে ✓"
          return@launch
        }

        val total = targets.size
        var done = 0
        var downloaded = 0
        var failed = 0
        _downloadAllProgress.value = 0 to total
        try {
          for (rec in targets) {
            if (!PendingCloudUploadManager.isNetworkAvailable(appContext)) {
              failed += (total - done)
              break
            }
            val result = repository.downloadCloudAudioToVault(appContext, currentUserId, rec)
            if (result.isSuccess) {
              downloaded += 1
            } else {
              failed += 1
            }
            done += 1
            _downloadAllProgress.value = done to total
          }
          refreshStorageSummary(recordings)
          _actionMessage.value =
            when {
              downloaded > 0 && failed == 0 ->
                "${downloaded}টি সাম্প্রতিক কল অফলাইনে শোনার জন্য ডাউনলোড সম্পন্ন ✓"
              downloaded > 0 ->
                "${downloaded}টি ডাউনলোড হয়েছে, ${failed}টি ব্যর্থ হয়েছে"
              else ->
                "ক্লাউড থেকে অডিও ডাউনলোড করা যায়নি — একটু পর আবার চেষ্টা করুন"
            }
        } finally {
          _downloadAllProgress.value = null
        }
      }
  }

  fun retryAllPendingUploads(recordings: List<CallRecording>) {
    if (!PendingCloudUploadManager.isNetworkAvailable(appContext)) {
      PendingUploadSyncScheduler.enqueueImmediateSync(appContext, forceRetry = true)
      PendingUploadSyncScheduler.ensurePeriodicSync(appContext)
      _actionMessage.value = "ইন্টারনেট নেই — Wi-Fi বা মোবাইল ডাটা চালু হলেই WorkManager অটো সিঙ্ক করবে"
      return
    }
    viewModelScope.launch {
      val hasQueue = PendingCloudUploadManager.hasPendingItems(appContext)
      var flushedCount = 0
      if (hasQueue) {
        flushedCount = PendingCloudUploadManager.flushPendingUploads(appContext, forceRetry = true)
      }
      val hasValidWebhook = WebsiteWebhookUploader.isValidHttpUrl(prefsStore.webhookUrl.trim())
      val remainingRemote =
        recordings.filter {
          val st = UploadStatus.safeValueOf(it.uploadStatus)
          val needsChunks = it.audioChunkCount == 0L && it.audioUrl.isBlank()
          val needsWebhook = hasValidWebhook && (st == UploadStatus.PENDING || st == UploadStatus.FAILED)
          !PendingCloudUploadManager.isRecordingQueued(it.id) &&
            (needsChunks || needsWebhook || st == UploadStatus.FAILED)
        }
      if (remainingRemote.isNotEmpty()) {
        uploadAllPending(remainingRemote)
      } else if (hasQueue) {
        val lastErr = PendingCloudUploadManager.lastErrorFlow.value
        _actionMessage.value =
          when {
            flushedCount > 0 -> "${flushedCount}টি রেকর্ডিং ক্লাউডে সিঙ্ক সম্পন্ন ✓"
            !lastErr.isNullOrBlank() -> lastErr
            else -> "কিউতে থাকা রেকর্ডিং সিঙ্ক করার চেষ্টা সম্পন্ন হয়েছে"
          }
      } else {
        _actionMessage.value = "সিঙ্ক করার মতো কোনো অপেক্ষমাণ রেকর্ডিং নেই ✓"
      }
    }
  }

  fun retryFailedUploads(recordings: List<CallRecording>) {
    if (!PendingCloudUploadManager.isNetworkAvailable(appContext)) {
      PendingUploadSyncScheduler.enqueueImmediateSync(appContext, forceRetry = true)
      PendingUploadSyncScheduler.ensurePeriodicSync(appContext)
      _actionMessage.value = "ইন্টারনেট নেই — Wi-Fi বা মোবাইল ডাটা চালু হলেই WorkManager অটো সিঙ্ক করবে"
      return
    }
    viewModelScope.launch {
      val hasQueue = PendingCloudUploadManager.hasPendingItems(appContext)
      var flushedCount = 0
      if (hasQueue) {
        flushedCount = PendingCloudUploadManager.flushPendingUploads(appContext, forceRetry = true)
      }
      val failedRemote =
        recordings.filter {
          !PendingCloudUploadManager.isRecordingQueued(it.id) &&
            UploadStatus.safeValueOf(it.uploadStatus) == UploadStatus.FAILED
        }
      if (failedRemote.isNotEmpty()) {
        uploadAllPending(failedRemote)
      } else if (flushedCount > 0) {
        _actionMessage.value = "${flushedCount}টি ব্যর্থ রেকর্ডিং পুনরায় সিঙ্ক হয়েছে ✓"
      } else {
        val lastErr = PendingCloudUploadManager.lastErrorFlow.value
        _actionMessage.value =
          if (!lastErr.isNullOrBlank()) lastErr
          else "পুনরায় চেষ্টা করার মতো কোনো ব্যর্থ আপলোড নেই ✓"
      }
    }
  }

  fun uploadRecordingToWebsite(recording: CallRecording) {
    val targetUrl = prefsStore.webhookUrl.trim()
    if (recording.id.isBlank()) return

    val localFile =
      HiddenVaultStorage.resolvePlayableFile(
        context = appContext,
        localFilePath = recording.localFilePath,
        recordingId = recording.id,
        fileName = recording.fileName,
      )

    viewModelScope.launch {
      _uploadingIds.update { it + recording.id }

      if (PendingCloudUploadManager.isRecordingQueued(recording.id)) {
        val flushed =
          PendingCloudUploadManager.flushPendingUploads(
            context = appContext,
            forceRetry = true,
            prioritizeRecordingId = recording.id,
          )
        _uploadingIds.update { it - recording.id }
        val lastErr = PendingCloudUploadManager.lastErrorFlow.value
        _actionMessage.value =
          when {
            flushed > 0 && !PendingCloudUploadManager.isRecordingQueued(recording.id) ->
              "ফোনের রেকর্ডিং আপনার অ্যাকাউন্ট ক্লাউডে সিঙ্ক হয়েছে ✓"
            flushed > 0 ->
              "অন্যান্য ${flushed}টি রেকর্ডিং সিঙ্ক হয়েছে — এই রেকর্ডিংটি আবার চেষ্টা চলছে"
            !PendingCloudUploadManager.isNetworkAvailable(appContext) ->
              "ইন্টারনেট নেই — রেকর্ডিং ফোনের ভেতরে আপনার অ্যাকাউন্টে নিরাপদে সেভ আছে"
            !lastErr.isNullOrBlank() -> lastErr
            else -> "রেকর্ডিংটি সিঙ্ক করার চেষ্টা চলছে — অনুগ্রহ করে একটু পর আবার দেখুন"
          }
        return@launch
      }

      if (localFile == null || !localFile.exists() || localFile.length() <= 0L) {
        _uploadingIds.update { it - recording.id }
        val sourceDevice = recording.deviceName.trim()
        _actionMessage.value =
          if (sourceDevice.isNotBlank() && recording.deviceId.isNotBlank() &&
            recording.deviceId != DeviceIdentityManager.getDeviceId(appContext)
          ) {
            "অডিও ফাইলটি $sourceDevice-এ আছে — ওই ফোনে CallSync খুলে সিঙ্ক করুন"
          } else {
            "এই ডিভাইসের গোপন ভল্টে অডিও ফাইল পাওয়া যায়নি"
          }
        return@launch
      }

      if (recording.audioChunkCount == 0L) {
        val chunkRes =
          repository.syncRecordingAudioChunks(
            userId = currentUserId,
            recordingId = recording.id,
            file = localFile,
            mimeType = recording.audioMimeType.ifBlank { "audio/mp4" },
          )
        if (!WebsiteWebhookUploader.isValidHttpUrl(targetUrl)) {
          if (chunkRes.isSuccess) {
            reconciledStatusIds.add(recording.id)
            repository.updateRecordingUploadStatus(
              userId = currentUserId,
              recordingId = recording.id,
              status = UploadStatus.UPLOADED,
              endpoint = targetUrl,
              httpCode = 200,
              serverResponse = "ক্লাউড ভল্টে অডিও সিঙ্ক সম্পন্ন ✓",
              uploadedAtEpochMs = System.currentTimeMillis(),
            )
            SyncNotificationHelper.notifyRecordingReachedWebsite(
              context = appContext,
              recordingId = recording.id,
              contactName = recording.contactName,
              phoneNumber = recording.phoneNumber,
              callDirection = recording.callDirection,
              durationSeconds = recording.durationSeconds,
              deviceName = recording.deviceName.ifBlank { DeviceIdentityManager.getDeviceName(appContext) },
              viaWebhook = false,
            )
          }
          _uploadingIds.update { it - recording.id }
          _actionMessage.value =
            if (chunkRes.isSuccess) "অডিও ওয়েবসাইট ক্লাউড ভল্টে সিঙ্ক হয়েছে ✓"
            else "Firestore ব্যর্থ: ${describeFirestoreErrorBn(chunkRes.exceptionOrNull())}"
          return@launch
        }
      }

      if (!WebsiteWebhookUploader.isValidHttpUrl(targetUrl)) {
        _uploadingIds.update { it - recording.id }
        _actionMessage.value = "অডিও ওয়েবসাইট ভল্টে আছে (ওয়েবহুকের জন্য 'ওয়েবসাইট সেটআপ' দেখুন)"
        return@launch
      }

      repository.updateRecordingUploadStatus(
        userId = currentUserId,
        recordingId = recording.id,
        status = UploadStatus.UPLOADING,
        endpoint = targetUrl,
        httpCode = 0,
        serverResponse = "ওয়েবসাইটে পাঠানো হচ্ছে...",
        uploadedAtEpochMs = 0L,
      )

      val outcome =
        webhookUploader.uploadRecording(
          file = localFile,
          recording = recording,
          recordingId = recording.id,
          webhookUrl = targetUrl,
          authToken = prefsStore.webhookAuthToken,
        )

      val nextStatus = if (outcome.success) UploadStatus.UPLOADED else UploadStatus.FAILED
      val uploadedAt = if (outcome.success) System.currentTimeMillis() else 0L
      val finalServerMsg =
        if (outcome.success) outcome.message
        else "ওয়েবসাইট ওয়েবহুক ব্যর্থ (Firestore ✓): ${outcome.message}"
      repository.updateRecordingUploadStatus(
        userId = currentUserId,
        recordingId = recording.id,
        status = nextStatus,
        endpoint = targetUrl,
        httpCode = outcome.httpCode,
        serverResponse = finalServerMsg,
        uploadedAtEpochMs = uploadedAt,
        audioUrl = outcome.blobUrl,
      )

      repository.addUploadLog(
        currentUserId,
        WebhookLog(
          userId = currentUserId,
          recordingId = recording.id,
          fileName = recording.fileName,
          targetUrl = targetUrl,
          httpStatus = outcome.httpCode.toLong(),
          success = outcome.success,
          responseMessage = outcome.message,
          durationMs = outcome.durationMs,
        ),
      )

      if (outcome.success) {
        SyncNotificationHelper.notifyRecordingReachedWebsite(
          context = appContext,
          recordingId = recording.id,
          contactName = recording.contactName,
          phoneNumber = recording.phoneNumber,
          callDirection = recording.callDirection,
          durationSeconds = recording.durationSeconds,
          deviceName = recording.deviceName.ifBlank { DeviceIdentityManager.getDeviceName(appContext) },
          viaWebhook = true,
        )
      }

      _uploadingIds.update { it - recording.id }
      _actionMessage.value =
        if (outcome.success) {
          "রেকর্ডিং সফলভাবে ওয়েবসাইটে পাঠানো হয়েছে (HTTP ${outcome.httpCode})"
        } else {
          "ওয়েব ক্লাউডে আছে, তবে ওয়েবহুক ব্যর্থ: ${outcome.message}"
        }
    }
  }

  fun uploadAllPending(recordings: List<CallRecording>) {
    if (batchUploadJob?.isActive == true) {
      _actionMessage.value = "একটি ব্যাচ আপলোড ইতিমধ্যে চলছে..."
      return
    }
    val remotePending =
      recordings.filter {
        val status = UploadStatus.safeValueOf(it.uploadStatus)
        !PendingCloudUploadManager.isRecordingQueued(it.id) &&
          (status == UploadStatus.PENDING ||
            status == UploadStatus.FAILED ||
            (it.audioChunkCount == 0L && it.audioUrl.isBlank()))
      }
    val hasQueued = PendingCloudUploadManager.hasPendingItems(appContext)
    if (remotePending.isEmpty() && !hasQueued) {
      _actionMessage.value = "সিঙ্ক করার মতো কোনো অপেক্ষমাণ রেকর্ডিং নেই"
      return
    }
    if (remotePending.size == 1 && !hasQueued) {
      uploadRecordingToWebsite(remotePending.first())
      return
    }

    batchUploadJob =
      viewModelScope.launch {
        val queueFlushed =
          if (hasQueued) {
            PendingCloudUploadManager.flushPendingUploads(appContext, forceRetry = true)
          } else {
            0
          }
        val pending =
          remotePending.filter { !PendingCloudUploadManager.isRecordingQueued(it.id) }
        val batchId =
          "batch_${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}"
        val targetUrl = prefsStore.webhookUrl.trim()
        val hasValidWebhook = WebsiteWebhookUploader.isValidHttpUrl(targetUrl)
        val succeeded = mutableListOf<Pair<CallRecording, Boolean>>()
        var lastChunkError: Throwable? = null
        var lastWebhookError: String? = null
        var skippedRemoteFiles = 0

        for (recording in pending) {
          if (recording.id.isBlank()) continue
          val localFile =
            HiddenVaultStorage.resolvePlayableFile(
              context = appContext,
              localFilePath = recording.localFilePath,
              recordingId = recording.id,
              fileName = recording.fileName,
            )
          if (localFile == null || !localFile.exists() || localFile.length() <= 0L) {
            skippedRemoteFiles += 1
            continue
          }

          _uploadingIds.update { it + recording.id }
          try {
            var chunksReady = recording.audioChunkCount > 0L
            if (!chunksReady) {
              val chunkRes =
                repository.syncRecordingAudioChunks(
                  userId = currentUserId,
                  recordingId = recording.id,
                  file = localFile,
                  mimeType = recording.audioMimeType.ifBlank { "audio/mp4" },
                )
              chunksReady = chunkRes.isSuccess
              if (chunkRes.isSuccess) {
                PendingCloudUploadManager.recordSuccessfulSync(appContext)
              } else {
                lastChunkError = chunkRes.exceptionOrNull()
              }
            }

            if (!hasValidWebhook) {
              if (chunksReady) {
                reconciledStatusIds.add(recording.id)
                repository.updateRecordingUploadStatus(
                  userId = currentUserId,
                  recordingId = recording.id,
                  status = UploadStatus.UPLOADED,
                  endpoint = targetUrl,
                  httpCode = 200,
                  serverResponse = "ক্লাউড ভল্টে অডিও সিঙ্ক সম্পন্ন ✓",
                  uploadedAtEpochMs = System.currentTimeMillis(),
                )
                succeeded += (recording to false)
              }
              continue
            }

            repository.updateRecordingUploadStatus(
              userId = currentUserId,
              recordingId = recording.id,
              status = UploadStatus.UPLOADING,
              endpoint = targetUrl,
              httpCode = 0,
              serverResponse = "ব্যাচ হিসেবে ওয়েবসাইটে পাঠানো হচ্ছে...",
              uploadedAtEpochMs = 0L,
            )

            val outcome =
              webhookUploader.uploadRecording(
                file = localFile,
                recording = recording,
                recordingId = recording.id,
                webhookUrl = targetUrl,
                authToken = prefsStore.webhookAuthToken,
                suppressIndividualPush = true,
                batchId = batchId,
              )

            val nextStatus = if (outcome.success) UploadStatus.UPLOADED else UploadStatus.FAILED
            val uploadedAt = if (outcome.success) System.currentTimeMillis() else 0L
            val serverMsg =
              when {
                outcome.success -> outcome.message
                chunksReady -> "ওয়েবসাইট ওয়েবহুক ব্যর্থ (Firestore ✓): ${outcome.message}"
                else -> outcome.message
              }
            if (!outcome.success) {
              lastWebhookError = outcome.message
            }
            repository.updateRecordingUploadStatus(
              userId = currentUserId,
              recordingId = recording.id,
              status = nextStatus,
              endpoint = targetUrl,
              httpCode = outcome.httpCode,
              serverResponse = serverMsg,
              uploadedAtEpochMs = uploadedAt,
              audioUrl = outcome.blobUrl,
            )

            repository.addUploadLog(
              currentUserId,
              WebhookLog(
                userId = currentUserId,
                recordingId = recording.id,
                fileName = recording.fileName,
                targetUrl = targetUrl,
                httpStatus = outcome.httpCode.toLong(),
                success = outcome.success,
                responseMessage = outcome.message,
                durationMs = outcome.durationMs,
              ),
            )

            if (outcome.success) {
              PendingCloudUploadManager.recordSuccessfulSync(appContext)
              succeeded += (recording to true)
            } else if (chunksReady && recording.audioChunkCount == 0L) {
              succeeded += (recording to false)
            }
          } finally {
            _uploadingIds.update { it - recording.id }
          }
        }

        val deviceName = DeviceIdentityManager.getDeviceName(appContext)
        if (succeeded.size >= 2) {
          val recIds = succeeded.map { it.first.id }
          val totalDuration = succeeded.sumOf { it.first.durationSeconds }
          val latest = succeeded.last().first
          val latestLabel = latest.contactName.ifBlank { latest.phoneNumber.ifBlank { "কল রেকর্ডিং" } }
          val anyViaWebhook = succeeded.any { it.second }
          val deviceCount = repository.getActiveDeviceCount(currentUserId)

          SyncNotificationHelper.notifyBatchUploadedToWebsite(
            context = appContext,
            recordingIds = recIds,
            latestCallerLabel = latestLabel,
            viaWebhook = anyViaWebhook,
            batchId = batchId,
            totalDurationSeconds = totalDuration,
            sourceDeviceName = deviceName,
            targetDeviceCount = deviceCount,
          )

          repository.createSyncBatchNotification(
            userId = currentUserId,
            batchId = batchId,
            sourceDeviceId = currentDeviceId,
            sourceDeviceName = deviceName,
            recordingIds = recIds,
            recordingCount = recIds.size.toLong(),
            totalDurationSeconds = totalDuration,
            latestCallerLabel = latestLabel,
            viaWebhook = anyViaWebhook,
            targetDeviceCount = deviceCount.toLong(),
          )

          webhookUploader.sendBatchPushNotification(
            webhookUrl = prefsStore.webhookUrl,
            authToken = prefsStore.webhookAuthToken,
            userId = currentUserId,
            batchId = batchId,
            recordingIds = recIds,
            recordingCount = recIds.size,
            totalDurationSeconds = totalDuration,
            latestCallerLabel = latestLabel,
            sourceDeviceId = currentDeviceId,
            sourceDeviceName = deviceName,
            viaWebhook = anyViaWebhook,
          )

          _actionMessage.value =
            "${succeeded.size}টি রেকর্ডিং একসাথে সিঙ্ক ও সব ডিভাইসে ব্যাচ নোটিফিকেশন পাঠানো হয়েছে ✓"
        } else if (succeeded.size == 1) {
          val (onlyRec, viaWebhook) = succeeded.first()
          val onlyDevName = onlyRec.deviceName.ifBlank { deviceName }
          SyncNotificationHelper.notifyRecordingReachedWebsite(
            context = appContext,
            recordingId = onlyRec.id,
            contactName = onlyRec.contactName,
            phoneNumber = onlyRec.phoneNumber,
            callDirection = onlyRec.callDirection,
            durationSeconds = onlyRec.durationSeconds,
            deviceName = onlyDevName,
            viaWebhook = viaWebhook,
          )
          if (viaWebhook) {
            val singleCaller =
              onlyRec.contactName.ifBlank { onlyRec.phoneNumber.ifBlank { "কল রেকর্ডিং" } }
            webhookUploader.sendBatchPushNotification(
              webhookUrl = prefsStore.webhookUrl,
              authToken = prefsStore.webhookAuthToken,
              userId = currentUserId,
              batchId = batchId,
              recordingIds = listOf(onlyRec.id),
              recordingCount = 1,
              totalDurationSeconds = onlyRec.durationSeconds,
              latestCallerLabel = singleCaller,
              sourceDeviceId = currentDeviceId,
              sourceDeviceName = onlyDevName,
              viaWebhook = true,
            )
          }
          _actionMessage.value = "১টি রেকর্ডিং ওয়েবসাইটে পাঠানো হয়েছে ✓"
        } else if (queueFlushed > 0) {
          _actionMessage.value = "${queueFlushed}টি অপেক্ষমাণ রেকর্ডিং ক্লাউডে সিঙ্ক সম্পন্ন হয়েছে ✓"
        } else {
          val queueErr = PendingCloudUploadManager.lastErrorFlow.value
          _actionMessage.value =
            when {
              lastChunkError != null ->
                "Firestore ব্যর্থ: ${describeFirestoreErrorBn(lastChunkError)}"
              !queueErr.isNullOrBlank() -> queueErr
              !lastWebhookError.isNullOrBlank() ->
                "ওয়েবসাইট ওয়েবহুক ব্যর্থ: $lastWebhookError"
              skippedRemoteFiles > 0 ->
                "${skippedRemoteFiles}টি রেকর্ডিংয়ের অডিও অন্য ডিভাইসে আছে — ওই ফোনে CallSync খুলে সিঙ্ক করুন"
              else -> "কোনো অপেক্ষমাণ রেকর্ডিং আপলোড করা যায়নি"
            }
        }
      }
  }

  fun updateRecordingDetails(
    recordingId: String,
    contactName: String,
    notes: String,
    tags: List<String> = emptyList(),
    phoneNumber: String? = null,
  ) {
    viewModelScope.launch {
      if (PendingCloudUploadManager.isRecordingQueued(recordingId)) {
        val ok =
          PendingCloudUploadManager.updateMetadataByRecordingId(
            context = appContext,
            recordingId = recordingId,
            contactName = contactName,
            notes = notes,
            tags = tags,
            phoneNumber = phoneNumber,
          )
        _actionMessage.value =
          if (ok) "ফোনের রেকর্ডিংয়ের নম্বর, নোট ও ট্যাগ সংরক্ষিত হয়েছে"
          else "আপডেট করা যায়নি"
        return@launch
      }
      val result =
        repository.updateRecordingMetadata(
          userId = currentUserId,
          recordingId = recordingId,
          contactName = contactName,
          notes = notes,
          tags = tags,
          phoneNumber = phoneNumber,
        )
      _actionMessage.value =
        if (result.isSuccess) "নম্বর, নোট ও ট্যাগ আপডেট হয়েছে ✓"
        else result.exceptionOrNull()?.localizedMessage ?: "আপডেট করা যায়নি"
    }
  }

  fun deleteRecording(recording: CallRecording) {
    if (playbackState.value.activeRecordingId == recording.id) {
      playbackManager.stop()
    }
    viewModelScope.launch {
      val removedFromQueue = PendingCloudUploadManager.removeByRecordingId(appContext, recording.id)
      deleteLocalHiddenCopies(recording)
      _starredIds.value = prefsStore.removeStarredRecording(currentUserId, recording.id)
      if (removedFromQueue) {
        repository.deleteRecording(currentUserId, recording.id)
        _actionMessage.value = "ফোনের রেকর্ডিং মুছে ফেলা হয়েছে"
        return@launch
      }
      val result = repository.deleteRecording(currentUserId, recording.id)
      _actionMessage.value =
        if (result.isSuccess) "রেকর্ডিং মুছে ফেলা হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "মুছে ফেলা যায়নি"
    }
  }

  fun batchAddTags(recordings: List<CallRecording>, tags: List<String>) {
    if (recordings.isEmpty() || tags.isEmpty()) return
    viewModelScope.launch {
      val remoteTargets = mutableListOf<CallRecording>()
      for (rec in recordings) {
        if (PendingCloudUploadManager.isRecordingQueued(rec.id)) {
          val merged = (rec.tags + tags).distinctBy { it.lowercase() }.take(10)
          PendingCloudUploadManager.updateMetadataByRecordingId(
            context = appContext,
            recordingId = rec.id,
            contactName = rec.contactName,
            notes = rec.notes,
            tags = merged,
          )
        } else {
          remoteTargets += rec
        }
      }
      if (remoteTargets.isEmpty()) {
        _actionMessage.value = "${recordings.size}টি রেকর্ডিংয়ে ট্যাগ যুক্ত হয়েছে"
        return@launch
      }
      val result = repository.batchAddTagsToRecordings(currentUserId, remoteTargets, tags)
      _actionMessage.value =
        if (result.isSuccess) "${recordings.size}টি রেকর্ডিংয়ে ট্যাগ যুক্ত হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "ব্যাচ ট্যাগ আপডেট করা যায়নি"
    }
  }

  fun batchDeleteRecordings(recordings: List<CallRecording>) {
    if (recordings.isEmpty() || _isBatchDeleting.value) return
    val deletedIdSet = recordings.map { it.id }.toSet()
    if (playbackState.value.activeRecordingId in deletedIdSet) {
      playbackManager.stop()
    }
    _isBatchDeleting.value = true
    viewModelScope.launch {
      try {
        val remoteIds = mutableListOf<String>()
        var freedBytes = 0L
        withContext(Dispatchers.IO) {
          recordings.forEach { rec ->
            val wasQueued = PendingCloudUploadManager.removeByRecordingId(appContext, rec.id)
            freedBytes += deleteLocalHiddenCopies(rec)
            prefsStore.removeStarredRecording(currentUserId, rec.id)
            if (!wasQueued) synchronized(remoteIds) { remoteIds += rec.id }
          }
        }
        _starredIds.value = prefsStore.getStarredRecordingIds(currentUserId)
        val totalChunks = recordings.sumOf { it.audioChunkCount.coerceAtLeast(0L) }
        val freedLabel =
          if (freedBytes > 0L) " • ${com.example.ui.screens.formatFileSize(freedBytes)} লোকাল ফাঁকা"
          else ""
        if (remoteIds.isEmpty()) {
          _actionMessage.value = "${recordings.size}টি রেকর্ডিং মুছে ফেলা হয়েছে$freedLabel"
          refreshStorageSummary()
          return@launch
        }
        val result = repository.batchDeleteRecordings(currentUserId, remoteIds)
        _actionMessage.value =
          if (result.isSuccess) {
            val chunkNote = if (totalChunks > 0L) " ($totalChunks চ্যাঙ্কসহ)" else ""
            "${recordings.size}টি রেকর্ডিং মুছে ফেলা হয়েছে$chunkNote$freedLabel"
          } else {
            describeFirestoreErrorBn(result.exceptionOrNull())
          }
        refreshStorageSummary()
      } finally {
        _isBatchDeleting.value = false
      }
    }
  }

  fun batchDeleteLocalCopiesOnly(recordings: List<CallRecording>) {
    val cloudSafeTargets = recordings.filter { it.hasCloudAudio() }
    if (cloudSafeTargets.isEmpty()) {
      _actionMessage.value = "সিলেক্টেড কলগুলোর ক্লাউড ব্যাকআপ নেই — স্থায়ীভাবে মুছতে মূল ডিলিট ব্যবহার করুন"
      return
    }
    if (playbackState.value.activeRecordingId in cloudSafeTargets.map { it.id }.toSet()) {
      playbackManager.stop()
    }
    _isBatchDeleting.value = true
    viewModelScope.launch {
      try {
        val (deletedFilesCount, freedBytes) =
          withContext(Dispatchers.IO) {
            var count = 0
            var bytes = 0L
            for (rec in cloudSafeTargets) {
              val freed = deleteLocalHiddenCopies(rec)
              if (freed > 0L) {
                count += 1
                bytes += freed
              }
            }
            count to bytes
          }
        val skippedUnsynced = recordings.size - cloudSafeTargets.size
        val skipNote = if (skippedUnsynced > 0) " (${skippedUnsynced}টি আনসিঙ্কড নিরাপদ রাখা হয়েছে)" else ""
        _actionMessage.value =
          if (deletedFilesCount > 0) {
            "${deletedFilesCount}টি লোকাল অডিও কপি মুছে ${com.example.ui.screens.formatFileSize(freedBytes)} ফাঁকা হয়েছে (ক্লাউডে সুরক্ষিত)$skipNote ✓"
          } else {
            "সিলেক্টেড সিঙ্কড কলগুলোর কোনো লোকাল কপি পাওয়া যায়নি$skipNote"
          }
        refreshStorageSummary()
      } finally {
        _isBatchDeleting.value = false
      }
    }
  }

  private fun deleteLocalHiddenCopies(recording: CallRecording): Long {
    var freed = 0L
    val handled = HashSet<String>()
    fun safeDeleteFile(file: File?) {
      if (file == null) return
      try {
        val key = try { file.canonicalPath } catch (_: Exception) { file.absolutePath }
        if (!handled.add(key)) return
        if (file.exists() && file.isFile) {
          val len = file.length()
          if (file.delete()) freed += len
        }
      } catch (_: Exception) {}
    }
    if (recording.localFilePath.isNotBlank()) {
      safeDeleteFile(File(recording.localFilePath))
    }
    safeDeleteFile(
      HiddenVaultStorage.resolvePlayableFile(
        context = appContext,
        localFilePath = recording.localFilePath,
        recordingId = recording.id,
        fileName = recording.fileName,
      )
    )
    safeDeleteFile(
      HiddenVaultStorage.createCloudCacheVaultFile(appContext, recording.id, recording.fileName)
    )
    return freed
  }

  fun saveWebhookSettings(
    webhookUrl: String,
    authToken: String,
    autoRecordCalls: Boolean,
    autoUploadToWebsite: Boolean,
    audioQuality: AudioQuality,
  ) {
    val trimmedUrl = webhookUrl.trim()
    if (trimmedUrl.isNotBlank() && !WebsiteWebhookUploader.isValidHttpUrl(trimmedUrl)) {
      _actionMessage.value = "ওয়েবসাইট URL অবশ্যই https:// বা http:// দিয়ে শুরু হতে হবে"
      return
    }
    viewModelScope.launch {
      prefsStore.webhookUrl = trimmedUrl
      prefsStore.webhookAuthToken = authToken.trim()
      prefsStore.autoRecordCalls = autoRecordCalls
      prefsStore.autoUploadToWebsite = autoUploadToWebsite
      prefsStore.audioQuality = audioQuality

      val result =
        repository.saveWebhookSettings(
          userId = currentUserId,
          webhookUrl = trimmedUrl,
          authToken = authToken.trim(),
          autoRecordCalls = autoRecordCalls,
          autoUploadToWebsite = autoUploadToWebsite,
          audioQuality = audioQuality,
        )
      registerCurrentDeviceHeartbeat(autoRecordOverride = autoRecordCalls)
      _actionMessage.value =
        if (result.isSuccess) "ওয়েবসাইট ও রেকর্ডিং সেটিংস ডাটাবেসে সংরক্ষিত হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "সেটিংস সংরক্ষণ করা যায়নি"
    }
  }

  fun renameDevice(deviceId: String, newName: String) {
    val cleanName = newName.trim().take(80)
    if (cleanName.isBlank()) {
      _actionMessage.value = "ডিভাইসের একটি নাম লিখুন"
      return
    }
    viewModelScope.launch {
      if (deviceId == currentDeviceId) {
        DeviceIdentityManager.saveDeviceAlias(appContext, cleanName)
      }
      val result = repository.renameDevice(currentUserId, deviceId, cleanName)
      _actionMessage.value =
        if (result.isSuccess) "ডিভাইসের নাম পরিবর্তন হয়েছে ✓"
        else result.exceptionOrNull()?.localizedMessage ?: "ডিভাইসের নাম আপডেট করা যায়নি"
    }
  }

  fun removeDevice(deviceId: String) {
    if (deviceId == currentDeviceId) {
      _actionMessage.value = "বর্তমান সক্রিয় ডিভাইসটি এখান থেকে মুছবেন না"
      return
    }
    viewModelScope.launch {
      val result = repository.removeDevice(currentUserId, deviceId)
      _actionMessage.value =
        if (result.isSuccess) "ডিভাইসটি অ্যাকাউন্ট তালিকা থেকে সরানো হয়েছে"
        else result.exceptionOrNull()?.localizedMessage ?: "ডিভাইস সরানো যায়নি"
    }
  }

  fun toggleDeviceAutoRecord(deviceId: String, enabled: Boolean) {
    viewModelScope.launch {
      if (deviceId == currentDeviceId) {
        prefsStore.autoRecordCalls = enabled
      }
      val result = repository.toggleDeviceAutoRecord(currentUserId, deviceId, enabled)
      _actionMessage.value =
        if (result.isSuccess) {
          if (enabled) "উক্ত ডিভাইসে অটো-রেকর্ড চালু করা হয়েছে ✓"
          else "উক্ত ডিভাইসে অটো-রেকর্ড বন্ধ করা হয়েছে"
        } else {
          result.exceptionOrNull()?.localizedMessage ?: "ডিভাইস সেটিংস আপডেট করা যায়নি"
        }
    }
  }

  fun triggerRemoteDeviceSync(deviceId: String) {
    viewModelScope.launch {
      if (deviceId == currentDeviceId) {
        syncDeviceCallFolderNow()
        return@launch
      }
      val result = repository.triggerRemoteDeviceSync(currentUserId, deviceId)
      _actionMessage.value =
        if (result.isSuccess) "উক্ত ফোনে রিমোট ফোল্ডার সিঙ্ক অনুরোধ পাঠানো হয়েছে ✓"
        else result.exceptionOrNull()?.localizedMessage ?: "সিঙ্ক অনুরোধ পাঠানো যায়নি"
    }
  }

  fun triggerAllDevicesSync() {
    viewModelScope.launch {
      val androidIds =
        (devicesState.value as? UiState.Success)?.data
          ?.filter { DevicePlatform.safeValueOf(it.platform) == DevicePlatform.ANDROID }
          ?.map { it.deviceId }
          .orEmpty()
      val remoteIds = androidIds.filter { it != currentDeviceId }
      val result = repository.triggerAllDevicesSync(currentUserId, remoteIds)
      syncDeviceCallFolderNow()
      _actionMessage.value =
        if (result.isSuccess) {
          val count = result.getOrDefault(remoteIds.size)
          if (count > 0) "${count}টি অন্য ফোনে রিমোট সিঙ্ক সিগন্যাল পাঠানো হয়েছে ✓"
          else "সব ডিভাইসের জন্য রিমোট সিঙ্ক সিগন্যাল পাঠানো হয়েছে ✓"
        } else {
          result.exceptionOrNull()?.localizedMessage ?: "রিমোট সিঙ্ক সিগন্যাল পাঠানো যায়নি"
        }
    }
  }

  fun verifySyncHealthNow() {
    if (_isVerifyingSyncHealth.value) return
    viewModelScope.launch {
      _isVerifyingSyncHealth.value = true
      try {
        PendingCloudUploadManager.refreshState(appContext)
        val online = PendingCloudUploadManager.isNetworkAvailable(appContext)
        if (!online) {
          _actionMessage.value = "ফোন এখন অফলাইন — ইন্টারনেট এলেই অটো সিঙ্ক চালু হবে"
          return@launch
        }
        val heartbeatRes = registerCurrentDeviceHeartbeat()
        if (heartbeatRes.isFailure) {
          val reason = describeFirestoreErrorBn(heartbeatRes.exceptionOrNull())
          PendingCloudUploadManager.reportError("Firebase সংযোগ ব্যর্থ: $reason")
          _actionMessage.value = "Firebase সংযোগ ব্যর্থ: $reason"
          return@launch
        }
        PendingCloudUploadManager.recordSuccessfulSync(appContext)
        val flushed = PendingCloudUploadManager.flushPendingUploads(appContext, forceRetry = true)
        val remaining = PendingCloudUploadManager.pendingCountFlow.value
        val lastErr = PendingCloudUploadManager.lastErrorFlow.value
        if (remaining == 0) {
          PendingCloudUploadManager.clearError()
        }
        _actionMessage.value =
          when {
            flushed > 0 && remaining == 0 ->
              "সিঙ্ক হেলথ সুস্থ ✓ ${flushed}টি পেন্ডিং রেকর্ড আপলোড সম্পন্ন"
            flushed > 0 ->
              "${flushed}টি আপলোড সম্পন্ন (${remaining}টি এখনও অপেক্ষমাণ)"
            remaining > 0 && !lastErr.isNullOrBlank() ->
              lastErr
            remaining > 0 ->
              "${remaining}টি রেকর্ড অপেক্ষমাণ — ব্যাকগ্রাউন্ডে চেষ্টা চলছে"
            else ->
              "ক্লাউড ভল্ট সংযোগ সুস্থ ও রিয়েল-টাইমে সক্রিয় ✓"
          }
      } catch (e: Exception) {
        val reason = describeFirestoreErrorBn(e)
        PendingCloudUploadManager.reportError("Firebase যাচাই ব্যর্থ: $reason")
        _actionMessage.value = "Firebase যাচাই ব্যর্থ: $reason"
      } finally {
        _isVerifyingSyncHealth.value = false
      }
    }
  }

  fun runFirestoreDiagnosticsProbe() {
    if (_firestoreDiagnostics.value.isProbing) return
    viewModelScope.launch {
      if (!PendingCloudUploadManager.isNetworkAvailable(appContext)) {
        _firestoreDiagnostics.value =
          _firestoreDiagnostics.value.copy(
            isProbing = false,
            lastProbeEpochMs = System.currentTimeMillis(),
            lastProbeOk = false,
            lastProbeErrorCode = "OFFLINE",
            lastProbeMessage = "ফোন এখন অফলাইন — ইন্টারনেট চালু করে আবার যাচাই করুন",
          )
        _actionMessage.value = "ফোন এখন অফলাইন — ইন্টারনেট চালু করে আবার যাচাই করুন"
        return@launch
      }
      val currentReport = _firestoreDiagnostics.value.indexReport
      _firestoreDiagnostics.value = _firestoreDiagnostics.value.copy(isProbing = true)
      val result = repository.probeFirestoreHealth(currentUserId)
      _firestoreDiagnostics.value = result.copy(indexReport = currentReport)
      if (result.lastProbeOk == true) {
        PendingCloudUploadManager.recordSuccessfulSync(appContext)
      }
      result.lastProbeMessage?.let { msg ->
        _actionMessage.value = msg
      }
    }
  }

  fun runCompositeIndexVerification(showToast: Boolean = true) {
    if (_firestoreDiagnostics.value.indexReport.isVerifying) return
    viewModelScope.launch {
      if (!PendingCloudUploadManager.isNetworkAvailable(appContext)) {
        if (showToast) {
          _actionMessage.value = "ফোন এখন অফলাইন — ইনডেক্স যাচাইয়ের জন্য ইন্টারনেট চালু করুন"
        }
        return@launch
      }
      _firestoreDiagnostics.update { state ->
        state.copy(indexReport = state.indexReport.copy(isVerifying = true))
      }
      try {
        val report = repository.verifyCompositeIndexes(currentUserId, currentDeviceId)
        _firestoreDiagnostics.update { it.copy(indexReport = report) }
        if (showToast) {
          report.summaryMessageBn?.let { _actionMessage.value = it }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        val msg = describeFirestoreErrorBn(e)
        _firestoreDiagnostics.update { state ->
          state.copy(
            indexReport =
              state.indexReport.copy(
                isVerifying = false,
                summaryMessageBn = "ইনডেক্স যাচাই ব্যর্থ: $msg",
              )
          )
        }
        if (showToast) {
          _actionMessage.value = "ইনডেক্স যাচাই ব্যর্থ: $msg"
        }
      }
    }
  }

  fun notifyDeviceIdCopied(deviceId: String) {
    _actionMessage.value = "ডিভাইস আইডি কপি হয়েছে: $deviceId"
  }

  fun toggleAutoRecordQuick(enabled: Boolean) {
    prefsStore.autoRecordCalls = enabled
    viewModelScope.launch {
      val result = repository.toggleDeviceAutoRecord(currentUserId, currentDeviceId, enabled)
      if (result.isFailure) {
        registerCurrentDeviceHeartbeat(autoRecordOverride = enabled)
      }
      _actionMessage.value =
        if (enabled) "এই ফোনে অটো-রেকর্ড চালু করা হয়েছে ✓"
        else "এই ফোনে অটো-রেকর্ড বন্ধ করা হয়েছে"
    }
  }

  fun toggleAutoSpeakerDuringCall(enabled: Boolean) {
    prefsStore.autoSpeakerDuringCall = enabled
    _autoSpeakerDuringCall.value = enabled
    _actionMessage.value =
      if (enabled) "স্পিকার অ্যাসিস্ট চালু — কল রেকর্ডে উভয় পাশের ভয়েস আরও স্পষ্ট হবে"
      else "স্পিকার অ্যাসিস্ট বন্ধ করা হয়েছে"
  }

  fun toggleNotifyOnWebsiteSync(enabled: Boolean) {
    prefsStore.notifyOnWebsiteSync = enabled
    _notifyOnWebsiteSync.value = enabled
    if (enabled) {
      SyncNotificationHelper.ensureSyncChannel(appContext)
      CallMonitorService.start(appContext)
    }
    _actionMessage.value =
      if (enabled) "ওয়েবসাইট সিঙ্ক নোটিফিকেশন চালু হয়েছে ✓ (অ্যাপ বন্ধ থাকলেও আসবে)"
      else "ওয়েবসাইট সিঙ্ক নোটিফিকেশন বন্ধ করা হয়েছে"
  }

  fun sendTestSyncNotification() {
    val sent = SyncNotificationHelper.sendTestSyncNotification(appContext)
    _actionMessage.value =
      if (sent) "টেস্ট নোটিফিকেশন পাঠানো হয়েছে ✓"
      else "নোটিফিকেশন অনুমতি দিন — তাহলে অ্যাপ বন্ধ থাকলেও অ্যালার্ট পাবেন"
  }

  fun sendTestBatchSyncNotification() {
    viewModelScope.launch {
      val batchId = "batch_test_${System.currentTimeMillis()}"
      val devName = DeviceIdentityManager.getDeviceName(appContext)
      val loaded = (recordingsState.value as? UiState.Success)?.data.orEmpty()
      val sampleIds = loaded.mapNotNull { it.id.takeIf(String::isNotBlank) }.take(3).ifEmpty {
        listOf("test_rec_1", "test_rec_2")
      }
      val sampleDuration = loaded.take(3).sumOf { it.durationSeconds }.coerceAtLeast(45L)
      val sampleCaller =
        loaded.firstOrNull()?.let { it.contactName.ifBlank { it.phoneNumber } } ?: "টেস্ট কল সিঙ্ক"
      val activeCount = repository.getActiveDeviceCount(currentUserId)

      val localOk = SyncNotificationHelper.sendTestBatchSyncNotification(appContext, activeCount)

      repository.createSyncBatchNotification(
        userId = currentUserId,
        batchId = batchId,
        sourceDeviceId = currentDeviceId,
        sourceDeviceName = devName,
        recordingIds = sampleIds,
        recordingCount = sampleIds.size.toLong(),
        totalDurationSeconds = sampleDuration,
        latestCallerLabel = sampleCaller,
        viaWebhook = true,
        targetDeviceCount = activeCount.toLong(),
        isTest = true,
      )

      webhookUploader.sendBatchPushNotification(
        webhookUrl = prefsStore.webhookUrl,
        authToken = prefsStore.webhookAuthToken,
        userId = currentUserId,
        batchId = batchId,
        recordingIds = sampleIds,
        recordingCount = sampleIds.size,
        totalDurationSeconds = sampleDuration,
        latestCallerLabel = sampleCaller,
        sourceDeviceId = currentDeviceId,
        sourceDeviceName = devName,
        viaWebhook = true,
        isTest = true,
      )

      _actionMessage.value =
        if (localOk) {
          "সব সংযুক্ত ডিভাইসে (${maxOf(activeCount, 1)}টি ক্লাউড ডিভাইস + ব্রাউজার) ব্যাচ পুশ পাঠানো হয়েছে ✓"
        } else {
          "নোটিফিকেশন অনুমতি দিন — তবে অন্যান্য সংযুক্ত ডিভাইস ও ব্রাউজারে ব্যাচ পুশ পাঠানো হয়েছে"
        }
    }
  }

  fun testWebhookConnection(webhookUrl: String, authToken: String) {
    viewModelScope.launch {
      _isTestingWebhook.value = true
      val outcome = webhookUploader.testConnection(webhookUrl, authToken)
      _lastTestResult.value =
        if (outcome.success) {
          "সংযোগ সফল! HTTP ${outcome.httpCode} (${outcome.durationMs} ms) — ${outcome.message}"
        } else {
          "সংযোগ ব্যর্থ: ${outcome.message}"
        }
      if (WebsiteWebhookUploader.isValidHttpUrl(webhookUrl)) {
        repository.addUploadLog(
          currentUserId,
          WebhookLog(
            userId = currentUserId,
            recordingId = "TEST_PING",
            fileName = "connection_test.json",
            targetUrl = webhookUrl.trim(),
            httpStatus = outcome.httpCode.toLong(),
            success = outcome.success,
            responseMessage = outcome.message,
            durationMs = outcome.durationMs,
          ),
        )
      }
      _isTestingWebhook.value = false
    }
  }

  fun prepareAndLaunchUninstall(
    activityContext: Context,
    clearLocalVault: Boolean,
    unregisterDevice: Boolean,
  ) {
    viewModelScope.launch {
      playbackManager.stop()
      CallRecorderService.stopRecording(appContext)
      prefsStore.autoRecordCalls = false
      CallMonitorService.stop(appContext)

      if (clearLocalVault) {
        withContext(Dispatchers.IO) {
          HiddenVaultStorage.clearAllHiddenFiles(appContext)
        }
      }
      if (unregisterDevice) {
        repository.removeDevice(currentUserId, currentDeviceId)
      }

      val pkgUri = Uri.fromParts("package", appContext.packageName, null)
      AppLockController.suppressNextBackgroundLock()
      val launched =
        try {
          if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            val deleteIntent =
              Intent(Intent.ACTION_DELETE, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
            activityContext.startActivity(deleteIntent)
          } else {
            val detailsIntent =
              Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
            activityContext.startActivity(detailsIntent)
          }
          true
        } catch (_: Exception) {
          try {
            val fallbackIntent =
              Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
            activityContext.startActivity(fallbackIntent)
            true
          } catch (_: Exception) {
            false
          }
        }

      _actionMessage.value =
        if (launched) {
          "ব্যাকগ্রাউন্ড মনিটর বন্ধ করা হয়েছে — এবার 'Uninstall' ট্যাপ করে অ্যাপটি মুছে ফেলুন"
        } else {
          "ফোনের Settings → Apps → CallSync থেকে Uninstall করতে পারবেন"
        }
    }
  }

  fun checkGitHubUpdate(repoInput: String) {
    val cleanSlug = GitHubUpdateChecker.normalizeRepoSlug(repoInput)
    if (cleanSlug == null) {
      _updateCheckState.value =
        GitHubUpdateUiState.Error("সঠিক GitHub রিপোজিটরি দিন (যেমন: username/callsync)")
      return
    }
    prefsStore.githubRepoSlug = cleanSlug
    _githubRepoSlug.value = cleanSlug
    viewModelScope.launch {
      _updateCheckState.value = GitHubUpdateUiState.Checking
      val result = GitHubUpdateChecker.checkLatestRelease(cleanSlug)
      _updateCheckState.value =
        result.fold(
          onSuccess = { GitHubUpdateUiState.Result(it) },
          onFailure = { GitHubUpdateUiState.Error(it.message ?: "আপডেট যাচাই করা যায়নি") },
        )
    }
  }

  fun openGitHubReleaseInBrowser(activityContext: Context, url: String) {
    val cleanUrl = url.trim()
    if (!cleanUrl.startsWith("https://")) return
    AppLockController.suppressNextBackgroundLock()
    try {
      val intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(cleanUrl)).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      activityContext.startActivity(intent)
    } catch (_: Exception) {
      _actionMessage.value = "ব্রাউজার চালু করা যায়নি — লিংক: $cleanUrl"
    }
  }

  fun onDeviceCallFolderSelected(treeUri: Uri) {
    viewModelScope.launch {
      _deviceFolderState.update { it.copy(isScanning = true) }
      val label =
        withContext(Dispatchers.IO) {
          DeviceCallFolderImporter.persistTreePermissionAndSave(appContext, treeUri)
        }
      _deviceFolderState.update {
        it.copy(
          folderUri = treeUri.toString(),
          folderLabel = label,
          autoImport = true,
        )
      }
      DeviceCallFolderImporter.publishConnectedFolderState(
        appContext,
        statusText = "ফোল্ডার যুক্ত হয়েছে ($label) — স্ক্যান চলছে...",
      )
      val outcome =
        DeviceCallFolderImporter.importNewRecordings(
          context = appContext,
          maxFiles = 50,
          onlyModifiedWithinMs = null,
        )
      DeviceCallFolderImporter.publishConnectedFolderState(
        appContext,
        statusText = outcome.summaryMessage,
      )
      _deviceFolderState.update { it.copy(isScanning = false) }
      _actionMessage.value =
        if (outcome.importedCount > 0) outcome.summaryMessage
        else "ফোল্ডার যুক্ত হয়েছে ($label) ✓"
    }
  }

  fun syncDeviceCallFolderNow() {
    if (_deviceFolderState.value.isScanning || _deviceFolderState.value.folderUri.isBlank()) return
    viewModelScope.launch {
      _deviceFolderState.update { it.copy(isScanning = true) }
      val outcome =
        DeviceCallFolderImporter.importNewRecordings(
          context = appContext,
          maxFiles = 50,
          onlyModifiedWithinMs = null,
        )
      DeviceCallFolderImporter.publishConnectedFolderState(
        appContext,
        statusText = outcome.summaryMessage,
      )
      _deviceFolderState.update { it.copy(isScanning = false) }
      _actionMessage.value = outcome.summaryMessage
    }
  }

  fun toggleAutoImportDeviceFolder(enabled: Boolean) {
    prefsStore.autoImportDeviceCallFolder = enabled
    _deviceFolderState.update { it.copy(autoImport = enabled) }
    if (enabled && prefsStore.deviceCallFolderUri.isNotBlank()) {
      CallMonitorService.start(appContext)
      syncDeviceCallFolderNow()
    }
  }

  fun toggleHideDeviceCallFolderNomedia(enabled: Boolean) {
    prefsStore.hideDeviceCallFolderNomedia = enabled
    _deviceFolderState.update { it.copy(hideFolderNomedia = enabled) }
    val rawUri = prefsStore.deviceCallFolderUri
    if (rawUri.isNotBlank()) {
      viewModelScope.launch(Dispatchers.IO) {
        val ok =
          try {
            val uri = Uri.parse(rawUri)
            if (enabled) DeviceCallFolderImporter.ensureNoMediaInSafFolder(appContext, uri)
            else DeviceCallFolderImporter.removeNoMediaFromSafFolder(appContext, uri)
          } catch (_: Exception) {
            false
          }
        _actionMessage.value =
          when {
            enabled && ok -> "সোর্স ফোল্ডারটি মিডিয়া প্লেয়ার থেকে লুকানো হয়েছে (.nomedia ✓)"
            enabled -> "ফোল্ডারের ভেতর .nomedia তৈরি করা যায়নি — পরিবর্তে 'পাবলিক ফাইল মুছুন' চালু রাখতে পারেন"
            else -> "সোর্স ফোল্ডার হাইড বন্ধ করা হয়েছে"
          }
      }
    }
  }

  fun toggleMoveAndHideImportedFiles(enabled: Boolean) {
    prefsStore.moveAndHideImportedFiles = enabled
    _deviceFolderState.update { it.copy(moveAndHideOriginal = enabled) }
    _actionMessage.value =
      if (enabled) "ইম্পোর্টের পর মূল পাবলিক ফাইল নিরাপদে সরিয়ে ফেলা হবে ✓"
      else "মূল ফাইল অপরিবর্তিত থাকবে"
  }

  fun togglePreferDeviceRecorderOverMic(enabled: Boolean) {
    prefsStore.preferDeviceRecorderOverMic = enabled
    _deviceFolderState.update { it.copy(preferSystemRecorderOverMic = enabled) }
    _actionMessage.value =
      if (enabled) "কল এলে শুধু ফোনের নিজস্ব কল রেকর্ডার থেকে অডিও নেওয়া হবে ✓"
      else "CallSync মাইক রেকর্ডারও সক্রিয় থাকবে"
  }

  fun disconnectDeviceCallFolder() {
    prefsStore.deviceCallFolderUri = ""
    prefsStore.deviceCallFolderLabel = ""
    prefsStore.preferDeviceRecorderOverMic = false
    _deviceFolderState.value =
      DeviceFolderUiState(
        folderUri = "",
        folderLabel = "",
        autoImport = prefsStore.autoImportDeviceCallFolder,
        hideFolderNomedia = prefsStore.hideDeviceCallFolderNomedia,
        moveAndHideOriginal = prefsStore.moveAndHideImportedFiles,
        preferSystemRecorderOverMic = false,
      )
    viewModelScope.launch {
      repository.updateRemoteSyncState(
        userId = currentUserId,
        folderLabel = "",
        status = "ফোল্ডার সংযোগ বিচ্ছিন্ন করা হয়েছে",
        deviceId = currentDeviceId,
        pendingBackupCount = PendingCloudUploadManager.pendingCountFlow.value.toLong(),
      )
    }
    _actionMessage.value = "ডিভাইস কল ফোল্ডার সংযোগ বিচ্ছিন্ন করা হয়েছে"
  }

  fun saveSearchQuery(rawQuery: String) {
    val clean = rawQuery.trim().take(80)
    if (clean.isEmpty()) return
    val next =
      (listOf(clean) + _savedSearches.value.filterNot { it.equals(clean, ignoreCase = true) })
        .take(15)
    _savedSearches.value = next
    prefsStore.setSavedSearches(currentUserId, next)
    persistVaultPreferences(savedSearches = next)
  }

  fun removeSavedSearch(query: String) {
    val next = _savedSearches.value.filterNot { it.equals(query, ignoreCase = true) }
    _savedSearches.value = next
    prefsStore.setSavedSearches(currentUserId, next)
    persistVaultPreferences(savedSearches = next)
  }

  fun clearSavedSearches() {
    _savedSearches.value = emptyList()
    prefsStore.setSavedSearches(currentUserId, emptyList())
    persistVaultPreferences(savedSearches = emptyList())
  }

  fun saveFilterTag(rawTag: String) {
    val clean = rawTag.trim().removePrefix("#").trim().take(32)
    if (clean.isEmpty()) return
    val next =
      (listOf(clean) + _savedFilterTags.value.filterNot { it.equals(clean, ignoreCase = true) })
        .take(20)
    _savedFilterTags.value = next
    prefsStore.setSavedFilterTags(currentUserId, next)
    persistVaultPreferences(savedTags = next)
  }

  fun removeSavedFilterTag(tag: String) {
    val next = _savedFilterTags.value.filterNot { it.equals(tag, ignoreCase = true) }
    _savedFilterTags.value = next
    prefsStore.setSavedFilterTags(currentUserId, next)
    persistVaultPreferences(savedTags = next)
  }

  fun clearSavedFilterTags() {
    _savedFilterTags.value = emptyList()
    prefsStore.setSavedFilterTags(currentUserId, emptyList())
    persistVaultPreferences(savedTags = emptyList())
  }

  private fun persistVaultPreferences(
    savedSearches: List<String>? = null,
    savedTags: List<String>? = null,
  ) {
    pendingVaultPrefWrites += 1
    viewModelScope.launch {
      try {
        repository.saveVaultFilterPreferences(
          userId = currentUserId,
          savedSearches = savedSearches,
          savedTags = savedTags,
        )
      } finally {
        pendingVaultPrefWrites = (pendingVaultPrefWrites - 1).coerceAtLeast(0)
      }
    }
  }

  fun clearMessage() {
    _actionMessage.value = null
    RecorderStateHolder.clearMessage()
  }

  override fun onCleared() {
    playbackManager.stop()
    super.onCleared()
  }

  private companion object {
    const val TAG = "CallSyncVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
  }
}
