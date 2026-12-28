package com.example.model

/**
 * Controls which call directions are captured automatically (MANUAL voice memos are always allowed).
 */
enum class CallDirectionFilter(val labelBn: String) {
  ALL("সব কল"),
  INCOMING_ONLY("শুধু ইনকামিং"),
  OUTGOING_ONLY("শুধু আউটগোয়িং");

  companion object {
    fun safeValueOf(raw: String?): CallDirectionFilter =
      entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ALL
  }
}

/**
 * Controls whether auto-recording applies to all numbers, an allowlist, or an exclusion list.
 */
enum class ContactFilterMode(val labelBn: String, val helperBn: String) {
  ALL_NUMBERS("সব নম্বর", "যেকোনো নম্বরের কল রেকর্ড হবে"),
  ONLY_LISTED("শুধু নির্দিষ্ট নম্বর", "নিচের তালিকার নম্বরগুলো ছাড়া অন্য কল বাদ যাবে"),
  EXCLUDE_LISTED("নির্দিষ্ট নম্বর বাদে", "নিচের তালিকার নম্বরগুলোর কল রেকর্ড হবে না");

  companion object {
    fun safeValueOf(raw: String?): ContactFilterMode =
      entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ALL_NUMBERS
  }
}

data class CallRecordingFilterConfig(
  val directionFilter: CallDirectionFilter = CallDirectionFilter.ALL,
  val contactFilterMode: ContactFilterMode = ContactFilterMode.ALL_NUMBERS,
  val targetNumbers: List<String> = emptyList(),
) {
  val hasActiveFilter: Boolean
    get() =
      directionFilter != CallDirectionFilter.ALL ||
        contactFilterMode != ContactFilterMode.ALL_NUMBERS

  fun summaryBadgeBn(): String =
    when {
      !hasActiveFilter -> "ফিল্টার বন্ধ"
      directionFilter != CallDirectionFilter.ALL && contactFilterMode == ContactFilterMode.ALL_NUMBERS ->
        directionFilter.labelBn
      directionFilter == CallDirectionFilter.ALL && contactFilterMode == ContactFilterMode.ONLY_LISTED ->
        "নির্দিষ্ট (${targetNumbers.size})"
      directionFilter == CallDirectionFilter.ALL && contactFilterMode == ContactFilterMode.EXCLUDE_LISTED ->
        "বাদে (${targetNumbers.size})"
      else -> "${directionFilter.labelBn} • ${targetNumbers.size} নম্বর"
    }
}

data class CallFilterDecision(
  val allowed: Boolean,
  val reasonBn: String = "",
)

/**
 * Evaluates call-direction and normalized phone-number rules before recording or importing calls,
 * preventing unnecessary local files, upload queue entries, and Firestore database writes.
 */
object CallRecordingFilterEvaluator {
  const val MAX_FILTER_NUMBERS = 50

  fun normalizeDigits(raw: String): String = raw.filter { it.isDigit() }

  fun sanitizeNumberEntry(raw: String): String? {
    val trimmed = raw.trim().replace(Regex("[^0-9+\\-\\s()]"), "").take(24).trim()
    val digits = normalizeDigits(trimmed)
    return if (digits.length >= 3) trimmed else null
  }

  fun sanitizeNumberList(rawList: List<String>): List<String> {
    val seenKeys = HashSet<String>()
    val out = ArrayList<String>()
    for (entry in rawList) {
      val clean = sanitizeNumberEntry(entry) ?: continue
      val digits = normalizeDigits(clean)
      val dedupeKey = if (digits.length >= 10) digits.takeLast(10) else digits
      if (seenKeys.add(dedupeKey)) {
        out.add(clean)
        if (out.size >= MAX_FILTER_NUMBERS) break
      }
    }
    return out
  }

  /**
   * Matches normalized phone numbers across local/international formatting variants
   * (e.g. `+8801712345678` matches `01712-345678` and `01712345678`).
   */
  fun matchesNumber(candidateRaw: String, patternRaw: String): Boolean {
    val a = normalizeDigits(candidateRaw)
    val b = normalizeDigits(patternRaw)
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    if (a.length >= 7 && b.length >= 7) {
      val tailLen = minOf(10, a.length, b.length)
      return a.takeLast(tailLen) == b.takeLast(tailLen)
    }
    return false
  }

  fun shouldRecordCall(
    config: CallRecordingFilterConfig,
    direction: CallDirection,
    phoneNumber: String,
    contactName: String = "",
  ): CallFilterDecision {
    // Manual voice memos are always initiated explicitly by the user.
    if (direction == CallDirection.MANUAL) {
      return CallFilterDecision(allowed = true)
    }

    when (config.directionFilter) {
      CallDirectionFilter.INCOMING_ONLY ->
        if (direction != CallDirection.INCOMING) {
          return CallFilterDecision(
            allowed = false,
            reasonBn = "কল ফিল্টার: আউটগোয়িং কল স্কিপ করা হয়েছে (শুধু ইনকামিং চালু)",
          )
        }
      CallDirectionFilter.OUTGOING_ONLY ->
        if (direction != CallDirection.OUTGOING) {
          return CallFilterDecision(
            allowed = false,
            reasonBn = "কল ফিল্টার: ইনকামিং কল স্কিপ করা হয়েছে (শুধু আউটগোয়িং চালু)",
          )
        }
      CallDirectionFilter.ALL -> Unit
    }

    val cleanTargets = sanitizeNumberList(config.targetNumbers)
    val displayCaller = contactName.ifBlank { phoneNumber.ifBlank { "অজানা নম্বর" } }

    return when (config.contactFilterMode) {
      ContactFilterMode.ALL_NUMBERS -> CallFilterDecision(allowed = true)
      ContactFilterMode.ONLY_LISTED -> {
        if (cleanTargets.isEmpty()) {
          CallFilterDecision(
            allowed = false,
            reasonBn = "কল ফিল্টার: নির্দিষ্ট নম্বর তালিকায় কোনো নম্বর নেই — কলটি স্কিপ করা হলো",
          )
        } else {
          val matched = cleanTargets.any { pattern -> matchesNumber(phoneNumber, pattern) }
          if (matched) {
            CallFilterDecision(allowed = true)
          } else {
            CallFilterDecision(
              allowed = false,
              reasonBn = "কল ফিল্টার: $displayCaller নির্দিষ্ট তালিকায় নেই — স্কিপ করা হলো",
            )
          }
        }
      }
      ContactFilterMode.EXCLUDE_LISTED -> {
        val excluded = cleanTargets.any { pattern -> matchesNumber(phoneNumber, pattern) }
        if (excluded) {
          CallFilterDecision(
            allowed = false,
            reasonBn = "কল ফিল্টার: $displayCaller বাদ দেওয়ার তালিকায় আছে — স্কিপ করা হলো",
          )
        } else {
          CallFilterDecision(allowed = true)
        }
      }
    }
  }
}
