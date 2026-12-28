package com.example.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.CallSyncRepository
import com.example.data.LocalPrefsStore
import com.example.data.WebsiteWebhookUploader
import com.example.recording.CallMonitorService
import com.example.recording.CallSyncCallAccessibilityService
import com.example.recording.DeviceCallFolderImporter
import com.example.recording.OemPermissionHelper
import com.example.recording.SyncNotificationHelper
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuUiState
import com.example.ui.auth.signOutUser
import com.example.ui.screens.BackupScheduleSettingsScreen
import com.example.ui.screens.RecorderDialerScreen
import com.example.ui.screens.RecordingsLibraryScreen
import com.example.ui.screens.WebhookSetupScreen
import com.example.ui.security.AppLockController
import com.example.ui.security.SetupAppLockPinDialog
import com.example.ui.security.VerifyPinToDisableDialog
import com.example.ui.theme.CoralError
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SlateSurface
import kotlinx.coroutines.launch
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppDestination(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  RECORDER(
    route = "recorder_dialer",
    labelRes = R.string.nav_recorder,
    selectedIcon = Icons.Rounded.Mic,
    unselectedIcon = Icons.Outlined.Mic,
  ),
  RECORDINGS(
    route = "recordings_library",
    labelRes = R.string.nav_recordings,
    selectedIcon = Icons.Rounded.FolderCopy,
    unselectedIcon = Icons.Outlined.FolderCopy,
  ),
  WEBHOOK(
    route = "webhook_setup",
    labelRes = R.string.nav_webhook,
    selectedIcon = Icons.Rounded.CloudSync,
    unselectedIcon = Icons.Outlined.CloudSync,
  ),
}

