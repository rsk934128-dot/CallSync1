package com.example.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.util.Log
import com.example.BuildConfig
import com.example.recording.CallSyncCallAccessibilityService
import com.example.recording.OemPermissionHelper
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class ShizukuUiState(
  val isAppInstalled: Boolean = false,
  val isBinderAlive: Boolean = false,
  val hasPermission: Boolean = false,
  val shizukuUid: Int = -1,
  val isProvisioning: Boolean = false,
  val statusMessage: String? = null,
  val lastDiagnosticMessage: String? = null,
  val showDeveloperOptionsShortcut: Boolean = false,
) {
  val isRootMode: Boolean
    get() = shizukuUid == 0

  val isReadyToProvision: Boolean
    get() = isBinderAlive && hasPermission
}

object ShizukuManager {
  private const val TAG = "ShizukuManager"
  private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
  private const val SHIZUKU_PERMISSION_REQUEST_CODE = 5104

  private val _state = MutableStateFlow(ShizukuUiState())
  val state: StateFlow<ShizukuUiState> = _state.asStateFlow()

  @Volatile private var initialized = false
  @Volatile private var appContext: Context? = null

  private val binderReceivedListener =
    Shizuku.OnBinderReceivedListener {
      appContext?.let { refreshState(it) }
    }

  private val binderDeadListener =
    Shizuku.OnBinderDeadListener {
      appContext?.let { refreshState(it) }
    }

