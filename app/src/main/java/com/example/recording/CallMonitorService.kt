package com.example.recording

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.DocumentsContract
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppCheckInitializer
import com.example.data.CallSyncRepository
import com.example.data.FirestoreIndexVerifier
import com.example.data.LocalPrefsStore
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Persistent foreground service that:
 * 1) Listens to Telephony call state for automatic call recording.
 * 2) Watches the connected SAF Recordings folder (+ subfolders) so new audio recordings are
 *    backed up to the hidden vault automatically as soon as they finish saving.
 * 3) Listens for ConnectivityManager network availability so any offline backups are
 *    immediately flushed to Firestore Cloud Vault and the Website once internet returns.
 */
class CallMonitorService : Service() {

  private var telephonyManager: TelephonyManager? = null
  private var modernCallback: Any? = null
  @Suppress("DEPRECATION")
  private var legacyListener: PhoneStateListener? = null
  private var isListeningTelephony = false

  private var remoteSyncListener: ListenerRegistration? = null
  private var deviceSyncListener: ListenerRegistration? = null
  private var recordingsAlertListener: ListenerRegistration? = null
  private var syncBatchesAlertListener: ListenerRegistration? = null
  private var isInitialRecordingsSnapshot = true
  private var isInitialBatchesSnapshot = true
  private val knownServerRecordingIds = HashSet<String>()
  private var remoteSyncUid: String? = null
  private var heartbeatJob: Job? = null

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var connectivityManager: ConnectivityManager? = null
  private var networkCallback: ConnectivityManager.NetworkCallback? = null
  @Volatile private var wasOnline: Boolean = false
  private var networkFlushJob: Job? = null

  private var registeredFolderUri: String = ""
  private var folderObservers = mutableListOf<ContentObserver>()
  private var folderDebounceJob: Job? = null
  private var folderPollJob: Job? = null
  private var pendingRetryJob: Job? = null

  override fun onCreate() {
    super.onCreate()
    ensureMonitorChannel()
    telephonyManager = getSystemService(TelephonyManager::class.java)
    connectivityManager = getSystemService(ConnectivityManager::class.java)
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP_MONITOR) {
      cleanupAllWatchers()
      RecorderStateHolder.setMonitorActive(false)
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    val prefs = LocalPrefsStore(this)
    val hasPhone =
      ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED
    val hasAudio =
      ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    val shouldMonitorCalls = prefs.autoRecordCalls && hasPhone && hasAudio
    val shouldWatchFolder = prefs.deviceCallFolderUri.isNotBlank() && prefs.autoImportDeviceCallFolder
    val hasPendingOffline = PendingCloudUploadManager.hasPendingItems(this)
    val shouldListenSyncAlerts =
      prefs.notifyOnWebsiteSync &&
        SyncNotificationHelper.hasNotificationPermission(this) &&
        AppCheckInitializer.isFirebaseInitialized(this) &&
        runCatching { Firebase.auth.currentUser != null }.getOrDefault(false)

    if (!shouldMonitorCalls && !shouldWatchFolder && !hasPendingOffline && !shouldListenSyncAlerts) {
      RecorderStateHolder.setMonitorActive(false)
      stopSelf()
      return START_NOT_STICKY
    }

    try {
      val notification =
        buildMonitorNotification(
          shouldMonitorCalls = shouldMonitorCalls,
          shouldWatchFolder = shouldWatchFolder,
        )
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(
          MONITOR_NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
      } else {
        startForeground(MONITOR_NOTIFICATION_ID, notification)
      }
    } catch (e: Exception) {
      Log.w(TAG, "Unable to enter foreground for CallMonitorService: ${e.message}")
      RecorderStateHolder.setMonitorActive(false)
      stopSelf()
      return START_NOT_STICKY
    }

    if (shouldMonitorCalls) {
      registerPhoneListener()
    } else {
      unregisterPhoneListener()
    }

    ensureRemoteSyncListener()
    ensureNetworkCallback()
    ensureFolderWatcher(shouldWatchFolder, prefs.deviceCallFolderUri)
    ensurePendingQueueRetryLoop()
    ensureHeartbeatLoop()
    PendingUploadSyncScheduler.ensurePeriodicSync(applicationContext)
    RecorderStateHolder.setMonitorActive(true)

    // Initial startup pass: hydrate queue count, check folder once, and flush if online
    serviceScope.launch {
      PendingCloudUploadManager.refreshState(applicationContext)
      if (shouldWatchFolder) {
        DeviceCallFolderImporter.importNewRecordings(
          context = applicationContext,
          maxFiles = 25,
          onlyModifiedWithinMs = null,
          refreshNoMedia = false,
        )
      } else if (PendingCloudUploadManager.hasPendingItems(applicationContext)) {
        PendingCloudUploadManager.flushPendingUploads(applicationContext)
      }
    }

    return START_STICKY
  }

