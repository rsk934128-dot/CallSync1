package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.example.model.AudioQuality
import com.example.model.BackupFrequency
import com.example.model.BackupNetworkPolicy
import com.example.model.BackupScheduleConfig
import com.example.model.CallDirectionFilter
import com.example.model.CallRecordingFilterConfig
import com.example.model.CallRecordingFilterEvaluator
import com.example.model.ContactFilterMode
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONArray

class LocalPrefsStore(context: Context) {
  private val appCtx = context.applicationContext
  private val prefs: SharedPreferences =
    appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  var autoRecordCalls: Boolean
    get() = prefs.getBoolean(KEY_AUTO_RECORD, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_RECORD, value).apply()

  var autoSpeakerDuringCall: Boolean
    get() = prefs.getBoolean(KEY_AUTO_SPEAKER, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_SPEAKER, value).apply()

  var lastWorkingCallAudioSource: String
    get() = prefs.getString(KEY_LAST_WORKING_AUDIO_SOURCE, "") ?: ""
    set(value) = prefs.edit().putString(KEY_LAST_WORKING_AUDIO_SOURCE, value.trim()).apply()

  var minRecordingDurationSeconds: Int
    get() = prefs.getInt(KEY_MIN_RECORDING_DURATION_SEC, 0).coerceIn(0, 120)
    set(value) = prefs.edit().putInt(KEY_MIN_RECORDING_DURATION_SEC, value.coerceIn(0, 120)).apply()

  var skipSilentRecordings: Boolean
    get() = prefs.getBoolean(KEY_SKIP_SILENT_RECORDINGS, false)
    set(value) = prefs.edit().putBoolean(KEY_SKIP_SILENT_RECORDINGS, value).apply()

  var callDirectionFilter: CallDirectionFilter
    get() = CallDirectionFilter.safeValueOf(prefs.getString(KEY_CALL_DIRECTION_FILTER, CallDirectionFilter.ALL.name))
    set(value) = prefs.edit().putString(KEY_CALL_DIRECTION_FILTER, value.name).apply()

  var contactFilterMode: ContactFilterMode
    get() = ContactFilterMode.safeValueOf(prefs.getString(KEY_CONTACT_FILTER_MODE, ContactFilterMode.ALL_NUMBERS.name))
    set(value) = prefs.edit().putString(KEY_CONTACT_FILTER_MODE, value.name).apply()

  var filteredContactNumbers: List<String>
    get() =
      decodeStringList(
        prefs.getString(KEY_FILTERED_CONTACT_NUMBERS, null),
        maxLen = 24,
        maxCount = CallRecordingFilterEvaluator.MAX_FILTER_NUMBERS,
      )
    set(value) {
      val sanitized = CallRecordingFilterEvaluator.sanitizeNumberList(value)
      prefs.edit().putString(KEY_FILTERED_CONTACT_NUMBERS, encodeStringList(sanitized)).apply()
    }

  fun getCallRecordingFilterConfig(): CallRecordingFilterConfig =
    CallRecordingFilterConfig(
      directionFilter = callDirectionFilter,
      contactFilterMode = contactFilterMode,
      targetNumbers = filteredContactNumbers,
    )

  var autoPlayNextRecording: Boolean
    get() = prefs.getBoolean(KEY_AUTO_PLAY_NEXT, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_PLAY_NEXT, value).apply()

  var playbackRepeatMode: String
    get() = prefs.getString(KEY_PLAYBACK_REPEAT_MODE, "OFF") ?: "OFF"
    set(value) = prefs.edit().putString(KEY_PLAYBACK_REPEAT_MODE, value).apply()

  var cloudStorageQuotaMb: Int
    get() = prefs.getInt(KEY_CLOUD_STORAGE_QUOTA_MB, 500).coerceIn(100, 10240)
    set(value) = prefs.edit().putInt(KEY_CLOUD_STORAGE_QUOTA_MB, value.coerceIn(100, 10240)).apply()

  var backupFrequency: BackupFrequency
    get() = BackupFrequency.safeValueOf(prefs.getString(KEY_BACKUP_FREQUENCY, BackupFrequency.EVERY_15_MIN.name))
    set(value) = prefs.edit().putString(KEY_BACKUP_FREQUENCY, value.name).apply()

