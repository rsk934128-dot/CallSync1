package com.example.recording

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import com.example.data.LocalPrefsStore
import com.example.model.CallDirection

/**
 * Receives incoming and outgoing call metadata (including phone number, contact name, and
 * direction) whenever calls are made or received in the device's default Calling app.
 */
class CallSyncScreeningService : CallScreeningService() {
  override fun onScreenCall(callDetails: Call.Details) {
    try {
      val rawHandle = callDetails.handle?.schemeSpecificPart?.trim().orEmpty()
      val direction =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          if (callDetails.callDirection == Call.Details.DIRECTION_OUTGOING) {
            CallDirection.OUTGOING
          } else {
            CallDirection.INCOMING
          }
        } else {
          CallDirection.INCOMING
        }

      val contactName = CallDetailsResolver.resolveContactName(this, rawHandle)
      LocalPrefsStore(this).saveDefaultCallDetails(rawHandle, direction.name, contactName)
      if (direction == CallDirection.INCOMING) {
        CallStateCoordinator.onRinging(rawHandle, contactName)
      }
    } catch (e: Exception) {
      Log.w("CallSyncScreening", "Error inspecting screened call: ${e.message}")
    } finally {
      try {
        respondToCall(callDetails, CallResponse.Builder().build())
      } catch (_: Exception) {}
    }
  }
}
