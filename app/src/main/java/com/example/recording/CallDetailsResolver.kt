package com.example.recording

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.model.CallDirection
import kotlin.math.abs

data class ResolvedCallDetails(
  val phoneNumber: String,
  val contactName: String,
  val direction: CallDirection,
)

/**
 * Resolves exact caller phone numbers and saved contact names using ContactsContract and CallLog
 * when permissions are granted, eliminating generic labels like "ইনকামিং কল" or "ডিফল্ট কল".
 */
object CallDetailsResolver {
  private val GENERIC_LABELS =
    setOf("ইনকামিং কল", "ডিফল্ট কল", "ফোন কল", "অজানা নম্বর", "সরাসরি রেকর্ডিং", "")

  fun isGenericNumber(raw: String?): Boolean = GENERIC_LABELS.contains(raw?.trim().orEmpty())

  fun resolveContactName(context: Context, phoneNumber: String): String {
    val clean = phoneNumber.trim()
    if (isGenericNumber(clean)) return ""
    val hasContacts =
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED
    if (!hasContacts) return ""

    return try {
      val lookupUri =
        Uri.withAppendedPath(
          ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
          Uri.encode(clean),
        )
      context.contentResolver
        .query(
          lookupUri,
          arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
          null,
          null,
          null,
        )
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            cursor.getString(0).orEmpty().trim()
          } else {
            ""
          }
        }
        .orEmpty()
    } catch (_: Exception) {
      ""
    }
  }

  fun enrichFromCallLog(
    context: Context,
    currentPhone: String,
    currentContact: String,
    currentDirection: CallDirection,
    callStartEpochMs: Long,
  ): ResolvedCallDetails {
    if (currentDirection == CallDirection.MANUAL && isGenericNumber(currentPhone)) {
      return ResolvedCallDetails(currentPhone, currentContact, currentDirection)
    }

    var resolvedNumber = currentPhone.trim()
    var resolvedName = currentContact.trim()
    var resolvedDir = currentDirection

    val hasCallLog =
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
        PackageManager.PERMISSION_GRANTED

    if (hasCallLog && (isGenericNumber(resolvedNumber) || resolvedName.isBlank())) {
      try {
        val projection =
          arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
          )
        context.contentResolver
          .query(
            CallLog.Calls.CONTENT_URI,
            projection,
            null,
            null,
            "${CallLog.Calls.DATE} DESC LIMIT 5",
          )
          ?.use { cursor ->
            val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
            val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
            val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
            val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)

            while (cursor.moveToNext()) {
              val entryDate = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
              // CallLog DATE is call start time; allow generous tolerance for ring + answer offset
              if (callStartEpochMs > 0L && abs(entryDate - callStartEpochMs) > 5 * 60 * 1000L) {
                continue
              }
              val logNumber = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
              val logName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
              val logType = if (typeIdx >= 0) cursor.getInt(typeIdx) else 0

              if (logNumber.isNotBlank() && isGenericNumber(resolvedNumber)) {
                resolvedNumber = logNumber
              }
              if (logName.isNotBlank() && resolvedName.isBlank()) {
                resolvedName = logName
              }
              if (logType == CallLog.Calls.INCOMING_TYPE || logType == CallLog.Calls.MISSED_TYPE) {
                resolvedDir = CallDirection.INCOMING
              } else if (logType == CallLog.Calls.OUTGOING_TYPE) {
                resolvedDir = CallDirection.OUTGOING
              }
              if (!isGenericNumber(resolvedNumber)) break
            }
          }
      } catch (_: Exception) {}
    }

    if (resolvedName.isBlank() && !isGenericNumber(resolvedNumber)) {
      resolvedName = resolveContactName(context, resolvedNumber)
    }

    return ResolvedCallDetails(
      phoneNumber = resolvedNumber.ifBlank { currentPhone },
      contactName = resolvedName,
      direction = resolvedDir,
    )
  }
}
