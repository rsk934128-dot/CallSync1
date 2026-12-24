package com.example.recording

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection

class PhoneStateReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return

    try {
      val stateStr = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
      @Suppress("DEPRECATION")
      val legacyIncomingNumber =
        intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER).orEmpty().trim()

      when (stateStr) {
        TelephonyManager.EXTRA_STATE_RINGING -> {
          CallMonitorService.start(context)
          if (legacyIncomingNumber.isNotBlank()) {
            val resolvedName = CallDetailsResolver.resolveContactName(context, legacyIncomingNumber)
            LocalPrefsStore(context).saveDefaultCallDetails(
              phoneNumber = legacyIncomingNumber,
              directionName = CallDirection.INCOMING.name,
              contactName = resolvedName,
            )
            CallStateCoordinator.onRinging(legacyIncomingNumber, resolvedName)
          } else {
            CallStateCoordinator.onRinging()
          }
        }
        TelephonyManager.EXTRA_STATE_OFFHOOK -> {
          CallMonitorService.start(context)
          CallStateCoordinator.onOffhook(context, "PhoneStateReceiver")
        }
        TelephonyManager.EXTRA_STATE_IDLE -> {
          CallStateCoordinator.onIdle(context, "PhoneStateReceiver")
        }
      }
    } catch (e: Exception) {
      Log.w("PhoneStateReceiver", "Error handling PHONE_STATE: ${e.message}")
    }
  }
}