  var backupNetworkPolicy: BackupNetworkPolicy
    get() = BackupNetworkPolicy.safeValueOf(prefs.getString(KEY_BACKUP_NETWORK_POLICY, BackupNetworkPolicy.ANY_NETWORK.name))
    set(value) = prefs.edit().putString(KEY_BACKUP_NETWORK_POLICY, value.name).apply()

  var backupRequireCharging: Boolean
    get() = prefs.getBoolean(KEY_BACKUP_REQUIRE_CHARGING, false)
    set(value) = prefs.edit().putBoolean(KEY_BACKUP_REQUIRE_CHARGING, value).apply()

  var backupRequireBatteryNotLow: Boolean
    get() = prefs.getBoolean(KEY_BACKUP_REQUIRE_BATTERY_NOT_LOW, true)
    set(value) = prefs.edit().putBoolean(KEY_BACKUP_REQUIRE_BATTERY_NOT_LOW, value).apply()

  var backupLastScheduledAtEpochMs: Long
    get() = prefs.getLong(KEY_BACKUP_LAST_SCHEDULED_MS, 0L)
    set(value) = prefs.edit().putLong(KEY_BACKUP_LAST_SCHEDULED_MS, value).apply()

  var backupLastRunAtEpochMs: Long
    get() = prefs.getLong(KEY_BACKUP_LAST_RUN_MS, 0L)
    set(value) = prefs.edit().putLong(KEY_BACKUP_LAST_RUN_MS, value).apply()

  var backupLastRunUploadedCount: Int
    get() = prefs.getInt(KEY_BACKUP_LAST_RUN_UPLOADED, 0)
    set(value) = prefs.edit().putInt(KEY_BACKUP_LAST_RUN_UPLOADED, value).apply()

  var backupLastRunStatusLabel: String
    get() = prefs.getString(KEY_BACKUP_LAST_RUN_STATUS, "") ?: ""
    set(value) = prefs.edit().putString(KEY_BACKUP_LAST_RUN_STATUS, value).apply()

  fun getBackupScheduleConfig(): BackupScheduleConfig =
    BackupScheduleConfig(
      frequency = backupFrequency,
      networkPolicy = backupNetworkPolicy,
      requireCharging = backupRequireCharging,
      requireBatteryNotLow = backupRequireBatteryNotLow,
      lastScheduledAtEpochMs = backupLastScheduledAtEpochMs,
      lastRunAtEpochMs = backupLastRunAtEpochMs,
      lastRunUploadedCount = backupLastRunUploadedCount,
      lastRunStatusLabel = backupLastRunStatusLabel,
    )

  fun saveBackupScheduleConfig(config: BackupScheduleConfig) {
    prefs
      .edit()
      .putString(KEY_BACKUP_FREQUENCY, config.frequency.name)
      .putString(KEY_BACKUP_NETWORK_POLICY, config.networkPolicy.name)
      .putBoolean(KEY_BACKUP_REQUIRE_CHARGING, config.requireCharging)
      .putBoolean(KEY_BACKUP_REQUIRE_BATTERY_NOT_LOW, config.requireBatteryNotLow)
      .putLong(KEY_BACKUP_LAST_SCHEDULED_MS, config.lastScheduledAtEpochMs)
      .apply()
  }

  fun recordBackupWorkerRun(uploadedCount: Int, statusLabel: String) {
    prefs
      .edit()
      .putLong(KEY_BACKUP_LAST_RUN_MS, System.currentTimeMillis())
      .putInt(KEY_BACKUP_LAST_RUN_UPLOADED, uploadedCount.coerceAtLeast(0))
      .putString(KEY_BACKUP_LAST_RUN_STATUS, statusLabel.take(120))
      .apply()
  }

  var autoUploadToWebsite: Boolean
    get() = prefs.getBoolean(KEY_AUTO_UPLOAD, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_UPLOAD, value).apply()

  var webhookUrl: String
    get() = prefs.getString(KEY_WEBHOOK_URL, "") ?: ""
    set(value) = prefs.edit().putString(KEY_WEBHOOK_URL, value).apply()

  var webhookAuthToken: String
    get() = prefs.getString(KEY_WEBHOOK_TOKEN, "") ?: ""
    set(value) = prefs.edit().putString(KEY_WEBHOOK_TOKEN, value).apply()

  var audioQuality: AudioQuality
    get() = AudioQuality.safeValueOf(prefs.getString(KEY_AUDIO_QUALITY, AudioQuality.STANDARD.name))
    set(value) = prefs.edit().putString(KEY_AUDIO_QUALITY, value.name).apply()

