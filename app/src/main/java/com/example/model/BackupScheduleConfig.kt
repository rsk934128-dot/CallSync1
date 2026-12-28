package com.example.model

enum class BackupFrequency(
  val intervalMinutes: Long,
  val labelBn: String,
  val shortLabelBn: String,
  val subtitleBn: String,
) {
  MANUAL(
    intervalMinutes = 0L,
    labelBn = "শুধু ম্যানুয়াল",
    shortLabelBn = "ম্যানুয়াল",
    subtitleBn = "অটোমেটিক শিডিউল বন্ধ — কেবল আপনি চাইলে সিঙ্ক হবে",
  ),
  EVERY_15_MIN(
    intervalMinutes = 15L,
    labelBn = "প্রতি ১৫ মিনিটে",
    shortLabelBn = "১৫ মিনিট",
    subtitleBn = "সবচেয়ে দ্রুত ব্যাকআপ (WorkManager ন্যূনতম)",
  ),
  EVERY_30_MIN(
    intervalMinutes = 30L,
    labelBn = "প্রতি ৩০ মিনিটে",
    shortLabelBn = "৩০ মিনিট",
    subtitleBn = "দ্রুত ব্যাকআপ ও ব্যাটারি সাশ্রয়ের সেরা ব্যালেন্স",
  ),
  HOURLY(
    intervalMinutes = 60L,
    labelBn = "প্রতি ঘণ্টায়",
    shortLabelBn = "১ ঘণ্টা",
    subtitleBn = "কম ব্যাটারি ও মোবাইল ডাটা ব্যবহার",
  ),
  EVERY_6_HOURS(
    intervalMinutes = 360L,
    labelBn = "প্রতি ৬ ঘণ্টায়",
    shortLabelBn = "৬ ঘণ্টা",
    subtitleBn = "দিনে ৪ বার স্বয়ংক্রিয় ব্যাকআপ",
  ),
  DAILY(
    intervalMinutes = 1440L,
    labelBn = "দিনে ১ বার",
    shortLabelBn = "দৈনিক",
    subtitleBn = "সর্বোচ্চ ব্যাটারি ও ডাটা সাশ্রয়",
  );

  val isAutomatic: Boolean
    get() = intervalMinutes > 0L

  companion object {
    fun safeValueOf(raw: String?): BackupFrequency =
      entries.firstOrNull { it.name == raw } ?: EVERY_15_MIN
  }
}

enum class BackupNetworkPolicy(
  val labelBn: String,
  val subtitleBn: String,
) {
  ANY_NETWORK(
    labelBn = "যেকোনো ইন্টারনেট",
    subtitleBn = "Wi-Fi অথবা মোবাইল ডাটা — উভয় ক্ষেত্রেই ব্যাকআপ হবে",
  ),
  WIFI_ONLY(
    labelBn = "শুধু Wi-Fi",
    subtitleBn = "মোবাইল ডাটা বাঁচাতে কেবল Wi-Fi সংযোগে সিঙ্ক হবে",
  );

  companion object {
    fun safeValueOf(raw: String?): BackupNetworkPolicy =
      entries.firstOrNull { it.name == raw } ?: ANY_NETWORK
  }
}

data class BackupScheduleConfig(
  val frequency: BackupFrequency = BackupFrequency.EVERY_15_MIN,
  val networkPolicy: BackupNetworkPolicy = BackupNetworkPolicy.ANY_NETWORK,
  val requireCharging: Boolean = false,
  val requireBatteryNotLow: Boolean = true,
  val lastScheduledAtEpochMs: Long = 0L,
  val lastRunAtEpochMs: Long = 0L,
  val lastRunUploadedCount: Int = 0,
  val lastRunStatusLabel: String = "",
)

data class BackupWorkStatus(
  val stateLabelBn: String = "অজানা",
  val isEnqueued: Boolean = false,
  val isRunning: Boolean = false,
  val nextRunAtEpochMs: Long = 0L,
  val runAttemptCount: Int = 0,
)