  private val permissionResultListener =
    Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
      if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
        val granted = grantResult == PackageManager.PERMISSION_GRANTED
        appContext?.let { refreshState(it) }
        _state.value =
          _state.value.copy(
            statusMessage =
              if (granted) "Shizuku অনুমতি অনুমোদিত হয়েছে ✓"
              else "Shizuku অনুমতি প্রত্যাখ্যান করা হয়েছে",
          )
      }
    }

  fun init(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    if (!initialized) {
      initialized = true
      try {
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
      } catch (e: Exception) {
        Log.w(TAG, "Failed registering Shizuku listeners: ${e.message}")
      }
    }
    refreshState(ctx)
  }

  fun refreshState(context: Context) {
    val ctx = context.applicationContext
    appContext = ctx
    val installed = isPackageInstalled(ctx, SHIZUKU_PACKAGE)
    val alive =
      try {
        Shizuku.pingBinder()
      } catch (_: Exception) {
        false
      }
    val hasPerm =
      if (alive) {
        try {
          !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
          false
        }
      } else {
        false
      }
    val uid =
      if (alive && hasPerm) {
        try {
          Shizuku.getUid()
        } catch (_: Exception) {
          -1
        }
      } else {
        -1
      }

    _state.value =
      _state.value.copy(
        isAppInstalled = installed,
        isBinderAlive = alive,
        hasPermission = hasPerm,
        shizukuUid = uid,
      )
  }

  fun requestPermission(context: Context) {
    refreshState(context)
    val current = _state.value
    if (!current.isBinderAlive) {
      _state.value =
        current.copy(
          statusMessage = "প্রথমে Shizuku অ্যাপ ওপেন করে Wireless Debugging / Start চালু করুন",
        )
      return
    }
    try {
      if (Shizuku.isPreV11()) {
        _state.value = current.copy(statusMessage = "Shizuku ভার্সন আপডেট করুন (v11+ প্রয়োজন)")
        return
      }
      if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
        refreshState(context)
        return
      }
      Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
    } catch (e: Exception) {
      _state.value = current.copy(statusMessage = "Shizuku অনুমতি চাওয়া যায়নি: ${e.message}")
    }
  }

  fun openShizukuAppOrDownload(context: Context) {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
    if (launchIntent != null) {
      launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      try {
        context.startActivity(launchIntent)
        return
      } catch (_: Exception) {}
    }

    val marketIntent =
      Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    try {
      context.startActivity(marketIntent)
    } catch (_: Exception) {
      val webIntent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      try {
        context.startActivity(webIntent)
      } catch (_: Exception) {}
    }
  }

  suspend fun provisionAllPermissionsViaShizuku(context: Context): Result<String> {
    val ctx = context.applicationContext
    refreshState(ctx)
    val snapshot = _state.value
    if (!snapshot.isBinderAlive) {
      return Result.failure(IllegalStateException("Shizuku চালু নেই"))
    }
    if (!snapshot.hasPermission) {
      return Result.failure(IllegalStateException("Shizuku অনুমতি দেওয়া হয়নি"))
    }

    _state.value =
      _state.value.copy(
        isProvisioning = true,
        statusMessage = null,
        lastDiagnosticMessage = null,
        showDeveloperOptionsShortcut = false,
      )

    return withContext(Dispatchers.IO) {
      val serviceArgs =
        Shizuku.UserServiceArgs(
          ComponentName(ctx, CallSyncShizukuServiceImpl::class.java),
        )
          .daemon(false)
          .processNameSuffix("shizuku_setup")
          .debuggable(BuildConfig.DEBUG)
          .version(BuildConfig.VERSION_CODE)

      var boundConnection: ServiceConnection? = null
      try {
        val bindPair =
          withTimeoutOrNull(9_000L) {
            bindUserServiceAsync(serviceArgs)
          }
            ?: return@withContext Result.failure(
              IllegalStateException("Shizuku সার্ভিসে সংযোগ করতে সময় বেশি লেগেছে")
            )

        val remote = bindPair.first
        boundConnection = bindPair.second

        val pkg = ctx.packageName
        val myUid = Process.myUid()
        val accessibilityComp = "$pkg/${CallSyncCallAccessibilityService::class.java.name}"

        val userRaw = remote.runShellCommand("am get-current-user")
        val targetUserId =
          if (userRaw.startsWith("OK:")) {
            userRaw.removePrefix("OK:").trim().toIntOrNull()?.toString() ?: "0"
          } else {
            "0"
          }

        // 1. Unlock Android 13-15 Restricted Settings & Enhanced Confirmation Mode
        val restrictedCmds =
          listOf(
            "cmd appops set --user $targetUserId $pkg ACCESS_RESTRICTED_SETTINGS allow",
            "appops set $pkg ACCESS_RESTRICTED_SETTINGS allow",
            "cmd appops set --uid $myUid ACCESS_RESTRICTED_SETTINGS allow",
            "cmd enhanced_confirmation clear-restriction $pkg",
          )
        val restrictedResults = restrictedCmds.map { cmd -> remote.runShellCommand(cmd) }
        val appOpsModeRes = remote.runShellCommand("cmd appops get $pkg ACCESS_RESTRICTED_SETTINGS")

        // 2. Grant core runtime permissions for the active user
        val perms =
          buildList {
            add("android.permission.RECORD_AUDIO")
            add("android.permission.READ_PHONE_STATE")
            add("android.permission.READ_CALL_LOG")
            add("android.permission.READ_CONTACTS")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              add("android.permission.POST_NOTIFICATIONS")
            }
          }
        perms.forEach { perm ->
          val res = remote.runShellCommand("pm grant --user $targetUserId $pkg $perm")
          if (!res.startsWith("OK:")) {
            remote.runShellCommand("pm grant $pkg $perm")
          }
        }

        // 3. Background battery & power exemptions
        remote.runShellCommand("cmd deviceidle whitelist +$pkg")
        remote.runShellCommand("appops set --user $targetUserId $pkg RUN_IN_BACKGROUND allow")
        remote.runShellCommand("appops set --user $targetUserId $pkg RUN_ANY_IN_BACKGROUND allow")

        // 4. Enable CallSync Accessibility Service safely (never mix ERR(...) output into the list)
        var getAccRes =
          remote.runShellCommand("settings get --user $targetUserId secure enabled_accessibility_services")
        if (!getAccRes.startsWith("OK:")) {
          getAccRes = remote.runShellCommand("settings get secure enabled_accessibility_services")
        }

        val existingList =
          if (getAccRes.startsWith("OK:")) {
            val raw = getAccRes.removePrefix("OK:").trim()
            if (raw.isBlank() || raw.equals("null", ignoreCase = true)) {
              emptyList()
            } else {
              raw.split(':').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }
            }
          } else {
            emptyList()
          }

        val othersOnly =
          existingList.filterNot { it.equals(accessibilityComp, ignoreCase = true) }
        val mergedList = othersOnly + accessibilityComp
        val escapedJoined = mergedList.joinToString(":").replace("'", "'\\''")

        var putAccRes =
          remote.runShellCommand(
            "settings put --user $targetUserId secure enabled_accessibility_services '$escapedJoined'",
          )
        if (!putAccRes.startsWith("OK:")) {
          putAccRes =
            remote.runShellCommand(
              "settings put secure enabled_accessibility_services '$escapedJoined'",
            )
        }
        val putEnabledRes =
          remote.runShellCommand("settings put --user $targetUserId secure accessibility_enabled 1")
        if (!putEnabledRes.startsWith("OK:")) {
          remote.runShellCommand("settings put secure accessibility_enabled 1")
        }

        // 5. If running in Root mode (uid=0), unlock CAPTURE_AUDIO_OUTPUT AppOp when supported
        if (snapshot.isRootMode) {
          remote.runShellCommand("appops set $pkg CAPTURE_AUDIO_OUTPUT allow")
        }

        // Wait briefly so AccessibilityManagerService binds or rejects restricted services
        delay(750L)

        val isBoundNow = CallSyncCallAccessibilityService.isBound()
        val isListedInSettingsNow = CallSyncCallAccessibilityService.isEnabledInSettings(ctx)

        val combinedErrors =
          (restrictedResults + listOf(getAccRes, putAccRes, putEnabledRes))
            .filter { it.startsWith("ERR(") }
            .joinToString(" | ")

        val hasSecurityDenial =
          combinedErrors.contains("SecurityException", ignoreCase = true) ||
            combinedErrors.contains("Permission denial", ignoreCase = true) ||
            combinedErrors.contains("WRITE_SECURE_SETTINGS", ignoreCase = true)

        val restrictedDenied =
          appOpsModeRes.contains("errored", ignoreCase = true) ||
            appOpsModeRes.contains("deny", ignoreCase = true) ||
            appOpsModeRes.contains("ignore", ignoreCase = true)

        val msg: String
        var diagnostic: String? = null
        var needDevOptions = false

        when {
          isBoundNow -> {
            msg = "Shizuku দিয়ে Restricted Settings, Accessibility ও সব পারমিশন চালু হয়েছে ✓"
          }
          isListedInSettingsNow -> {
            msg =
              "পারমিশন যুক্ত হয়েছে — Accessibility পেজ থেকে CallSync সুইচ একবার যাচাই করুন"
            diagnostic =
              "সিস্টেম তালিকায় CallSync যুক্ত হয়েছে, তবে এখনও সার্ভিসটি কানেক্ট হয়নি (ব্যাটারি বা সিস্টেম ব্লক হতে পারে)। নিচের 'Accessibility সেটিংস খুলুন' বাটন থেকে সুইচটি Off → On করে Auto-Launch চালু করুন।"
          }
          hasSecurityDenial -> {
            needDevOptions = true
            val devToggleName =
              when {
                OemPermissionHelper.isOplusColorOsDevice() -> "'Disable permission monitoring'"
                OemPermissionHelper.isXiaomiDevice() -> "'USB debugging (Security settings)'"
                else -> "Developer Security Permission টগল"
              }
            msg =
              "ফোনের সিকিউরিটি ব্লকের কারণে Shizuku Accessibility চালু করতে পারেনি"
            diagnostic =
              "আপনার ${OemPermissionHelper.deviceManufacturerLabel()} ফোনের Developer Options-এ $devToggleName বন্ধ থাকায় Shizuku দিয়ে Accessibility পরিবর্তন আটকে গেছে। 'Developer Options খুলুন' থেকে সেটি অন করে আবার চেষ্টা করুন, অথবা নিচের 'ধাপ ১ (App Info → ⋮ → Allow restricted settings)' দিয়ে ম্যানুয়ালি চালু করুন।"
          }
          else -> {
            val reasonTag =
              if (restrictedDenied) "Android 13–15 Restricted Settings (ECM) ব্লক"
              else "সিস্টেম Accessibility অনুমতি দেয়নি"
            msg = "মাইক্রোফোন ও কল পারমিশন চালু হয়েছে — Accessibility ম্যানুয়ালি অন করতে হবে"
            diagnostic =
              "$reasonTag থাকায় Android সিস্টেম Shizuku (ADB) দিয়ে সরাসরি Accessibility অন করা আটকে দিয়েছে। নিচের 'ধাপ ১: App Info খুলুন' → উপরে ⋮ মেনু → 'Allow restricted settings' দিন, তারপর 'ধাপ ২: Accessibility সেটিংস খুলুন' থেকে CallSync চালু করুন।"
          }
        }

        _state.value =
          _state.value.copy(
            lastDiagnosticMessage = diagnostic,
            showDeveloperOptionsShortcut = needDevOptions,
          )
        Result.success(msg)
      } catch (e: Exception) {
        Log.e(TAG, "Shizuku permission provisioning failed", e)
        _state.value =
          _state.value.copy(
            lastDiagnosticMessage = "Shizuku সেটআপ ত্রুটি: ${e.message.orEmpty()}",
            showDeveloperOptionsShortcut = false,
          )
        Result.failure(e)
      } finally {
        boundConnection?.let { conn ->
          try {
            Shizuku.unbindUserService(serviceArgs, conn, true)
          } catch (_: Exception) {}
        }
        refreshState(ctx)
        _state.value = _state.value.copy(isProvisioning = false)
      }
    }
  }

  fun clearMessage() {
    _state.value = _state.value.copy(statusMessage = null)
  }

  private suspend fun bindUserServiceAsync(
    args: Shizuku.UserServiceArgs,
  ): Pair<ICallSyncShizukuService, ServiceConnection> =
    suspendCancellableCoroutine { cont ->
      val connection =
        object : ServiceConnection {
          override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val service = ICallSyncShizukuService.Stub.asInterface(binder)
            if (cont.isActive) {
              if (service != null) {
                cont.resume(service to this)
              } else {
                cont.cancel(IllegalStateException("Null Shizuku binder"))
              }
            }
          }

          override fun onServiceDisconnected(name: ComponentName?) {
            // No-op; coroutine resumes on connect or times out cleanly
          }
        }
      try {
        Shizuku.bindUserService(args, connection)
      } catch (e: Exception) {
        if (cont.isActive) cont.cancel(e)
      }
      cont.invokeOnCancellation {
        try {
          Shizuku.unbindUserService(args, connection, true)
        } catch (_: Exception) {}
      }
    }

  private fun isPackageInstalled(context: Context, packageName: String): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
      } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(packageName, 0)
      }
      true
    } catch (_: Exception) {
      false
    }
  }
}