  var pendingDialedNumber: String
    get() = prefs.getString(KEY_PENDING_NUMBER, "") ?: ""
    set(value) = prefs.edit().putString(KEY_PENDING_NUMBER, value).apply()

  var pendingDialedName: String
    get() = prefs.getString(KEY_PENDING_NAME, "") ?: ""
    set(value) = prefs.edit().putString(KEY_PENDING_NAME, value).apply()

  var pendingDialedTimestampMs: Long
    get() = prefs.getLong(KEY_PENDING_TIME, 0L)
    set(value) = prefs.edit().putLong(KEY_PENDING_TIME, value).apply()

  fun savePendingDial(number: String, contactName: String) {
    prefs
      .edit()
      .putString(KEY_PENDING_NUMBER, number.trim())
      .putString(KEY_PENDING_NAME, contactName.trim())
      .putLong(KEY_PENDING_TIME, System.currentTimeMillis())
      .apply()
  }

  fun consumeRecentDialIfFresh(maxAgeMs: Long = 120_000L): Pair<String, String>? {
    val ts = pendingDialedTimestampMs
    val num = pendingDialedNumber
    val name = pendingDialedName
    if (num.isBlank() || System.currentTimeMillis() - ts > maxAgeMs) return null
    prefs
      .edit()
      .remove(KEY_PENDING_NUMBER)
      .remove(KEY_PENDING_NAME)
      .remove(KEY_PENDING_TIME)
      .apply()
    return num to name
  }

  fun saveDefaultCallDetails(
    phoneNumber: String,
    directionName: String,
    contactName: String = "",
  ) {
    prefs
      .edit()
      .putString(KEY_SCREENED_NUMBER, phoneNumber.trim())
      .putString(KEY_SCREENED_DIRECTION, directionName)
      .putString(KEY_SCREENED_CONTACT, contactName.trim())
      .putLong(KEY_SCREENED_TIME, System.currentTimeMillis())
      .apply()
  }

  fun consumeDefaultCallDetails(maxAgeMs: Long = 180_000L): Triple<String, String, String>? {
    val ts = prefs.getLong(KEY_SCREENED_TIME, 0L)
    if (System.currentTimeMillis() - ts > maxAgeMs) return null
    val num = prefs.getString(KEY_SCREENED_NUMBER, "").orEmpty()
    val dir = prefs.getString(KEY_SCREENED_DIRECTION, "").orEmpty()
    val contact = prefs.getString(KEY_SCREENED_CONTACT, "").orEmpty()
    if (num.isBlank() && dir.isBlank()) return null
    prefs
      .edit()
      .remove(KEY_SCREENED_NUMBER)
      .remove(KEY_SCREENED_DIRECTION)
      .remove(KEY_SCREENED_CONTACT)
      .remove(KEY_SCREENED_TIME)
      .apply()
    return Triple(num, dir, contact)
  }

  var deviceId: String
    get() = prefs.getString(KEY_DEVICE_ID, "") ?: ""
    set(value) = prefs.edit().putString(KEY_DEVICE_ID, value).apply()

  var deviceAlias: String
    get() = prefs.getString(KEY_DEVICE_ALIAS, "") ?: ""
    set(value) = prefs.edit().putString(KEY_DEVICE_ALIAS, value).apply()

  var lastSignedInUserId: String
    get() = prefs.getString(KEY_LAST_USER_ID, "") ?: ""
    set(value) = prefs.edit().putString(KEY_LAST_USER_ID, value.trim()).apply()