  private fun ensureNetworkCallback() {
    val cm = connectivityManager ?: return
    wasOnline = PendingCloudUploadManager.isNetworkAvailable(applicationContext)
    if (networkCallback != null) return

    val callback =
      object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          onConnectivityChanged(likelyOnline = true)
        }

        override fun onCapabilitiesChanged(
          network: Network,
          networkCapabilities: NetworkCapabilities,
        ) {
          val hasInternet =
            networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
          val notSuspended =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
              networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            } else {
              true
            }
          onConnectivityChanged(likelyOnline = hasInternet && notSuspended)
        }

        override fun onLost(network: Network) {
          val stillOnline = PendingCloudUploadManager.isNetworkAvailable(applicationContext)
          PendingCloudUploadManager.updateNetworkState(stillOnline)
          wasOnline = stillOnline
        }
      }

    try {
      cm.registerDefaultNetworkCallback(callback)
      networkCallback = callback
    } catch (e: Exception) {
      Log.w(TAG, "Unable to register NetworkCallback: ${e.message}")
    }
  }

  private fun onConnectivityChanged(likelyOnline: Boolean) {
    PendingCloudUploadManager.updateNetworkState(likelyOnline)
    if (!likelyOnline) {
      wasOnline = false
      return
    }
    val justReconnected = !wasOnline
    wasOnline = true
    val hasPending = PendingCloudUploadManager.hasPendingItems(applicationContext)
    if (!justReconnected && !hasPending) return

    networkFlushJob?.cancel()
    networkFlushJob =
      serviceScope.launch {
        // Allow DNS & TLS sockets to settle after radio/Wi-Fi handoff
        delay(1_500L)
        if (!PendingCloudUploadManager.isNetworkAvailable(applicationContext)) return@launch

        val prefs = LocalPrefsStore(applicationContext)
        if (prefs.deviceCallFolderUri.isNotBlank() && prefs.autoImportDeviceCallFolder) {
          DeviceCallFolderImporter.importNewRecordings(
            context = applicationContext,
            maxFiles = 25,
            onlyModifiedWithinMs = null,
            refreshNoMedia = false,
          )
        }
        PendingCloudUploadManager.flushPendingUploads(applicationContext)
      }
  }

  private fun ensureFolderWatcher(enabled: Boolean, rawFolderUri: String) {
    if (!enabled || rawFolderUri.isBlank()) {
      unregisterFolderObservers()
      folderPollJob?.cancel()
      folderPollJob = null
      registeredFolderUri = ""
      return
    }

    if (registeredFolderUri != rawFolderUri || folderObservers.isEmpty()) {
      registerFolderObservers(rawFolderUri)
    }

    if (folderPollJob == null || folderPollJob?.isActive != true) {
      folderPollJob =
        serviceScope.launch {
          while (isActive) {
            delay(FOLDER_POLL_INTERVAL_MS)
            val prefs = LocalPrefsStore(applicationContext)
            if (prefs.deviceCallFolderUri.isBlank() || !prefs.autoImportDeviceCallFolder) {
              break
            }
            DeviceCallFolderImporter.importNewRecordings(
              context = applicationContext,
              maxFiles = 25,
              onlyModifiedWithinMs = null,
              refreshNoMedia = false,
            )
            if (PendingCloudUploadManager.hasPendingItems(applicationContext) &&
              PendingCloudUploadManager.isNetworkAvailable(applicationContext)
            ) {
              PendingCloudUploadManager.flushPendingUploads(applicationContext)
            }
          }
        }
    }
  }

  private fun registerFolderObservers(rawFolderUri: String) {
    unregisterFolderObservers()
    registeredFolderUri = rawFolderUri

    serviceScope.launch {
      val treeUri =
        try {
          Uri.parse(rawFolderUri)
        } catch (_: Exception) {
          return@launch
        }

      val folderDocIds = DeviceCallFolderImporter.listAllDirectoryIds(applicationContext, treeUri)
      val urisToWatch =
        folderDocIds
          .mapNotNull { docId ->
            try {
              DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            } catch (_: Exception) {
              null
            }
          }
          .distinct()

      val handler = Handler(Looper.getMainLooper())
      val observer =
        object : ContentObserver(handler) {
          override fun onChange(selfChange: Boolean) {
            onChange(selfChange, null)
          }

          override fun onChange(selfChange: Boolean, uri: Uri?) {
            val uriStr = uri?.toString().orEmpty()
            if (uriStr.contains(".nomedia", ignoreCase = true)) return
            scheduleDebouncedFolderScan()
          }
        }

      var registeredAny = false
      for (watchUri in urisToWatch) {
        try {
          contentResolver.registerContentObserver(watchUri, true, observer)
          registeredAny = true
        } catch (e: Exception) {
          Log.w(TAG, "Failed registering observer on $watchUri: ${e.message}")
        }
      }
      if (registeredAny) {
        synchronized(folderObservers) {
          folderObservers += observer
        }
      }
    }
  }

  private fun scheduleDebouncedFolderScan() {
    folderDebounceJob?.cancel()
    folderDebounceJob =
      serviceScope.launch {
        // Coalesce burst file-write events & let OEM recorder finish closing file
        delay(2_800L)
        val prefs = LocalPrefsStore(applicationContext)
        if (prefs.deviceCallFolderUri.isBlank() || !prefs.autoImportDeviceCallFolder) return@launch
        DeviceCallFolderImporter.importNewRecordings(
          context = applicationContext,
          maxFiles = 25,
          onlyModifiedWithinMs = null,
          refreshNoMedia = false,
        )
      }
  }

  private fun unregisterFolderObservers() {
    synchronized(folderObservers) {
      for (observer in folderObservers) {
        try {
          contentResolver.unregisterContentObserver(observer)
        } catch (_: Exception) {}
      }
      folderObservers.clear()
    }
    folderDebounceJob?.cancel()
    folderDebounceJob = null
  }

  private fun registerPhoneListener() {
    if (isListeningTelephony) return
    val tm = telephonyManager ?: return
    val hasPhone =
      ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasPhone) return

    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        registerModernCallback(tm)
      } else {
        registerLegacyListener(tm)
      }
      isListeningTelephony = true
    } catch (e: SecurityException) {
      Log.w(TAG, "Missing READ_PHONE_STATE for telephony listener: ${e.message}")
    } catch (e: Exception) {
      Log.w(TAG, "Failed registering telephony listener: ${e.message}")
    }
  }

  @RequiresApi(Build.VERSION_CODES.S)
  private fun registerModernCallback(tm: TelephonyManager) {
    val cb =
      object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
          CallStateCoordinator.handleTelephonyState(this@CallMonitorService, state, "TelephonyCallback")
        }
      }
    tm.registerTelephonyCallback(mainExecutor, cb)
    modernCallback = cb
  }

  @Suppress("DEPRECATION")
  private fun registerLegacyListener(tm: TelephonyManager) {
    val listener =
      object : PhoneStateListener() {
        @Deprecated("Deprecated in Java")
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
          CallStateCoordinator.handleTelephonyState(
            this@CallMonitorService,
            state,
            "PhoneStateListener",
          )
        }
      }
    tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
    legacyListener = listener
  }

  private fun unregisterPhoneListener() {
    if (!isListeningTelephony) return
    val tm = telephonyManager ?: return
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (modernCallback as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }
        modernCallback = null
      } else {
        @Suppress("DEPRECATION")
        legacyListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
        legacyListener = null
      }
    } catch (_: Exception) {}
    isListeningTelephony = false
  }

  private fun ensureMonitorChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          MONITOR_CHANNEL_ID,
          getString(R.string.notification_monitor_channel_name),
          NotificationManager.IMPORTANCE_MIN,
        ).apply {
          description = getString(R.string.notification_monitor_channel_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildMonitorNotification(
    shouldMonitorCalls: Boolean,
    shouldWatchFolder: Boolean,
  ): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this,
        10,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val subtitle =
      when {
        shouldMonitorCalls && shouldWatchFolder ->
          "নতুন রেকর্ডিং ফোল্ডার ও কল মনিটর চলছে — অফলাইনে ব্যাকআপ হবে"
        shouldWatchFolder ->
          "ফোল্ডারে নতুন রেকর্ডিং এলেই স্বয়ংক্রিয়ভাবে ভল্ট ও ওয়েবসাইটে পাঠাবে"
        else -> getString(R.string.notification_monitor_text)
      }
    return NotificationCompat.Builder(this, MONITOR_CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_btn_speak_now)
      .setContentTitle(getString(R.string.notification_monitor_title))
      .setContentText(subtitle)
      .setOngoing(true)
      .setPriority(NotificationCompat.PRIORITY_MIN)
      .setContentIntent(openIntent)
      .build()
  }

  private fun ensurePendingQueueRetryLoop() {
    if (pendingRetryJob?.isActive == true) return
    pendingRetryJob =
      serviceScope.launch {
        while (isActive) {
          delay(PENDING_RETRY_INTERVAL_MS)
          if (PendingCloudUploadManager.hasPendingItems(applicationContext) &&
            PendingCloudUploadManager.isNetworkAvailable(applicationContext)
          ) {
            PendingCloudUploadManager.flushPendingUploads(applicationContext)
          }
        }
      }
  }

  private fun ensureHeartbeatLoop() {
    if (heartbeatJob?.isActive == true) return
    heartbeatJob =
      serviceScope.launch {
        while (isActive) {
          // Self-heal listeners in case permissions or Firebase Auth finished restoring after boot.
          val prefs = LocalPrefsStore(applicationContext)
          val hasPhone =
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_PHONE_STATE) ==
              PackageManager.PERMISSION_GRANTED
          val hasAudio =
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED
          if (prefs.autoRecordCalls && hasPhone && hasAudio && !isListeningTelephony) {
            registerPhoneListener()
          }
          ensureRemoteSyncListener()
          sendDeviceHeartbeatIfOnline()
          delay(HEARTBEAT_INTERVAL_MS)
        }
      }
  }

  private suspend fun sendDeviceHeartbeatIfOnline() {
    if (!PendingCloudUploadManager.isNetworkAvailable(applicationContext)) return
    val uid =
      try {
        Firebase.auth.currentUser?.uid
      } catch (_: Exception) {
        null
      } ?: return
    try {
      AppCheckInitializer.configureAppCheck(applicationContext)
      val prefs = LocalPrefsStore(applicationContext)
      val repository = CallSyncRepository(applicationContext)
      val myDeviceId = DeviceIdentityManager.getDeviceId(applicationContext)
      val res =
        repository.upsertCurrentDevice(
          userId = uid,
          deviceId = myDeviceId,
          localDeviceName = DeviceIdentityManager.getDeviceName(applicationContext),
          deviceModel = DeviceIdentityManager.getDeviceModel(),
          osVersion = DeviceIdentityManager.getOsVersionLabel(),
          autoRecordEnabled = prefs.autoRecordCalls,
          folderLabel = prefs.deviceCallFolderLabel,
          pendingBackupCount = PendingCloudUploadManager.pendingCountFlow.value.toLong(),
        )
      res.getOrNull()?.let { authoritativeName ->
        if (authoritativeName.isNotBlank()) {
          DeviceIdentityManager.saveDeviceAlias(applicationContext, authoritativeName)
        }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Device heartbeat skipped: ${e.message}")
    }
  }

  private fun ensureRemoteSyncListener() {
    val uid =
      try {
        Firebase.auth.currentUser?.uid
      } catch (_: Exception) {
        null
      } ?: return
    if (remoteSyncListener != null &&
      deviceSyncListener != null &&
      recordingsAlertListener != null &&
      syncBatchesAlertListener != null &&
      remoteSyncUid == uid
    ) {
      return
    }
    remoteSyncListener?.remove()
    deviceSyncListener?.remove()
    recordingsAlertListener?.remove()
    syncBatchesAlertListener?.remove()
    remoteSyncUid = uid
    isInitialRecordingsSnapshot = true
    isInitialBatchesSnapshot = true
    knownServerRecordingIds.clear()
    try {
      val dbId = getString(R.string.firestore_database_id)
      val db = FirebaseFirestore.getInstance(dbId)
      remoteSyncListener =
        db.collection("users").document(uid).addSnapshotListener { snap, err ->
          if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
          val nonce = snap.getLong("remoteSyncNonce") ?: 0L
          if (nonce > 0L) {
            DeviceCallFolderImporter.handleRemoteSyncRequestIfNeeded(applicationContext, nonce)
          }
        }

      val myDeviceId =
        DeviceIdentityManager.getDeviceId(applicationContext)
          .trim()
          .replace(Regex("[^a-zA-Z0-9_-]"), "_")
          .take(128)
      if (myDeviceId.isNotBlank()) {
        deviceSyncListener =
          db.collection("users")
            .document(uid)
            .collection("devices")
            .document(myDeviceId)
            .addSnapshotListener { snap, err ->
              if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
              val nonce = snap.getLong("remoteSyncNonce") ?: 0L
              if (nonce > 0L) {
                DeviceCallFolderImporter.handleRemoteSyncRequestIfNeeded(applicationContext, nonce)
              }
              val remoteName = snap.getString("deviceName")?.trim().orEmpty()
              if (remoteName.isNotBlank()) {
                DeviceIdentityManager.saveDeviceAlias(applicationContext, remoteName)
              }
              val remoteAutoRecord = snap.getBoolean("autoRecordEnabled")
              if (remoteAutoRecord != null) {
                val prefs = LocalPrefsStore(applicationContext)
                if (prefs.autoRecordCalls != remoteAutoRecord) {
                  prefs.autoRecordCalls = remoteAutoRecord
                  if (remoteAutoRecord) {
                    registerPhoneListener()
                  } else {
                    unregisterPhoneListener()
                  }
                }
              }
            }
      }

      syncBatchesAlertListener =
        db.collection("users")
          .document(uid)
          .collection("sync_batches")
          .orderBy("createdAt", Query.Direction.DESCENDING)
          .limit(15)
          .addSnapshotListener { snap, err ->
            if (err != null) {
              if (FirestoreIndexVerifier.isMissingIndexError(err)) {
                FirestoreIndexVerifier.markFallbackRequired(
                  FirestoreIndexVerifier.KEY_SYNC_BATCHES_TIMELINE,
                  err.message,
                )
              }
              Log.w(TAG, "sync_batches listener error: ${err.message}")
              return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            val prefs = LocalPrefsStore(applicationContext)
            if (isInitialBatchesSnapshot) {
              isInitialBatchesSnapshot = false
              snap.documents.forEach { doc ->
                prefs.markRecordingIdNotified("batch_${doc.id}")
              }
              return@addSnapshotListener
            }
            if (!prefs.notifyOnWebsiteSync) return@addSnapshotListener

            for (change in snap.documentChanges) {
              if (change.type != DocumentChange.Type.ADDED) continue
              val doc = change.document
              if (doc.metadata.hasPendingWrites()) continue

              val batchId = doc.getString("batchId")?.trim().orEmpty().ifBlank { doc.id }
              val batchDedupKey = "batch_$batchId"
              val sourceDeviceId = doc.getString("sourceDeviceId").orEmpty()
              val isTest = doc.getBoolean("isTest") == true

              @Suppress("UNCHECKED_CAST")
              val recordingIds =
                (doc.get("recordingIds") as? List<*>)
                  ?.mapNotNull { it?.toString()?.trim()?.takeIf { id -> id.isNotEmpty() } }
                  .orEmpty()

              // Pre-mark every recording in this batch before individual listener fires
              recordingIds.forEach { recId ->
                knownServerRecordingIds.add(recId)
                prefs.markRecordingIdNotified(recId)
              }

              if (prefs.hasNotifiedRecordingId(batchDedupKey)) continue
              if (sourceDeviceId.isNotBlank() && sourceDeviceId == myDeviceId) {
                prefs.markRecordingIdNotified(batchDedupKey)
                continue
              }

              val latestCaller = doc.getString("latestCallerLabel").orEmpty().ifBlank { "কল রেকর্ডিং" }
              val viaWebhook = doc.getBoolean("viaWebhook") == true
              val totalDur = doc.getLong("totalDurationSeconds") ?: 0L
              val devName = doc.getString("sourceDeviceName").orEmpty()
              val targetCount = (doc.getLong("targetDeviceCount") ?: 0L).toInt()
              val recCount = (doc.getLong("recordingCount") ?: recordingIds.size.toLong()).toInt()

              if (isTest) {
                prefs.markRecordingIdNotified(batchDedupKey)
                SyncNotificationHelper.sendTestBatchSyncNotification(
                  context = applicationContext,
                  connectedDeviceCount = targetCount,
                )
              } else {
                val displayIds =
                  if (recordingIds.size >= recCount) recordingIds
                  else recordingIds + List((recCount - recordingIds.size).coerceAtLeast(0)) { "" }
                SyncNotificationHelper.notifyBatchUploadedToWebsite(
                  context = applicationContext,
                  recordingIds = displayIds,
                  latestCallerLabel = latestCaller,
                  viaWebhook = viaWebhook,
                  batchId = batchId,
                  totalDurationSeconds = totalDur,
                  sourceDeviceName = devName,
                  targetDeviceCount = targetCount,
                )
              }
            }
          }

      recordingsAlertListener =
        db.collection("users")
          .document(uid)
          .collection("recordings")
          .orderBy("updatedAt", Query.Direction.DESCENDING)
          .limit(25)
          .addSnapshotListener { snap, err ->
            if (err != null) {
              Log.w(TAG, "recordings alert listener error: ${err.message}")
              return@addSnapshotListener
            }
            if (snap == null) return@addSnapshotListener
            if (isInitialRecordingsSnapshot) {
              isInitialRecordingsSnapshot = false
              snap.documents.forEach { knownServerRecordingIds.add(it.id) }
              return@addSnapshotListener
            }
            val prefs = LocalPrefsStore(applicationContext)
            if (!prefs.notifyOnWebsiteSync) return@addSnapshotListener

            for (change in snap.documentChanges) {
              val doc = change.document
              val recId = doc.id
              val uploadStatus = doc.getString("uploadStatus").orEmpty()
              val chunkCount = doc.getLong("audioChunkCount") ?: 0L
              val audioUrl = doc.getString("audioUrl").orEmpty()
              val recDeviceId = doc.getString("deviceId").orEmpty()
              val isFromOtherDevice = recDeviceId.isNotBlank() && recDeviceId != myDeviceId
              val isReadyInWebsite =
                uploadStatus == "UPLOADED" || chunkCount > 0L || audioUrl.isNotBlank()

              if ((change.type == DocumentChange.Type.ADDED || change.type == DocumentChange.Type.MODIFIED) &&
                isFromOtherDevice &&
                isReadyInWebsite &&
                !doc.metadata.hasPendingWrites() &&
                !prefs.hasNotifiedRecordingId(recId)
              ) {
                knownServerRecordingIds.add(recId)
                SyncNotificationHelper.notifyRecordingReachedWebsite(
                  context = applicationContext,
                  recordingId = recId,
                  contactName = doc.getString("contactName").orEmpty(),
                  phoneNumber = doc.getString("phoneNumber").orEmpty(),
                  callDirection = doc.getString("callDirection").orEmpty(),
                  durationSeconds = doc.getLong("durationSeconds") ?: 0L,
                  deviceName = doc.getString("deviceName").orEmpty(),
                  viaWebhook = uploadStatus == "UPLOADED",
                )
              } else if (change.type == DocumentChange.Type.ADDED) {
                knownServerRecordingIds.add(recId)
              }
            }
          }
    } catch (e: Exception) {
      Log.w(TAG, "Unable to register remote sync listener: ${e.message}")
    }
  }

  private fun cleanupAllWatchers() {
    unregisterPhoneListener()
    unregisterFolderObservers()
    folderPollJob?.cancel()
    folderPollJob = null
    pendingRetryJob?.cancel()
    pendingRetryJob = null
    heartbeatJob?.cancel()
    heartbeatJob = null
    networkFlushJob?.cancel()
    networkFlushJob = null
    networkCallback?.let { cb ->
      try {
        connectivityManager?.unregisterNetworkCallback(cb)
      } catch (_: Exception) {}
    }
    networkCallback = null
    remoteSyncListener?.remove()
    remoteSyncListener = null
    deviceSyncListener?.remove()
    deviceSyncListener = null
    recordingsAlertListener?.remove()
    recordingsAlertListener = null
    syncBatchesAlertListener?.remove()
    syncBatchesAlertListener = null
    knownServerRecordingIds.clear()
    isInitialRecordingsSnapshot = true
    isInitialBatchesSnapshot = true
    remoteSyncUid = null
  }

  override fun onDestroy() {
    cleanupAllWatchers()
    serviceScope.cancel()
    RecorderStateHolder.setMonitorActive(false)
    super.onDestroy()
  }

  companion object {
    private const val TAG = "CallMonitorService"
    private const val MONITOR_CHANNEL_ID = "callsync_monitor_channel"
    private const val MONITOR_NOTIFICATION_ID = 4011
    private const val FOLDER_POLL_INTERVAL_MS = 18_000L
    private const val PENDING_RETRY_INTERVAL_MS = 30_000L
    private const val HEARTBEAT_INTERVAL_MS = 240_000L
    private const val ACTION_START_MONITOR = "com.example.recording.ACTION_START_MONITOR"
    private const val ACTION_STOP_MONITOR = "com.example.recording.ACTION_STOP_MONITOR"

    fun start(context: Context) {
      val appCtx = context.applicationContext
      val prefs = LocalPrefsStore(appCtx)
      val hasPhone =
        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_PHONE_STATE) ==
          PackageManager.PERMISSION_GRANTED
      val hasAudio =
        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED

      val shouldMonitorCalls = prefs.autoRecordCalls && hasPhone && hasAudio
      val shouldWatchFolder =
        prefs.deviceCallFolderUri.isNotBlank() && prefs.autoImportDeviceCallFolder
      val hasPendingOffline = PendingCloudUploadManager.hasPendingItems(appCtx)
      val shouldListenSyncAlerts =
        prefs.notifyOnWebsiteSync &&
          SyncNotificationHelper.hasNotificationPermission(appCtx) &&
          AppCheckInitializer.isFirebaseInitialized(appCtx) &&
          runCatching { Firebase.auth.currentUser != null }.getOrDefault(false)

      if (!shouldMonitorCalls && !shouldWatchFolder && !hasPendingOffline && !shouldListenSyncAlerts) return

      val intent =
        Intent(appCtx, CallMonitorService::class.java).apply { action = ACTION_START_MONITOR }
      try {
        ContextCompat.startForegroundService(appCtx, intent)
      } catch (e: Exception) {
        Log.w(TAG, "Cannot start CallMonitorService from current state: ${e.message}")
      }
    }

    fun stop(context: Context) {
      val appCtx = context.applicationContext
      try {
        appCtx.stopService(Intent(appCtx, CallMonitorService::class.java))
      } catch (_: Exception) {}
      RecorderStateHolder.setMonitorActive(false)
    }
  }
}
