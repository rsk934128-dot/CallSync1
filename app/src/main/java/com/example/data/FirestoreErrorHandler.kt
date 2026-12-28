package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write"),
}

fun handleFirestoreError(
  exception: Throwable,
  operationType: OperationType,
  path: String?,
): String {
  val causes = generateSequence(exception) { it.cause }
  val rootError =
    causes.firstOrNull { it is FirebaseFirestoreException }
      ?: causes.firstOrNull { it !is CancellationException }
      ?: exception

  val auth = FirebaseAuth.getInstance()
  val currentUser = auth.currentUser

  val providerInfoList =
    currentUser?.providerData?.map { provider ->
      JSONObject().apply {
        put("providerId", provider.providerId)
        put("email", provider.email)
      }
    } ?: emptyList()

  val authInfoJson =
    JSONObject().apply {
      put("userId", currentUser?.uid)
      put("email", currentUser?.email)
      put("emailVerified", currentUser?.isEmailVerified)
      put("tenantId", currentUser?.tenantId)
      put("providerInfo", JSONArray(providerInfoList))
    }

  val errorInfoJson =
    JSONObject().apply {
      put("error", rootError.message ?: rootError.toString())
      put("operationType", operationType.value)
      put("path", path)
      put("authInfo", authInfoJson)
    }

  val jsonString = errorInfoJson.toString()
  Log.e("FirestoreError", "Firestore Error: $jsonString")
  return jsonString
}

fun describeFirestoreErrorBn(exception: Throwable?): String {
  if (exception == null) return "টাইমআউট (ইন্টারনেট ধীর বা ব্যাকগ্রাউন্ড সীমা)"
  val causes = generateSequence(exception) { it.cause }.toList()
  val fsError = causes.firstOrNull { it is FirebaseFirestoreException } as? FirebaseFirestoreException
  val rawMsg = (fsError?.message ?: causes.firstOrNull { it !is CancellationException }?.message ?: exception.toString())
    .trim()
  val lower = rawMsg.lowercase()

  if (lower.contains("app check") || lower.contains("appcheck") || lower.contains("play integrity") || lower.contains("attestation")) {
    return "App Check / Play Integrity যাচাই ব্যর্থ — Play Store বা অফিসিয়াল বিল্ড ব্যবহার করুন"
  }

  return when (fsError?.code) {
    FirebaseFirestoreException.Code.PERMISSION_DENIED ->
      "অনুমতি নেই (PERMISSION_DENIED) — সঠিক Google অ্যাকাউন্টে লগইন আছে কিনা যাচাই করুন"
    FirebaseFirestoreException.Code.UNAUTHENTICATED ->
      "লগইন সেশন মেয়াদোত্তীর্ণ (UNAUTHENTICATED) — আবার Google সাইন-ইন করুন"
    FirebaseFirestoreException.Code.UNAVAILABLE ->
      "Firebase সার্ভারে সংযোগ পাওয়া যায়নি (UNAVAILABLE) — ইন্টারনেট বা VPN পরীক্ষা করুন"
    FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
      "Firebase টাইমআউট (DEADLINE_EXCEEDED) — নেটওয়ার্ক ধীর"
    FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
      "Firebase কোটা সীমা পূর্ণ (RESOURCE_EXHAUSTED) — কিছুক্ষণ পর চেষ্টা করুন"
    FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
      if (lower.contains("index") || lower.contains("requires an index")) {
        "কম্পোজিট ইনডেক্স প্রয়োজন (FAILED_PRECONDITION) — অটো ফলব্যাক চালু করে সেটিংস থেকে ইনডেক্স যাচাই করুন"
      } else {
        "Firebase প্রি-কন্ডিশন ব্যর্থ (FAILED_PRECONDITION): ${rawMsg.take(80)}"
      }
    FirebaseFirestoreException.Code.NOT_FOUND ->
      "Firebase ডকুমেন্ট/ডাটাবেজ পাওয়া যায়নি (NOT_FOUND)"
    FirebaseFirestoreException.Code.ALREADY_EXISTS ->
      "ডকুমেন্টটি আগেই সংরক্ষিত আছে (ALREADY_EXISTS)"
    else -> {
      when {
        lower.contains("timeout") || lower.contains("timed out") ->
          "টাইমআউট — ইন্টারনেট বা VPN ধীর"
        lower.contains("unable to resolve host") || lower.contains("network") ->
          "নেটওয়ার্ক সংযোগ পাওয়া যায়নি — ইন্টারনেট বা VPN পরীক্ষা করুন"
        lower.contains("not signed in") || lower.contains("auth") ->
          "আগে Google অ্যাকাউন্টে সাইন-ইন করুন"
        rawMsg.isNotBlank() -> rawMsg.take(120)
        else -> "অজানা Firebase ত্রুটি"
      }
    }
  }
}