private const val ROUTE_BACKUP_SCHEDULE = "backup_schedule"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthenticatedCallSyncShell(
  currentUser: FirebaseUser,
  openRecordingsNonce: Int = 0,
  onLockNow: () -> Unit = {},
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val prefsStore = remember(context) { LocalPrefsStore(context) }

  val vm: CallSyncViewModel =
    viewModel(
      key = currentUser.uid,
      factory =
        viewModelFactory {
          initializer {
            val app =
              checkNotNull(this[APPLICATION_KEY]) {
                "APPLICATION_KEY missing from CreationExtras"
              }
            val databaseId = app.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            CallSyncViewModel(
              appContext = app,
              repository = CallSyncRepository(db),
              webhookUploader = WebsiteWebhookUploader(),
              prefsStore = LocalPrefsStore(app),
              currentUserId = currentUser.uid,
              userEmail = currentUser.email.orEmpty(),
              userDisplayName = currentUser.displayName.orEmpty(),
            )
          }
        },
    )

  val userConfigState by vm.userConfigState.collectAsStateWithLifecycle()
  val recordingsState by vm.recordingsState.collectAsStateWithLifecycle()
  val devicesState by vm.devicesState.collectAsStateWithLifecycle()
  val logsState by vm.uploadLogsState.collectAsStateWithLifecycle()
  val liveState by vm.liveRecorderState.collectAsStateWithLifecycle()
  val playbackState by vm.playbackState.collectAsStateWithLifecycle()
  val autoSpeakerDuringCall by vm.autoSpeakerDuringCall.collectAsStateWithLifecycle()
  val notifyOnWebsiteSync by vm.notifyOnWebsiteSync.collectAsStateWithLifecycle()
  val actionMessage by vm.actionMessage.collectAsStateWithLifecycle()
  val uploadingIds by vm.uploadingIds.collectAsStateWithLifecycle()
  val isTestingWebhook by vm.isTestingWebhook.collectAsStateWithLifecycle()
  val lastTestResult by vm.lastTestResult.collectAsStateWithLifecycle()
  val githubRepoSlug by vm.githubRepoSlug.collectAsStateWithLifecycle()
  val updateCheckState by vm.updateCheckState.collectAsStateWithLifecycle()
  val deviceFolderState by vm.deviceFolderState.collectAsStateWithLifecycle()
  val savedSearches by vm.savedSearches.collectAsStateWithLifecycle()
  val savedFilterTags by vm.savedFilterTags.collectAsStateWithLifecycle()
  val starredIds by vm.starredIds.collectAsStateWithLifecycle()
  val autoDeleteAfter30Days by vm.autoDeleteAfter30Days.collectAsStateWithLifecycle()
  val storageSummary by vm.storageSummary.collectAsStateWithLifecycle()
  val isCleaningStorage by vm.isCleaningStorage.collectAsStateWithLifecycle()
  val sharingRecordingId by vm.sharingRecordingId.collectAsStateWithLifecycle()
  val downloadingRecordingId by vm.downloadingRecordingId.collectAsStateWithLifecycle()
  val queuedUploadCount by vm.pendingQueueCount.collectAsStateWithLifecycle()
  val flushProgress by vm.flushProgress.collectAsStateWithLifecycle()
  val lastSyncError by vm.lastSyncError.collectAsStateWithLifecycle()
  val isOnline by vm.isOnlineFlow.collectAsStateWithLifecycle()
  val lastSyncedEpochMs by vm.lastSyncedEpochMs.collectAsStateWithLifecycle()
  val isVerifyingSyncHealth by vm.isVerifyingSyncHealth.collectAsStateWithLifecycle()
  val firestoreDiagnostics by vm.firestoreDiagnostics.collectAsStateWithLifecycle()
  val isExportingCsv by vm.isExportingCsv.collectAsStateWithLifecycle()
  val isBatchDeleting by vm.isBatchDeleting.collectAsStateWithLifecycle()
  val downloadAllProgress by vm.downloadAllProgress.collectAsStateWithLifecycle()
  val minRecordingDurationSeconds by vm.minRecordingDurationSeconds.collectAsStateWithLifecycle()
  val skipSilentRecordings by vm.skipSilentRecordings.collectAsStateWithLifecycle()
  val callFilterConfig by vm.callFilterConfig.collectAsStateWithLifecycle()
  val cloudStorageQuotaMb by vm.cloudStorageQuotaMb.collectAsStateWithLifecycle()
  val dateRangeQueryState by vm.dateRangeQueryState.collectAsStateWithLifecycle()
  val backupScheduleConfig by vm.backupScheduleConfig.collectAsStateWithLifecycle()
  val backupWorkStatus by vm.backupWorkStatus.collectAsStateWithLifecycle()

  val requiredPermissions =
    remember {
      buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.READ_CONTACTS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          add(Manifest.permission.POST_NOTIFICATIONS)
        }
      }.toTypedArray()
    }

  fun hasCoreCallPermissions(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED

  var callMonitorReady by remember { mutableStateOf(hasCoreCallPermissions()) }
  var hasNotificationPermission by remember {
    mutableStateOf(SyncNotificationHelper.hasNotificationPermission(context))
  }
  var permissionsGranted by remember {
    mutableStateOf(
      requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
      }
    )
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
      callMonitorReady = hasCoreCallPermissions()
      hasNotificationPermission = SyncNotificationHelper.hasNotificationPermission(context)
      permissionsGranted =
        requiredPermissions.all {
          ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
      if (!permissionsGranted && result.isNotEmpty()) {
        // User denied one or more permissions; UI banner stays visible for retry
      }
    }

  val singleNotificationPermLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
      hasNotificationPermission = granted || SyncNotificationHelper.hasNotificationPermission(context)
      if (hasNotificationPermission) {
        SyncNotificationHelper.ensureSyncChannel(context)
        CallMonitorService.start(context)
      }
    }

  val shizukuState by ShizukuManager.state.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    ShizukuManager.init(context)
    if (!permissionsGranted && !prefsStore.hasAutoPromptedPermissions) {
      prefsStore.hasAutoPromptedPermissions = true
      AppLockController.suppressNextBackgroundLock()
      permissionLauncher.launch(requiredPermissions)
    }
  }

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(
    actionMessage,
    liveState.statusMessage,
    playbackState.error,
    shizukuState.statusMessage,
  ) {
    val msg =
      actionMessage ?: liveState.statusMessage ?: playbackState.error ?: shizukuState.statusMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      vm.clearMessage()
      ShizukuManager.clearMessage()
    }
  }

  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.RECORDER.route

  val userConfig = (userConfigState as? UiState.Success)?.data
  val recordingsList = (recordingsState as? UiState.Success)?.data.orEmpty()
  val devicesList = (devicesState as? UiState.Success)?.data.orEmpty()
  val currentDeviceRecord = devicesList.firstOrNull { it.deviceId == vm.currentDeviceId }
  val autoRecordEnabled = currentDeviceRecord?.autoRecordEnabled ?: prefsStore.autoRecordCalls
  var requestedDeviceFilter by remember { mutableStateOf<String?>(null) }
  var requestedFailedFilter by remember { mutableStateOf(false) }

  val roleManager =
    remember(context) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.getSystemService(RoleManager::class.java)
      } else {
        null
      }
    }
  val supportsCallScreeningRole =
    remember(roleManager) {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        roleManager?.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) == true
    }
  var hasCallScreeningRole by remember {
    mutableStateOf(
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
    )
  }
  val callScreeningLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        hasCallScreeningRole = roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
      }
    }

  val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
  var isIgnoringBatteryOpt by remember {
    mutableStateOf(powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true)
  }
  val batterySettingsLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) {
      isIgnoringBatteryOpt = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

  var hasAccessibilityService by remember {
    mutableStateOf(CallSyncCallAccessibilityService.isEnabled(context))
  }
  val accessibilitySettingsLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) {
      hasAccessibilityService = CallSyncCallAccessibilityService.isEnabled(context)
    }

  val deviceCallFolderPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocumentTree()
    ) { selectedTreeUri ->
      if (selectedTreeUri != null) {
        vm.onDeviceCallFolderSelected(selectedTreeUri)
      }
    }

  val refreshAllPermissionStates: () -> Unit = {
    hasAccessibilityService = CallSyncCallAccessibilityService.isEnabled(context)
    isIgnoringBatteryOpt = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      hasCallScreeningRole = roleManager?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true
    }
    callMonitorReady = hasCoreCallPermissions()
    hasNotificationPermission = SyncNotificationHelper.hasNotificationPermission(context)
    permissionsGranted =
      requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
      }
    ShizukuManager.refreshState(context)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        refreshAllPermissionStates()
        vm.onForegroundResumed()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(
    callMonitorReady,
    autoRecordEnabled,
    deviceFolderState.isConnected,
    deviceFolderState.autoImport,
    deviceFolderState.pendingBackupCount,
    notifyOnWebsiteSync,
    hasNotificationPermission,
  ) {
    val shouldRunCallMonitor = callMonitorReady && autoRecordEnabled
    val shouldRunFolderMonitor = deviceFolderState.isConnected && deviceFolderState.autoImport
    val hasPendingBackups = deviceFolderState.pendingBackupCount > 0
    val shouldRunSyncNotifications = notifyOnWebsiteSync && hasNotificationPermission
    if (shouldRunCallMonitor || shouldRunFolderMonitor || hasPendingBackups || shouldRunSyncNotifications) {
      CallMonitorService.start(context)
    } else {
      CallMonitorService.stop(context)
    }
  }

  var showUninstallDialog by remember { mutableStateOf(false) }
  var appLockEnabled by remember { mutableStateOf(prefsStore.isAppLockReady()) }
  var appLockBiometricEnabled by remember { mutableStateOf(prefsStore.appLockBiometricEnabled) }
  var showSetupPinDialog by remember { mutableStateOf(false) }
  var showDisablePinDialog by remember { mutableStateOf(false) }
  val biometricSupported =
    remember(context) { AppLockController.canUseBiometricOrDeviceCredential(context) }

  val handleToggleAppLock: (Boolean) -> Unit = { wantEnabled ->
    if (wantEnabled) {
      showSetupPinDialog = true
    } else if (prefsStore.hasAppLockPin()) {
      showDisablePinDialog = true
    } else {
      prefsStore.disableAppLock()
      appLockEnabled = false
    }
  }

  val handleToggleBiometric: (Boolean) -> Unit = { enabled ->
    prefsStore.appLockBiometricEnabled = enabled
    appLockBiometricEnabled = enabled
    scope.launch {
      snackbarHostState.showSnackbar(
        if (enabled) "বায়োমেট্রিক আনলক চালু করা হয়েছে ✓"
        else "বায়োমেট্রিক আনলক বন্ধ করা হয়েছে"
      )
    }
  }

  val navigateToTab: (AppDestination) -> Unit = { dest ->
    navController.navigate(dest.route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  LaunchedEffect(openRecordingsNonce) {
    if (openRecordingsNonce > 0) {
      navigateToTab(AppDestination.RECORDINGS)
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      containerColor = MidnightNavy,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        TopAppBar(
          title = {
            Column {
              Text(
                text = "CallSync",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = currentUser.email ?: currentUser.displayName.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          },
          actions = {
            if (appLockEnabled) {
              IconButton(
                onClick = onLockNow,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lock_app_now_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Lock,
                  contentDescription = "অ্যাপ লক করুন",
                  tint = EmeraldBright,
                )
              }
            }
            IconButton(
              onClick = {
                AppLockController.suppressNextBackgroundLock()
                signOutUser(credentialManager, scope)
              },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("sign_out_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = "সাইন আউট",
              )
            }
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = SlateSurface,
              titleContentColor = MaterialTheme.colorScheme.onSurface,
            ),
        )
      },
      floatingActionButton = {
        val showMiniPlayer =
          playbackState.activeRecordingId != null || playbackState.loadingRecordingId != null
        if (currentRoute == AppDestination.RECORDINGS.route && !showMiniPlayer) {
          FloatingActionButton(
            onClick = { navigateToTab(AppDestination.RECORDER) },
            containerColor = EmeraldPrimary,
            contentColor = MidnightNavy,
            modifier = Modifier.testTag("recordings_quick_record_fab"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Mic,
              contentDescription = "নতুন কল রেকর্ড করুন",
            )
          }
        }
      },
      bottomBar = {
        if (!useRail) {
          NavigationBar(containerColor = SlateSurface) {
            AppDestination.entries.forEach { dest ->
              val selected =
                currentRoute == dest.route ||
                  (dest == AppDestination.WEBHOOK && currentRoute == ROUTE_BACKUP_SCHEDULE)
              NavigationBarItem(
                selected = selected,
                onClick = { navigateToTab(dest) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
                colors =
                  NavigationBarItemDefaults.colors(
                    selectedIconColor = EmeraldBright,
                    selectedTextColor = EmeraldBright,
                    indicatorColor = EmeraldContainer,
                  ),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useRail) {
          NavigationRail(
            modifier = Modifier.fillMaxHeight(),
            containerColor = SlateSurface,
          ) {
            AppDestination.entries.forEach { dest ->
              val selected =
                currentRoute == dest.route ||
                  (dest == AppDestination.WEBHOOK && currentRoute == ROUTE_BACKUP_SCHEDULE)
              NavigationRailItem(
                selected = selected,
                onClick = { navigateToTab(dest) },
                icon = {
                  Icon(
                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    contentDescription = stringResource(dest.labelRes),
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
                colors =
                  NavigationRailItemDefaults.colors(
                    selectedIconColor = EmeraldBright,
                    selectedTextColor = EmeraldBright,
                    indicatorColor = EmeraldContainer,
                  ),
              )
            }
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          NavHost(
            navController = navController,
            startDestination = AppDestination.RECORDINGS.route,
            modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
          ) {
            composable(AppDestination.RECORDER.route) {
              RecorderDialerScreen(
                liveState = liveState,
                userConfig = userConfig,
                recordings = recordingsList,
                devices = devicesList,
                currentDeviceId = vm.currentDeviceId,
                currentUserEmail = currentUser.email ?: currentUser.displayName.orEmpty(),
                currentAutoRecordEnabled = autoRecordEnabled,
                permissionsGranted = permissionsGranted,
                supportsCallScreeningRole = supportsCallScreeningRole,
                hasCallScreeningRole = hasCallScreeningRole,
                isIgnoringBatteryOpt = isIgnoringBatteryOpt,
                hasAccessibilityService = hasAccessibilityService,
                shizukuState = shizukuState,
                autoSpeakerDuringCall = autoSpeakerDuringCall,
                onRequestPermissions = {
                  AppLockController.suppressNextBackgroundLock()
                  permissionLauncher.launch(requiredPermissions)
                },
                onRequestCallScreeningRole = {
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && roleManager != null) {
                    AppLockController.suppressNextBackgroundLock()
                    callScreeningLauncher.launch(
                      roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                    )
                  }
                },
                onOpenBatterySettings = {
                  AppLockController.suppressNextBackgroundLock()
                  OemPermissionHelper.launchBatterySettings(context, batterySettingsLauncher)
                },
                onOpenAccessibilitySettings = {
                  AppLockController.suppressNextBackgroundLock()
                  OemPermissionHelper.launchAccessibilitySettings(
                    context,
                    accessibilitySettingsLauncher,
                  )
                },
                onOpenAppInfoForRestrictedSettings = {
                  AppLockController.suppressNextBackgroundLock()
                  OemPermissionHelper.launchAppDetailsSettings(
                    context,
                    accessibilitySettingsLauncher,
                  )
                },
                onOpenAutoLaunchSettings = {
                  AppLockController.suppressNextBackgroundLock()
                  OemPermissionHelper.launchAutoLaunchOrBackgroundSettings(
                    context,
                    accessibilitySettingsLauncher,
                  )
                },
                onOpenShizukuApp = {
                  AppLockController.suppressNextBackgroundLock()
                  ShizukuManager.openShizukuAppOrDownload(context)
                },
                onRequestShizukuPermission = {
                  AppLockController.suppressNextBackgroundLock()
                  ShizukuManager.requestPermission(context)
                },
                onProvisionViaShizuku = {
                  scope.launch {
                    val outcome = ShizukuManager.provisionAllPermissionsViaShizuku(context)
                    refreshAllPermissionStates()
                    val msg =
                      outcome.getOrElse { err ->
                        "Shizuku অটো-সেটআপ ব্যর্থ: ${err.message.orEmpty()}"
                      }
                    snackbarHostState.showSnackbar(msg)
                  }
                },
                onOpenDeveloperOptions = {
                  AppLockController.suppressNextBackgroundLock()
                  OemPermissionHelper.launchDeveloperOptions(
                    context,
                    accessibilitySettingsLauncher,
                  )
                },
                deviceFolderState = deviceFolderState,
                onPickDeviceCallFolder = {
                  AppLockController.suppressNextBackgroundLock()
                  deviceCallFolderPickerLauncher.launch(DeviceCallFolderImporter.suggestedInitialUri())
                },
                onSyncDeviceCallFolderNow = { vm.syncDeviceCallFolderNow() },
                onToggleAutoImportDeviceFolder = { vm.toggleAutoImportDeviceFolder(it) },
                onToggleHideDeviceFolderNomedia = { vm.toggleHideDeviceCallFolderNomedia(it) },
                onToggleMoveAndHideDeviceFiles = { vm.toggleMoveAndHideImportedFiles(it) },
                onTogglePreferDeviceRecorder = { vm.togglePreferDeviceRecorderOverMic(it) },
                onDisconnectDeviceCallFolder = { vm.disconnectDeviceCallFolder() },
                onToggleAutoRecord = { vm.toggleAutoRecordQuick(it) },
                onToggleAutoSpeaker = { vm.toggleAutoSpeakerDuringCall(it) },
                minRecordingDurationSeconds = minRecordingDurationSeconds,
                onSelectMinRecordingDuration = { vm.setMinRecordingDurationSeconds(it) },
                skipSilentRecordings = skipSilentRecordings,
                onToggleSkipSilentRecordings = { vm.setSkipSilentRecordings(it) },
                callFilterConfig = callFilterConfig,
                onSelectDirectionFilter = { vm.setCallDirectionFilter(it) },
                onSelectContactFilterMode = { vm.setContactFilterMode(it) },
                onAddFilteredNumber = { vm.addFilteredContactNumber(it) },
                onRemoveFilteredNumber = { vm.removeFilteredContactNumber(it) },
                onClearFilteredNumbers = { vm.clearFilteredContactNumbers() },
                cloudStorageQuotaMb = cloudStorageQuotaMb,
                onCycleCloudStorageQuotaMb = { vm.cycleCloudStorageQuotaMb() },
                queuedUploadCount = queuedUploadCount,
                flushProgress = flushProgress,
                lastSyncError = lastSyncError,
                isOnline = isOnline,
                onRetryFailedUploads = { vm.retryFailedUploads(recordingsList) },
                onRetryAllPending = { vm.retryAllPendingUploads(recordingsList) },
                onOpenFailedRecordings = {
                  requestedFailedFilter = true
                  navigateToTab(AppDestination.RECORDINGS)
                },
                onRenameDevice = { id, newName -> vm.renameDevice(id, newName) },
                onRemoveDevice = { id -> vm.removeDevice(id) },
                onToggleDeviceAutoRecord = { id, enabled -> vm.toggleDeviceAutoRecord(id, enabled) },
                onTriggerRemoteDeviceSync = { id -> vm.triggerRemoteDeviceSync(id) },
                onTriggerAllDevicesSync = { vm.triggerAllDevicesSync() },
                onOpenDeviceRecordings = { devId ->
                  requestedDeviceFilter = devId
                  navigateToTab(AppDestination.RECORDINGS)
                },
                onStartRecording = { num, name -> vm.startManualRecording(context, num, name) },
                onStopRecording = { vm.stopRecording(context) },
                onDialCall = { num, name -> vm.dialNumber(context, num, name) },
                onOpenWebhookTab = { navigateToTab(AppDestination.WEBHOOK) },
                onRequestUninstall = { showUninstallDialog = true },
                appLockEnabled = appLockEnabled,
                appLockBiometricEnabled = appLockBiometricEnabled,
                onToggleAppLock = handleToggleAppLock,
                onToggleAppLockBiometric = handleToggleBiometric,
                onChangeAppLockPin = { showSetupPinDialog = true },
                onLockAppNow = onLockNow,
              )
            }

            composable(AppDestination.RECORDINGS.route) {
              RecordingsLibraryScreen(
                recordingsState = recordingsState,
                dateRangeQueryState = dateRangeQueryState,
                onDateRangeQueryChange = { startMs, endMs ->
                  vm.updateFirestoreDateRangeQuery(startMs, endMs)
                },
                playbackState = playbackState,
                uploadingIds = uploadingIds,
                starredIds = starredIds,
                storageSummary = storageSummary,
                autoDeleteAfter30Days = autoDeleteAfter30Days,
                isCleaningStorage = isCleaningStorage,
                cloudStorageQuotaMb = cloudStorageQuotaMb,
                onCycleCloudStorageQuotaMb = { vm.cycleCloudStorageQuotaMb() },
                sharingRecordingId = sharingRecordingId,
                downloadingRecordingId = downloadingRecordingId,
                queuedUploadCount = queuedUploadCount,
                flushProgress = flushProgress,
                lastSyncError = lastSyncError,
                isOnline = isOnline,
                webhookConfigured = !userConfig?.webhookUrl.isNullOrBlank(),
                isExportingCsv = isExportingCsv,
                downloadAllProgress = downloadAllProgress,
                devices = devicesList,
                currentDeviceId = vm.currentDeviceId,
                lastSyncedEpochMs = lastSyncedEpochMs,
                isVerifyingSyncHealth = isVerifyingSyncHealth,
                onVerifySyncHealthNow = { vm.verifySyncHealthNow() },
                onPingAllDevices = { vm.triggerAllDevicesSync() },
                onCopyDeviceId = { id -> vm.notifyDeviceIdCopied(id) },
                requestedDeviceFilter = requestedDeviceFilter,
                onConsumeRequestedDeviceFilter = { requestedDeviceFilter = null },
                requestedFailedFilter = requestedFailedFilter,
                onConsumeRequestedFailedFilter = { requestedFailedFilter = false },
                savedSearches = savedSearches,
                savedFilterTags = savedFilterTags,
                onSaveSearchQuery = { vm.saveSearchQuery(it) },
                onRemoveSavedSearch = { vm.removeSavedSearch(it) },
                onClearSavedSearches = { vm.clearSavedSearches() },
                onSaveFilterTag = { vm.saveFilterTag(it) },
                onRemoveSavedFilterTag = { vm.removeSavedFilterTag(it) },
                onToggleStar = { vm.toggleStarRecording(it) },
                onToggleAutoDeleteAfter30Days = { vm.toggleAutoDeleteAfter30Days(it) },
                onRunStorageCleanup = { vm.runManualStorageCleanup(it) },
                onShareRecording = { vm.shareRecording(context, it) },
                onDownloadRecording = { rec, onLegacyPicker ->
                  vm.downloadRecordingToDevice(rec, onLegacyPicker)
                },
                onFinishLegacyAudioDownload = { sourceFile, uri, displayName ->
                  vm.finishLegacyAudioDownload(sourceFile, uri, displayName)
                },
                onTogglePlay = { vm.togglePlay(it) },
                onPlayWithQueue = { rec, queue -> vm.togglePlay(rec, queue) },
                onSkipPrevious = { vm.playPreviousInQueue() },
                onSkipNext = { vm.playNextInQueue() },
                onToggleAutoPlayNext = { vm.toggleAutoPlayNext() },
                onCycleRepeatMode = { vm.cycleRepeatMode() },
                onStopPlayback = { vm.stopPlayback() },
                onSeekAudio = { vm.seekAudio(it) },
                onSkipAudio = { vm.skipAudio(it) },
                onCyclePlaybackSpeed = { vm.cyclePlaybackSpeed() },
                onToggleSpeechBoost = { vm.toggleSpeechBoost() },
                onUploadOne = { vm.uploadRecordingToWebsite(it) },
                onUploadAllPending = { vm.uploadAllPending(it) },
                onRetryFailed = { vm.retryFailedUploads(it) },
                onRetryAllPending = { vm.retryAllPendingUploads(it) },
                onExportCsvReport = { recs, resolver ->
                  vm.exportCsvReport(context, recs, resolver)
                },
                onExportBackupToUri = { uri, format, scopeKey, scopeLabelBn, recs, useBnHeaders, resolver ->
                  vm.exportBackupToUri(
                    destinationUri = uri,
                    format = format,
                    scopeKey = scopeKey,
                    scopeLabelBn = scopeLabelBn,
                    recordings = recs,
                    useBengaliCsvHeaders = useBnHeaders,
                    deviceNameResolver = resolver,
                  )
                },
                onShareBackup = { format, scopeKey, scopeLabelBn, recs, useBnHeaders, resolver ->
                  vm.shareBackupFile(
                    activityContext = context,
                    format = format,
                    scopeKey = scopeKey,
                    scopeLabelBn = scopeLabelBn,
                    recordings = recs,
                    useBengaliCsvHeaders = useBnHeaders,
                    deviceNameResolver = resolver,
                  )
                },
                onDownloadAllRecent = { vm.downloadRecentCloudRecordings(it) },
                onEditDetails = { id, phoneNumber, name, notes, tags ->
                  vm.updateRecordingDetails(id, name, notes, tags, phoneNumber)
                },
                onDeleteRecording = { vm.deleteRecording(it) },
                onBatchAddTags = { recs, tags -> vm.batchAddTags(recs, tags) },
                onBatchDelete = { recs -> vm.batchDeleteRecordings(recs) },
                onBatchDeleteLocalOnly = { recs -> vm.batchDeleteLocalCopiesOnly(recs) },
                isBatchDeleting = isBatchDeleting,
                onOpenRecorder = { navigateToTab(AppDestination.RECORDER) },
              )
            }

            composable(AppDestination.WEBHOOK.route) {
              WebhookSetupScreen(
                userConfig = userConfig,
                uploadLogsState = logsState,
                isTestingWebhook = isTestingWebhook,
                lastTestResult = lastTestResult,
                onSaveSettings = { url, token, autoRec, autoUp, quality ->
                  vm.saveWebhookSettings(url, token, autoRec, autoUp, quality)
                },
                onTestConnection = { url, token -> vm.testWebhookConnection(url, token) },
                onRequestUninstall = { showUninstallDialog = true },
                appLockEnabled = appLockEnabled,
                appLockBiometricEnabled = appLockBiometricEnabled,
                onToggleAppLock = handleToggleAppLock,
                onToggleAppLockBiometric = handleToggleBiometric,
                onChangeAppLockPin = { showSetupPinDialog = true },
                onLockAppNow = onLockNow,
                githubRepoSlug = githubRepoSlug,
                updateCheckState = updateCheckState,
                onCheckGitHubUpdate = { repo -> vm.checkGitHubUpdate(repo) },
                onOpenReleaseUrl = { url -> vm.openGitHubReleaseInBrowser(context, url) },
                notifyOnWebsiteSync = notifyOnWebsiteSync,
                hasNotificationPermission = hasNotificationPermission,
                onToggleNotifyOnWebsiteSync = { vm.toggleNotifyOnWebsiteSync(it) },
                onRequestNotificationPermission = {
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    AppLockController.suppressNextBackgroundLock()
                    singleNotificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                  }
                },
                onSendTestNotification = { vm.sendTestSyncNotification() },
                connectedDeviceCount = devicesList.size,
                onSendBatchTestNotification = { vm.sendTestBatchSyncNotification() },
                onOpenAccessibilitySettings = {
                  AppLockController.suppressNextBackgroundLock()
                  OemPermissionHelper.launchAccessibilitySettings(
                    context,
                    accessibilitySettingsLauncher,
                  )
                },
                onOpenAutoLaunchSettings = {
                  AppLockController.suppressNextBackgroundLock()
                  OemPermissionHelper.launchAutoLaunchOrBackgroundSettings(
                    context,
                    accessibilitySettingsLauncher,
                  )
                },
                storageSummary = storageSummary,
                autoDeleteAfter30Days = autoDeleteAfter30Days,
                isCleaningStorage = isCleaningStorage,
                onToggleAutoDeleteAfter30Days = { vm.toggleAutoDeleteAfter30Days(it) },
                onRunStorageCleanup = {
                  vm.runManualStorageCleanup((recordingsState as? UiState.Success)?.data.orEmpty())
                },
                isOnline = isOnline,
                lastSyncedEpochMs = lastSyncedEpochMs,
                devices = devicesList,
                currentDeviceId = vm.currentDeviceId,
                queuedUploadCount = queuedUploadCount,
                flushProgress = flushProgress,
                lastSyncError = lastSyncError,
                isVerifyingSyncHealth = isVerifyingSyncHealth,
                onVerifySyncHealthNow = { vm.verifySyncHealthNow() },
                onPingAllDevices = { vm.triggerAllDevicesSync() },
                onCopyDeviceId = { id -> vm.notifyDeviceIdCopied(id) },
                recordings = (recordingsState as? UiState.Success)?.data.orEmpty(),
                cloudStorageQuotaMb = cloudStorageQuotaMb,
                firestoreDiagnostics = firestoreDiagnostics,
                onRunFirestoreDiagnosticsProbe = { vm.runFirestoreDiagnosticsProbe() },
                onVerifyCompositeIndexes = { vm.runCompositeIndexVerification() },
                onCycleCloudStorageQuotaMb = { vm.cycleCloudStorageQuotaMb() },
                backupScheduleConfig = backupScheduleConfig,
                backupWorkStatus = backupWorkStatus,
                onOpenBackupSchedule = {
                  navController.navigate(ROUTE_BACKUP_SCHEDULE) {
                    launchSingleTop = true
                  }
                },
              )
            }

            composable(ROUTE_BACKUP_SCHEDULE) {
              BackupScheduleSettingsScreen(
                config = backupScheduleConfig,
                workStatus = backupWorkStatus,
                pendingQueueCount = queuedUploadCount,
                isOnline = isOnline,
                onSelectFrequency = { freq -> vm.updateBackupSchedule(frequency = freq) },
                onSelectNetworkPolicy = { policy -> vm.updateBackupSchedule(networkPolicy = policy) },
                onToggleRequireBatteryNotLow = { enabled ->
                  vm.updateBackupSchedule(requireBatteryNotLow = enabled)
                },
                onToggleRequireCharging = { enabled ->
                  vm.updateBackupSchedule(requireCharging = enabled)
                },
                onRunBackupNow = { vm.triggerBackupNowFromSchedule() },
                onBack = { navController.popBackStack() },
              )
            }
          }
        }
      }
    }

    if (showUninstallDialog) {
      var unregisterDevice by remember { mutableStateOf(true) }
      var clearLocalVault by remember { mutableStateOf(false) }
      AlertDialog(
        onDismissRequest = { showUninstallDialog = false },
        title = { Text("মোবাইল থেকে অ্যাপ আন-ইনস্টল") },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text =
                "অ্যাপটি মুছে ফেলার আগে ব্যাকগ্রাউন্ড কল মনিটর বন্ধ করা হবে এবং ফোনের আন-ইনস্টল স্ক্রিন খোলা হবে।",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable { unregisterDevice = !unregisterDevice },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = unregisterDevice,
                onCheckedChange = { unregisterDevice = it },
                colors = CheckboxDefaults.colors(checkedColor = EmeraldPrimary),
              )
              Text(
                text = "ক্লাউড ডিভাইস তালিকা থেকে এই ফোনটি সরান",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
            }
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable { clearLocalVault = !clearLocalVault },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = clearLocalVault,
                onCheckedChange = { clearLocalVault = it },
                colors = CheckboxDefaults.colors(checkedColor = EmeraldPrimary),
              )
              Text(
                text = "ফোনের লোকাল ভল্ট ফাইলও মুছে ফেলুন (ক্লাউড কপি নিরাপদ থাকবে)",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
            }
          }
        },
        confirmButton = {
          Button(
            onClick = {
              showUninstallDialog = false
              vm.prepareAndLaunchUninstall(
                activityContext = context,
                clearLocalVault = clearLocalVault,
                unregisterDevice = unregisterDevice,
              )
            },
            modifier = Modifier.testTag("confirm_uninstall_app_button"),
            colors = ButtonDefaults.buttonColors(containerColor = CoralError),
          ) {
            Text("আন-ইনস্টল করুন")
          }
        },
        dismissButton = {
          TextButton(onClick = { showUninstallDialog = false }) { Text("বাতিল") }
        },
      )
    }

    if (showSetupPinDialog) {
      SetupAppLockPinDialog(
        isUpdatingExisting = appLockEnabled,
        biometricAvailable = biometricSupported,
        initialBiometricChecked = appLockBiometricEnabled,
        onDismiss = { showSetupPinDialog = false },
        onConfirmPin = { newPin, bioEnabled ->
          prefsStore.setAppLockPin(newPin)
          prefsStore.appLockBiometricEnabled = bioEnabled
          appLockEnabled = prefsStore.isAppLockReady()
          appLockBiometricEnabled = bioEnabled
          showSetupPinDialog = false
          scope.launch {
            snackbarHostState.showSnackbar("অ্যাপ লক PIN সংরক্ষিত ও চালু হয়েছে ✓")
          }
        },
      )
    }

    if (showDisablePinDialog) {
      VerifyPinToDisableDialog(
        onVerifyPin = { candidate -> prefsStore.verifyAppLockPin(candidate) },
        onDismiss = { showDisablePinDialog = false },
        onDisabled = {
          prefsStore.disableAppLock()
          appLockEnabled = false
          showDisablePinDialog = false
          scope.launch {
            snackbarHostState.showSnackbar("অ্যাপ লক বন্ধ করা হয়েছে")
          }
        },
      )
    }
  }
}