  var appLockEnabled: Boolean
    get() = prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)
    set(value) = prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, value).apply()

  var appLockBiometricEnabled: Boolean
    get() = prefs.getBoolean(KEY_APP_LOCK_BIOMETRIC, true)
    set(value) = prefs.edit().putBoolean(KEY_APP_LOCK_BIOMETRIC, value).apply()

  var githubRepoSlug: String
    get() =
      prefs.getString(KEY_GITHUB_REPO, "")?.trim().takeUnless { it.isNullOrBlank() }
        ?: GitHubUpdateChecker.DEFAULT_REPO_SLUG
    set(value) = prefs.edit().putString(KEY_GITHUB_REPO, value.trim()).apply()

  var hasAutoPromptedPermissions: Boolean
    get() = prefs.getBoolean(KEY_AUTO_PROMPTED_PERMS, false)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_PROMPTED_PERMS, value).apply()

  var deviceCallFolderUri: String
    get() = prefs.getString(KEY_DEVICE_CALL_FOLDER_URI, "") ?: ""
    set(value) = prefs.edit().putString(KEY_DEVICE_CALL_FOLDER_URI, value).apply()

  var deviceCallFolderLabel: String
    get() = prefs.getString(KEY_DEVICE_CALL_FOLDER_LABEL, "") ?: ""
    set(value) = prefs.edit().putString(KEY_DEVICE_CALL_FOLDER_LABEL, value).apply()

  var autoImportDeviceCallFolder: Boolean
    get() = prefs.getBoolean(KEY_AUTO_IMPORT_DEVICE_FOLDER, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_IMPORT_DEVICE_FOLDER, value).apply()

  var hideDeviceCallFolderNomedia: Boolean
    get() = prefs.getBoolean(KEY_HIDE_DEVICE_FOLDER_NOMEDIA, true)
    set(value) = prefs.edit().putBoolean(KEY_HIDE_DEVICE_FOLDER_NOMEDIA, value).apply()

  var moveAndHideImportedFiles: Boolean
    get() = prefs.getBoolean(KEY_MOVE_AND_HIDE_IMPORTED, false)
    set(value) = prefs.edit().putBoolean(KEY_MOVE_AND_HIDE_IMPORTED, value).apply()

  var preferDeviceRecorderOverMic: Boolean
    get() = prefs.getBoolean(KEY_PREFER_DEVICE_RECORDER, false)
    set(value) = prefs.edit().putBoolean(KEY_PREFER_DEVICE_RECORDER, value).apply()

  var lastHandledRemoteSyncNonce: Long
    get() = prefs.getLong(KEY_LAST_REMOTE_SYNC_NONCE, 0L)
    set(value) = prefs.edit().putLong(KEY_LAST_REMOTE_SYNC_NONCE, value).apply()

  var notifyOnWebsiteSync: Boolean
    get() = prefs.getBoolean(KEY_NOTIFY_WEBSITE_SYNC, true)
    set(value) = prefs.edit().putBoolean(KEY_NOTIFY_WEBSITE_SYNC, value).apply()

  var autoDeleteUnstarredAfter30Days: Boolean
    get() = prefs.getBoolean(KEY_AUTO_DELETE_UNSTARRED_30D, true)
    set(value) = prefs.edit().putBoolean(KEY_AUTO_DELETE_UNSTARRED_30D, value).apply()

  var lastAutoCleanupEpochMs: Long
    get() = prefs.getLong(KEY_LAST_AUTO_CLEANUP_MS, 0L)
    set(value) = prefs.edit().putLong(KEY_LAST_AUTO_CLEANUP_MS, value).apply()

  var lastAutoCleanupDeletedCount: Int
    get() = prefs.getInt(KEY_LAST_AUTO_CLEANUP_DELETED_COUNT, 0)
    set(value) = prefs.edit().putInt(KEY_LAST_AUTO_CLEANUP_DELETED_COUNT, value).apply()

  var lastAutoCleanupFreedBytes: Long
    get() = prefs.getLong(KEY_LAST_AUTO_CLEANUP_FREED_BYTES, 0L)
    set(value) = prefs.edit().putLong(KEY_LAST_AUTO_CLEANUP_FREED_BYTES, value).apply()

  var lastSuccessfulSyncEpochMs: Long
    get() = prefs.getLong(KEY_LAST_SUCCESSFUL_SYNC_MS, 0L)
    set(value) = prefs.edit().putLong(KEY_LAST_SUCCESSFUL_SYNC_MS, value).apply()

  var lastAccessibilityAlertEpochMs: Long
    get() = prefs.getLong(KEY_LAST_ACCESSIBILITY_ALERT_MS, 0L)
    set(value) = prefs.edit().putLong(KEY_LAST_ACCESSIBILITY_ALERT_MS, value).apply()

  fun getStarredRecordingIds(userId: String): Set<String> {
    if (userId.isBlank()) return emptySet()
    val raw = prefs.getString("${KEY_STARRED_IDS_PREFIX}$userId", null) ?: return emptySet()
    return try {
      val arr = JSONArray(raw)
      buildSet {
        for (i in 0 until arr.length()) {
          val id = arr.optString(i, "").trim()
          if (id.isNotEmpty()) add(id)
        }
      }
    } catch (_: Exception) {
      emptySet()
    }
  }

  fun isRecordingStarred(userId: String, recordingId: String): Boolean {
    if (userId.isBlank() || recordingId.isBlank()) return false
    return getStarredRecordingIds(userId).contains(recordingId.trim())
  }

  fun toggleStarredRecording(userId: String, recordingId: String): Set<String> {
    if (userId.isBlank() || recordingId.isBlank()) return getStarredRecordingIds(userId)
    val cleanId = recordingId.trim()
    val next = LinkedHashSet(getStarredRecordingIds(userId))
    if (!next.add(cleanId)) {
      next.remove(cleanId)
    }
    val arr = JSONArray()
    next.forEach { arr.put(it) }
    prefs.edit().putString("${KEY_STARRED_IDS_PREFIX}$userId", arr.toString()).apply()
    return next
  }

  fun setStarredRecordingIds(userId: String, ids: Set<String>) {
    if (userId.isBlank()) return
    val arr = JSONArray()
    ids.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { arr.put(it) }
    prefs.edit().putString("${KEY_STARRED_IDS_PREFIX}$userId", arr.toString()).apply()
  }

  fun setRecordingStarred(userId: String, recordingId: String, starred: Boolean): Set<String> {
    if (userId.isBlank() || recordingId.isBlank()) return getStarredRecordingIds(userId)
    val cleanId = recordingId.trim()
    val next = LinkedHashSet(getStarredRecordingIds(userId))
    if (starred) next.add(cleanId) else next.remove(cleanId)
    setStarredRecordingIds(userId, next)
    return next
  }

  fun removeStarredRecording(userId: String, recordingId: String): Set<String> {
    if (userId.isBlank() || recordingId.isBlank()) return getStarredRecordingIds(userId)
    val next = LinkedHashSet(getStarredRecordingIds(userId))
    if (next.remove(recordingId.trim())) {
      setStarredRecordingIds(userId, next)
    }
    return next
  }

  fun getProtectedStarredPaths(userId: String): Set<String> {
    if (userId.isBlank()) return emptySet()
    val raw = prefs.getString("${KEY_STARRED_PATHS_PREFIX}$userId", null) ?: return emptySet()
    return try {
      val arr = JSONArray(raw)
      buildSet {
        for (i in 0 until arr.length()) {
          val path = arr.optString(i, "").trim()
          if (path.isNotEmpty()) add(path)
        }
      }
    } catch (_: Exception) {
      emptySet()
    }
  }

  fun setProtectedStarredPaths(userId: String, paths: Set<String>) {
    if (userId.isBlank()) return
    val arr = JSONArray()
    paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { arr.put(it) }
    prefs.edit().putString("${KEY_STARRED_PATHS_PREFIX}$userId", arr.toString()).apply()
  }

  fun getSavedSearches(userId: String): List<String> {
    if (userId.isBlank()) return emptyList()
    return decodeStringList(prefs.getString("${KEY_SAVED_SEARCHES_PREFIX}$userId", null), maxLen = 80, maxCount = 15)
  }

  fun setSavedSearches(userId: String, searches: List<String>) {
    if (userId.isBlank()) return
    val sanitized = sanitizeStringList(searches, maxLen = 80, maxCount = 15)
    prefs.edit().putString("${KEY_SAVED_SEARCHES_PREFIX}$userId", encodeStringList(sanitized)).apply()
  }

  fun getSavedFilterTags(userId: String): List<String> {
    if (userId.isBlank()) return emptyList()
    return decodeStringList(prefs.getString("${KEY_SAVED_TAGS_PREFIX}$userId", null), maxLen = 32, maxCount = 20)
  }

  fun setSavedFilterTags(userId: String, tags: List<String>) {
    if (userId.isBlank()) return
    val sanitized =
      sanitizeStringList(tags.map { it.trim().removePrefix("#").trim() }, maxLen = 32, maxCount = 20)
    prefs.edit().putString("${KEY_SAVED_TAGS_PREFIX}$userId", encodeStringList(sanitized)).apply()
  }

  private fun decodeStringList(rawJson: String?, maxLen: Int, maxCount: Int): List<String> {
    if (rawJson.isNullOrBlank()) return emptyList()
    return try {
      val arr = JSONArray(rawJson)
      val items = buildList {
        for (i in 0 until arr.length()) {
          val v = arr.optString(i, "")
          if (v.isNotBlank()) add(v)
        }
      }
      sanitizeStringList(items, maxLen, maxCount)
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun encodeStringList(items: List<String>): String {
    val arr = JSONArray()
    items.forEach { arr.put(it) }
    return arr.toString()
  }

  private fun sanitizeStringList(items: List<String>, maxLen: Int, maxCount: Int): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>()
    for (raw in items) {
      val clean = raw.trim().take(maxLen)
      if (clean.isNotEmpty() && seen.add(clean.lowercase())) {
        out.add(clean)
        if (out.size >= maxCount) break
      }
    }
    return out
  }

  fun hasNotifiedRecordingId(recordingId: String): Boolean {
    if (recordingId.isBlank()) return false
    return loadNotifiedRecordingSet().contains(recordingId.trim())
  }

  fun markRecordingIdNotified(recordingId: String) {
    val clean = recordingId.trim()
    if (clean.isEmpty()) return
    synchronized(notifiedLock) {
      val ordered = LinkedHashSet(loadNotifiedRecordingSet())
      if (!ordered.add(clean)) return
      val trimmed =
        if (ordered.size > MAX_NOTIFIED_RECORDINGS) {
          ordered.toList().takeLast(MAX_NOTIFIED_RECORDINGS)
        } else {
          ordered.toList()
        }
      saveNotifiedRecordingSet(trimmed)
    }
  }

  fun isDeviceFileImported(signatureKey: String): Boolean {
    return loadImportedSignatureSet().contains(signatureKey)
  }

  fun markDeviceFileImported(signatureKey: String) {
    if (signatureKey.isBlank()) return
    synchronized(signatureLock) {
      val ordered = LinkedHashSet(loadImportedSignatureSet())
      if (!ordered.add(signatureKey)) return
      val trimmed =
        if (ordered.size > MAX_IMPORTED_SIGNATURES) {
          ordered.toList().takeLast(MAX_IMPORTED_SIGNATURES)
        } else {
          ordered.toList()
        }
      saveImportedSignatureSet(trimmed)
    }
  }

  private fun loadImportedSignatureSet(): Set<String> {
    synchronized(signatureLock) {
      cachedSignatures?.let { return it }
      val legacySet = prefs.getStringSet(KEY_IMPORTED_DEVICE_FILE_KEYS, emptySet()).orEmpty()
      val sigFile = File(appCtx.filesDir, IMPORTED_SIGS_FILE)
      val fromFile =
        if (sigFile.exists()) {
          try {
            sigFile.readLines(StandardCharsets.UTF_8).filter { it.isNotBlank() }
          } catch (_: Exception) {
            emptyList()
          }
        } else {
          emptyList()
        }
      val merged = LinkedHashSet<String>(legacySet.size + fromFile.size)
      merged.addAll(legacySet)
      merged.addAll(fromFile)
      if (legacySet.isNotEmpty() && !sigFile.exists()) {
        saveImportedSignatureSet(merged.toList())
      }
      cachedSignatures = merged
      return merged
    }
  }

  private fun saveImportedSignatureSet(list: List<String>) {
    try {
      val sigFile = File(appCtx.filesDir, IMPORTED_SIGS_FILE)
      val tmpFile = File(appCtx.filesDir, "$IMPORTED_SIGS_FILE.tmp")
      tmpFile.writeText(list.joinToString("\n"), StandardCharsets.UTF_8)
      if (!tmpFile.renameTo(sigFile)) {
        sigFile.writeText(list.joinToString("\n"), StandardCharsets.UTF_8)
        tmpFile.delete()
      }
      cachedSignatures = LinkedHashSet(list)
    } catch (_: Exception) {}
  }

  private fun loadNotifiedRecordingSet(): Set<String> {
    synchronized(notifiedLock) {
      cachedNotifiedIds?.let { return it }
      val file = File(appCtx.filesDir, NOTIFIED_RECS_FILE)
      val lines =
        if (file.exists()) {
          try {
            file.readLines(StandardCharsets.UTF_8).filter { it.isNotBlank() }
          } catch (_: Exception) {
            emptyList()
          }
        } else {
          emptyList()
        }
      val set = LinkedHashSet(lines)
      cachedNotifiedIds = set
      return set
    }
  }

  private fun saveNotifiedRecordingSet(list: List<String>) {
    try {
      val file = File(appCtx.filesDir, NOTIFIED_RECS_FILE)
      val tmpFile = File(appCtx.filesDir, "$NOTIFIED_RECS_FILE.tmp")
      tmpFile.writeText(list.joinToString("\n"), StandardCharsets.UTF_8)
      if (!tmpFile.renameTo(file)) {
        file.writeText(list.joinToString("\n"), StandardCharsets.UTF_8)
        tmpFile.delete()
      }
      cachedNotifiedIds = LinkedHashSet(list)
    } catch (_: Exception) {}
  }

  fun hasAppLockPin(): Boolean =
    !prefs.getString(KEY_APP_LOCK_PIN_HASH, "").isNullOrBlank()

  fun isAppLockReady(): Boolean = appLockEnabled && hasAppLockPin()

  fun setAppLockPin(rawPin: String) {
    val cleanPin = rawPin.trim()
    require(cleanPin.length in 4..6 && cleanPin.all { it.isDigit() }) {
      "PIN must be 4 to 6 digits"
    }
    val saltBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val saltB64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
    val hashB64 = hashPin(cleanPin, saltBytes)
    prefs
      .edit()
      .putString(KEY_APP_LOCK_PIN_SALT, saltB64)
      .putString(KEY_APP_LOCK_PIN_HASH, hashB64)
      .putBoolean(KEY_APP_LOCK_ENABLED, true)
      .apply()
  }

  fun verifyAppLockPin(rawPin: String): Boolean {
    val cleanPin = rawPin.trim()
    val saltB64 = prefs.getString(KEY_APP_LOCK_PIN_SALT, null) ?: return false
    val savedHashB64 = prefs.getString(KEY_APP_LOCK_PIN_HASH, null) ?: return false
    return try {
      val saltBytes = Base64.decode(saltB64, Base64.NO_WRAP)
      val candidateHash = Base64.decode(hashPin(cleanPin, saltBytes), Base64.NO_WRAP)
      val savedHash = Base64.decode(savedHashB64, Base64.NO_WRAP)
      MessageDigest.isEqual(candidateHash, savedHash)
    } catch (_: Exception) {
      false
    }
  }

  fun disableAppLock() {
    prefs
      .edit()
      .putBoolean(KEY_APP_LOCK_ENABLED, false)
      .remove(KEY_APP_LOCK_PIN_HASH)
      .remove(KEY_APP_LOCK_PIN_SALT)
      .apply()
  }

  private fun hashPin(pin: String, salt: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(salt)
    digest.update(pin.toByteArray(StandardCharsets.UTF_8))
    return Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
  }

  companion object {
    private const val PREFS_NAME = "callsync_prefs"
    private const val KEY_AUTO_RECORD = "auto_record_calls"
    private const val KEY_AUTO_SPEAKER = "auto_speaker_during_call"
    private const val KEY_LAST_WORKING_AUDIO_SOURCE = "last_working_call_audio_source"
    private const val KEY_AUTO_UPLOAD = "auto_upload_website"
    private const val KEY_WEBHOOK_URL = "webhook_url"
    private const val KEY_WEBHOOK_TOKEN = "webhook_auth_token"
    private const val KEY_AUDIO_QUALITY = "audio_quality"
    private const val KEY_PENDING_NUMBER = "pending_dialed_number"
    private const val KEY_PENDING_NAME = "pending_dialed_name"
    private const val KEY_PENDING_TIME = "pending_dialed_time"
    private const val KEY_SCREENED_NUMBER = "screened_call_number"
    private const val KEY_SCREENED_DIRECTION = "screened_call_direction"
    private const val KEY_SCREENED_CONTACT = "screened_call_contact"
    private const val KEY_SCREENED_TIME = "screened_call_time"
    private const val KEY_DEVICE_ID = "callsync_device_id"
    private const val KEY_DEVICE_ALIAS = "callsync_device_alias"
    private const val KEY_LAST_USER_ID = "callsync_last_signed_in_uid"
    private const val KEY_APP_LOCK_ENABLED = "callsync_app_lock_enabled"
    private const val KEY_APP_LOCK_BIOMETRIC = "callsync_app_lock_biometric"
    private const val KEY_APP_LOCK_PIN_HASH = "callsync_app_lock_pin_hash"
    private const val KEY_APP_LOCK_PIN_SALT = "callsync_app_lock_pin_salt"
    private const val KEY_GITHUB_REPO = "callsync_github_repo_slug"
    private const val KEY_AUTO_PROMPTED_PERMS = "callsync_auto_prompted_perms"
    private const val KEY_DEVICE_CALL_FOLDER_URI = "callsync_device_call_folder_uri"
    private const val KEY_DEVICE_CALL_FOLDER_LABEL = "callsync_device_call_folder_label"
    private const val KEY_AUTO_IMPORT_DEVICE_FOLDER = "callsync_auto_import_device_folder"
    private const val KEY_HIDE_DEVICE_FOLDER_NOMEDIA = "callsync_hide_device_folder_nomedia"
    private const val KEY_MOVE_AND_HIDE_IMPORTED = "callsync_move_and_hide_imported"
    private const val KEY_PREFER_DEVICE_RECORDER = "callsync_prefer_device_recorder"
    private const val KEY_IMPORTED_DEVICE_FILE_KEYS = "callsync_imported_device_file_keys"
    private const val KEY_LAST_REMOTE_SYNC_NONCE = "callsync_last_remote_sync_nonce"
    private const val KEY_NOTIFY_WEBSITE_SYNC = "callsync_notify_website_sync"
    private const val KEY_AUTO_DELETE_UNSTARRED_30D = "callsync_auto_delete_unstarred_30d"
    private const val KEY_LAST_AUTO_CLEANUP_MS = "callsync_last_auto_cleanup_ms"
    private const val KEY_LAST_AUTO_CLEANUP_DELETED_COUNT = "callsync_last_auto_cleanup_deleted_count"
    private const val KEY_LAST_AUTO_CLEANUP_FREED_BYTES = "callsync_last_auto_cleanup_freed_bytes"
    private const val KEY_LAST_SUCCESSFUL_SYNC_MS = "callsync_last_successful_sync_ms"
    private const val KEY_LAST_ACCESSIBILITY_ALERT_MS = "callsync_last_accessibility_alert_ms"
    private const val KEY_MIN_RECORDING_DURATION_SEC = "callsync_min_recording_duration_sec"
    private const val KEY_SKIP_SILENT_RECORDINGS = "callsync_skip_silent_recordings"
    private const val KEY_CALL_DIRECTION_FILTER = "callsync_call_direction_filter"
    private const val KEY_CONTACT_FILTER_MODE = "callsync_contact_filter_mode"
    private const val KEY_FILTERED_CONTACT_NUMBERS = "callsync_filtered_contact_numbers"
    private const val KEY_AUTO_PLAY_NEXT = "callsync_auto_play_next"
    private const val KEY_PLAYBACK_REPEAT_MODE = "callsync_playback_repeat_mode"
    private const val KEY_CLOUD_STORAGE_QUOTA_MB = "callsync_cloud_storage_quota_mb"
    private const val KEY_BACKUP_FREQUENCY = "callsync_backup_frequency"
    private const val KEY_BACKUP_NETWORK_POLICY = "callsync_backup_network_policy"
    private const val KEY_BACKUP_REQUIRE_CHARGING = "callsync_backup_require_charging"
    private const val KEY_BACKUP_REQUIRE_BATTERY_NOT_LOW = "callsync_backup_require_battery_not_low"
    private const val KEY_BACKUP_LAST_SCHEDULED_MS = "callsync_backup_last_scheduled_ms"
    private const val KEY_BACKUP_LAST_RUN_MS = "callsync_backup_last_run_ms"
    private const val KEY_BACKUP_LAST_RUN_UPLOADED = "callsync_backup_last_run_uploaded"
    private const val KEY_BACKUP_LAST_RUN_STATUS = "callsync_backup_last_run_status"
    private const val KEY_STARRED_IDS_PREFIX = "callsync_starred_ids_"
    private const val KEY_STARRED_PATHS_PREFIX = "callsync_starred_paths_"
    private const val KEY_SAVED_SEARCHES_PREFIX = "callsync_saved_searches_"
    private const val KEY_SAVED_TAGS_PREFIX = "callsync_saved_tags_"
    private const val IMPORTED_SIGS_FILE = ".callsync_imported_sigs.txt"
    private const val NOTIFIED_RECS_FILE = ".callsync_notified_recs.txt"
    private const val MAX_IMPORTED_SIGNATURES = 5000
    private const val MAX_NOTIFIED_RECORDINGS = 1500
    private val signatureLock = Any()
    private val notifiedLock = Any()
    @Volatile private var cachedSignatures: Set<String>? = null
    @Volatile private var cachedNotifiedIds: Set<String>? = null
  }
}
