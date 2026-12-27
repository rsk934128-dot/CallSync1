package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AppCheckInitializer
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection
import com.example.recording.CallRecorderService
import com.example.recording.PendingCloudUploadManager
import com.example.recording.PendingUploadSyncScheduler
import com.example.recording.StorageCleanupScheduler
import com.example.recording.SyncNotificationHelper
import com.example.ui.AuthenticatedCallSyncShell
import com.example.ui.auth.AuthScreen
import com.example.ui.security.AppLockController
import com.example.ui.security.AppLockScreen
import com.example.ui.theme.CallSyncTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
  private var openRecordingsNonce by mutableStateOf(0)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    AppCheckInitializer.configureAppCheck(this, intent)
    PendingUploadSyncScheduler.ensurePeriodicSync(this)
    StorageCleanupScheduler.syncSchedule(this)
    if (PendingCloudUploadManager.hasPendingItems(this)) {
      PendingUploadSyncScheduler.enqueueImmediateSync(this)
    }
    enableEdgeToEdge()
    handleAutoStartIntent(intent)
    setContent {
      CallSyncTheme {
        AppRoot(openRecordingsNonce = openRecordingsNonce)
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleAutoStartIntent(intent)
  }

  private fun handleAutoStartIntent(intent: Intent?) {
    try {
      if (intent?.getStringExtra(SyncNotificationHelper.EXTRA_OPEN_TAB) ==
        SyncNotificationHelper.TAB_RECORDINGS
      ) {
        intent.removeExtra(SyncNotificationHelper.EXTRA_OPEN_TAB)
        openRecordingsNonce += 1
      }
      if (intent?.getBooleanExtra(CallRecorderService.EXTRA_AUTO_START_FROM_NOTIF, false) == true) {
        intent.removeExtra(CallRecorderService.EXTRA_AUTO_START_FROM_NOTIF)
        val phone = intent.getStringExtra(CallRecorderService.EXTRA_PHONE_NUMBER).orEmpty().ifBlank { "ডিফল্ট কল" }
        val name = intent.getStringExtra(CallRecorderService.EXTRA_CONTACT_NAME).orEmpty()
        val dir = CallDirection.safeValueOf(intent.getStringExtra(CallRecorderService.EXTRA_CALL_DIRECTION))
        CallRecorderService.startRecording(this, phone, name, dir)
      }
    } catch (_: Exception) {}
  }
}

@Composable
fun AppRoot(openRecordingsNonce: Int = 0) {
  val context = LocalContext.current
  val prefsStore = remember(context) { LocalPrefsStore(context) }
  var isAppLocked by remember { mutableStateOf(prefsStore.isAppLockReady()) }
  val firebaseReady = remember(context) { AppCheckInitializer.isFirebaseInitialized(context) }
  var currentUser by
    remember(firebaseReady) {
      mutableStateOf(
        if (firebaseReady) {
          runCatching { Firebase.auth.currentUser }.getOrNull()
        } else {
          null
        }
      )
    }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, prefsStore) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP &&
        prefsStore.isAppLockReady() &&
        AppLockController.consumeShouldLockOnBackground()
      ) {
        isAppLocked = true
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  DisposableEffect(firebaseReady) {
    if (!firebaseReady) {
      onDispose {}
    } else {
      val authInstance = runCatching { Firebase.auth }.getOrNull()
      val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
      authInstance?.addAuthStateListener(listener)
      onDispose { authInstance?.removeAuthStateListener(listener) }
    }
  }

  if (isAppLocked && prefsStore.isAppLockReady()) {
    AppLockScreen(
      biometricEnabled = prefsStore.appLockBiometricEnabled,
      onVerifyPin = { candidate -> prefsStore.verifyAppLockPin(candidate) },
      onUnlocked = { isAppLocked = false },
    )
    return
  }

  val user = currentUser
  if (user == null) {
    AuthScreen(
      firebaseReady = firebaseReady,
      onAuthSuccess = {
        currentUser =
          if (firebaseReady) runCatching { Firebase.auth.currentUser }.getOrNull() else null
      },
    )
  } else {
    key(user.uid) {
      AuthenticatedCallSyncShell(
        currentUser = user,
        openRecordingsNonce = openRecordingsNonce,
        onLockNow = {
          if (prefsStore.isAppLockReady()) {
            isAppLocked = true
          }
        },
      )
    }
  }
}
