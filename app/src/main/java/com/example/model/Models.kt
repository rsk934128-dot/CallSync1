package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class CallDirection(val labelBn: String) {
  OUTGOING("আউটগোয়িং কল"),
  INCOMING("ইনকামিং কল"),
  MANUAL("ম্যানুয়াল রেকর্ড");

  companion object {
    fun safeValueOf(raw: String?): CallDirection =
      entries.firstOrNull { it.name == raw } ?: MANUAL
  }
}

enum class UploadStatus(val labelBn: String) {
  PENDING("অপেক্ষমাণ"),
  UPLOADING("পাঠানো হচ্ছে"),
  UPLOADED("ওয়েবসাইটে পাঠানো হয়েছে"),
  FAILED("ব্যর্থ হয়েছে");

  companion object {
    fun safeValueOf(raw: String?): UploadStatus =
      entries.firstOrNull { it.name == raw } ?: PENDING
  }
}

enum class AudioQuality(val labelBn: String, val bitRate: Int, val sampleRate: Int) {
  STANDARD("কম ডেটা / কল (24 kbps)", 24_000, 16_000),
  HIGH("স্পষ্ট ভয়েস (48 kbps)", 48_000, 22_050);

  companion object {
    fun safeValueOf(raw: String?): AudioQuality =
      entries.firstOrNull { it.name == raw } ?: STANDARD
  }
}

enum class DevicePlatform(val labelBn: String) {
  ANDROID("অ্যান্ড্রয়েড"),
  WEB("ওয়েব ভল্ট");

  companion object {
    fun safeValueOf(raw: String?): DevicePlatform =
      entries.firstOrNull { it.name == raw } ?: ANDROID
  }
}

@Keep
@IgnoreExtraProperties
data class UserConfig(
  @DocumentId val id: String = "",
  val userId: String = "",
  val email: String = "",
  val displayName: String = "",
  val webhookUrl: String = "",
  val webhookAuthToken: String = "",
  val autoRecordCalls: Boolean = true,
  val autoUploadToWebsite: Boolean = true,
  val audioQuality: String = AudioQuality.HIGH.name,
  val remoteSyncNonce: Long = 0L,
  val remoteSyncFolderLabel: String = "",
  val remoteSyncStatus: String = "",
  val savedSearches: List<String> = emptyList(),
  val savedTags: List<String> = emptyList(),
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CallRecording(
  @DocumentId val id: String = "",
  val userId: String = "",
  val phoneNumber: String = "",
  val contactName: String = "",
  val callDirection: String = CallDirection.MANUAL.name,
  val durationSeconds: Long = 0L,
  val fileSizeBytes: Long = 0L,
  val localFilePath: String = "",
  val fileName: String = "",
  val notes: String = "",
  val tags: List<String> = emptyList(),
  val uploadStatus: String = UploadStatus.PENDING.name,
  val webhookEndpoint: String = "",
  val httpResponseCode: Long = 0L,
  val serverResponse: String = "",
  val uploadedAtEpochMs: Long = 0L,
  val audioUrl: String = "",
  val audioChunkCount: Long = 0L,
  val audioMimeType: String = "audio/mp4",
  val deviceId: String = "",
  val deviceName: String = "",
  @get:PropertyName("starred") @PropertyName("starred") val starred: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

fun CallRecording.hasCloudAudio(): Boolean =
  audioChunkCount > 0L || audioUrl.isNotBlank()

fun CallRecording.isWebhookFailureOnly(): Boolean {
  if (UploadStatus.safeValueOf(uploadStatus) != UploadStatus.FAILED) return false
  if (hasCloudAudio()) return true
  if (httpResponseCode > 0L && httpResponseCode !in 200L..299L) return true
  val resp = serverResponse.lowercase()
  return resp.contains("ওয়েবহুক") ||
    resp.contains("ওয়েবহুক") ||
    resp.contains("ওয়েবসাইট") ||
    resp.contains("ওয়েবসাইট") ||
    resp.contains("webhook") ||
    resp.contains("http 4") ||
    resp.contains("http 5")
}

fun CallRecording.isFirestoreSyncFailed(): Boolean {
  if (hasCloudAudio()) return false
  if (UploadStatus.safeValueOf(uploadStatus) != UploadStatus.FAILED) return false
  return !isWebhookFailureOnly()
}

fun CallRecording.isCloudStorageUploaded(): Boolean =
  UploadStatus.safeValueOf(uploadStatus) == UploadStatus.UPLOADED || hasCloudAudio()

fun CallRecording.effectiveDisplayStatus(isUploading: Boolean = false): UploadStatus {
  if (isUploading) return UploadStatus.UPLOADING
  val raw = UploadStatus.safeValueOf(uploadStatus)
  return if (raw == UploadStatus.PENDING && hasCloudAudio()) UploadStatus.UPLOADED else raw
}

@Keep
@IgnoreExtraProperties
data class RegisteredDevice(
  @DocumentId val id: String = "",
  val userId: String = "",
  val deviceId: String = "",
  val deviceName: String = "",
  val deviceModel: String = "",
  val osVersion: String = "",
  val platform: String = DevicePlatform.ANDROID.name,
  val autoRecordEnabled: Boolean = true,
  val active: Boolean = true,
  val folderLabel: String = "",
  val remoteSyncNonce: Long = 0L,
  val remoteSyncStatus: String = "",
  val pendingBackupCount: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val lastSeenAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WebhookLog(
  @DocumentId val id: String = "",
  val userId: String = "",
  val recordingId: String = "",
  val fileName: String = "",
  val targetUrl: String = "",
  val httpStatus: Long = 0L,
  val success: Boolean = false,
  val responseMessage: String = "",
  val durationMs: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SyncBatchNotification(
  @DocumentId val id: String = "",
  val userId: String = "",
  val batchId: String = "",
  val sourceDeviceId: String = "",
  val sourceDeviceName: String = "",
  val recordingIds: List<String> = emptyList(),
  val recordingCount: Long = 0L,
  val totalDurationSeconds: Long = 0L,
  val latestCallerLabel: String = "",
  val viaWebhook: Boolean = false,
  val targetDeviceCount: Long = 0L,
  @get:PropertyName("isTest") @PropertyName("isTest") val isTest: Boolean = false,
  @ServerTimestamp val createdAt: Timestamp? = null,
)
