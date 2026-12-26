package com.example.recording

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher

/**
 * Provides safe, Play-policy-compliant system Settings intents for Android 13–15 Restricted Settings
 * unlock (App Info -> 3-dots -> Allow restricted settings), Accessibility service highlight,
 * Battery optimization, and OEM Auto-Launch / Background Power pages (OPPO/Realme/Xiaomi/Vivo).
 */
object OemPermissionHelper {

  fun buildAppDetailsIntent(context: Context): Intent =
    Intent(
      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
      Uri.fromParts("package", context.packageName, null),
    )

  fun launchAccessibilitySettings(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
  ) {
    val componentString =
      ComponentName(context.packageName, CallSyncCallAccessibilityService::class.java.name)
        .flattenToString()
    val highlightedIntent =
      Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        putExtra(":settings:fragment_args_key", componentString)
        putExtra(
          ":settings:show_fragment_args",
          Bundle().apply { putString(":settings:fragment_args_key", componentString) },
        )
      }
    try {
      launcher.launch(highlightedIntent)
    } catch (_: Exception) {
      try {
        launcher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
      } catch (_: Exception) {
        launchAppDetailsSettings(context, launcher)
      }
    }
  }

  fun launchAppDetailsSettings(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
  ) {
    try {
      launcher.launch(buildAppDetailsIntent(context))
    } catch (_: Exception) {}
  }

  fun launchBatterySettings(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
  ) {
    val candidates =
      listOf(
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        buildAppDetailsIntent(context),
      )
    launchFirstAvailable(launcher, candidates)
  }

  fun launchAutoLaunchOrBackgroundSettings(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
  ) {
    val oemCandidates =
      listOf(
        // OPPO / Realme / OnePlus (ColorOS / OxygenOS)
        ComponentName(
          "com.oplus.safecenter",
          "com.oplus.safecenter.permission.startup.StartupAppListActivity",
        ),
        ComponentName(
          "com.coloros.safecenter",
          "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        ),
        ComponentName(
          "com.coloros.safecenter",
          "com.coloros.safecenter.startupapp.StartupAppListActivity",
        ),
        ComponentName(
          "com.oppo.safe",
          "com.oppo.safe.permission.startup.StartupAppListActivity",
        ),
        // Xiaomi / Redmi / POCO (MIUI / HyperOS)
        ComponentName(
          "com.miui.securitycenter",
          "com.miui.permcenter.autostart.AutoStartManagementActivity",
        ),
        // Vivo / iQOO
        ComponentName(
          "com.iqoo.secure",
          "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        ),
        ComponentName(
          "com.vivo.permissionmanager",
          "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        ),
        // Tecno / Infinix / itel (Transsion HiOS / XOS Phone Master)
        ComponentName(
          "com.transsion.phonemaster",
          "com.cyin.himgr.autostart.AutoStartActivity",
        ),
        ComponentName(
          "com.transsion.phonemaster",
          "com.transsion.phonemaster.autostart.AutoStartActivity",
        ),
        ComponentName(
          "com.transsion.phonemaster",
          "com.transsion.phonemaster.MainActivity",
        ),
        // Huawei / Honor
        ComponentName(
          "com.huawei.systemmanager",
          "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        ),
        // Asus
        ComponentName(
          "com.asus.mobilemanager",
          "com.asus.mobilemanager.autostart.AutoStartActivity",
        ),
      ).map { comp -> Intent().apply { component = comp } }

    val fallbackCandidates =
      oemCandidates + listOf(buildAppDetailsIntent(context))
    launchFirstAvailable(launcher, fallbackCandidates)
  }

  fun launchDeveloperOptions(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
  ) {
    val candidates =
      listOf(
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
      )
    launchFirstAvailable(launcher, candidates)
  }

  fun isOplusColorOsDevice(): Boolean {
    val mfg = Build.MANUFACTURER.orEmpty().lowercase()
    return mfg.contains("oppo") || mfg.contains("realme") || mfg.contains("oneplus")
  }

  fun isXiaomiDevice(): Boolean {
    val mfg = Build.MANUFACTURER.orEmpty().lowercase()
    return mfg.contains("xiaomi") || mfg.contains("redmi") || mfg.contains("poco")
  }

  fun isTranssionDevice(): Boolean {
    val mfg = Build.MANUFACTURER.orEmpty().lowercase()
    return mfg.contains("tecno") ||
      mfg.contains("infinix") ||
      mfg.contains("itel") ||
      mfg.contains("transsion")
  }

  fun isColorOsOrOemRestrictedDevice(): Boolean {
    val mfg = Build.MANUFACTURER.orEmpty().lowercase()
    return isOplusColorOsDevice() ||
      isXiaomiDevice() ||
      isTranssionDevice() ||
      mfg.contains("vivo")
  }

  fun deviceManufacturerLabel(): String =
    Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }.ifBlank { "Android" }

  private fun launchFirstAvailable(
    launcher: ActivityResultLauncher<Intent>,
    intents: List<Intent>,
  ) {
    for (candidate in intents) {
      try {
        launcher.launch(candidate)
        return
      } catch (_: Exception) {
        // Component missing or unexported on this device; try next fallback
      }
    }
  }
}
