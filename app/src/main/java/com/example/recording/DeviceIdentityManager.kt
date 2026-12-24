package com.example.recording

import android.content.Context
import android.os.Build
import com.example.data.LocalPrefsStore
import java.util.UUID

object DeviceIdentityManager {
  fun getDeviceId(context: Context): String {
    val prefs = LocalPrefsStore(context.applicationContext)
    val existing = prefs.deviceId.trim()
    if (existing.isNotBlank()) return existing
    val generated = UUID.randomUUID().toString()
    prefs.deviceId = generated
    return generated
  }

  fun getDeviceModel(): String {
    val manufacturer =
      Build.MANUFACTURER.orEmpty().trim().replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
      }
    val model = Build.MODEL.orEmpty().trim()
    val raw =
      when {
        manufacturer.isBlank() && model.isBlank() -> "Android Phone"
        model.startsWith(manufacturer, ignoreCase = true) -> model
        manufacturer.isBlank() -> model
        else -> "$manufacturer $model"
      }
    return raw.take(80)
  }

  fun getDeviceName(context: Context): String {
    val prefs = LocalPrefsStore(context.applicationContext)
    val alias = prefs.deviceAlias.trim()
    return (if (alias.isNotBlank()) alias else getDeviceModel()).take(80)
  }

  fun saveDeviceAlias(context: Context, alias: String) {
    LocalPrefsStore(context.applicationContext).deviceAlias = alias.trim().take(80)
  }

  fun getOsVersionLabel(): String =
    "Android ${Build.VERSION.RELEASE ?: "?"} (API ${Build.VERSION.SDK_INT})".take(60)
}
