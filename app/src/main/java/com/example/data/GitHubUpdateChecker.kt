package com.example.data

import com.example.BuildConfig
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class GitHubReleaseInfo(
  val tagName: String,
  val releaseName: String,
  val notes: String,
  val htmlUrl: String,
  val apkAssetName: String?,
  val apkDownloadUrl: String?,
  val updateAvailable: Boolean,
)

sealed interface GitHubUpdateUiState {
  data object Idle : GitHubUpdateUiState
  data object Checking : GitHubUpdateUiState
  data class Result(val info: GitHubReleaseInfo) : GitHubUpdateUiState
  data class Error(val message: String) : GitHubUpdateUiState
}

object GitHubUpdateChecker {
  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build()
  }

  /**
   * Accepts `owner/repo` or a full URL like `https://github.com/owner/repo` and normalizes to
   * `owner/repo`, or returns null if invalid.
   */
  fun normalizeRepoSlug(rawInput: String): String? {
    val trimmed =
      rawInput
        .trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
        .removePrefix("github.com/")
        .removeSuffix(".git")
        .trim('/')
    val parts = trimmed.split('/').filter { it.isNotBlank() }
    if (parts.size < 2) return null
    val owner = parts[0]
    val repo = parts[1]
    val validPattern = Regex("^[a-zA-Z0-9._-]+$")
    if (!validPattern.matches(owner) || !validPattern.matches(repo)) return null
    return "$owner/$repo"
  }

  suspend fun checkLatestRelease(repoSlug: String): kotlin.Result<GitHubReleaseInfo> =
    withContext(Dispatchers.IO) {
      val cleanSlug =
        normalizeRepoSlug(repoSlug)
          ?: return@withContext kotlin.Result.failure(
            IllegalArgumentException("সঠিক GitHub রিপোজিটরি লিখুন (যেমন: username/callsync)")
          )

      val url = "https://api.github.com/repos/$cleanSlug/releases/latest"
      val request =
        Request.Builder()
          .url(url)
          .header("Accept", "application/vnd.github+json")
          .header("User-Agent", "CallSync-Android/${BuildConfig.VERSION_NAME}")
          .get()
          .build()

      try {
        client.newCall(request).execute().use { response ->
          if (response.code == 404) {
            return@withContext kotlin.Result.failure(
              IllegalStateException("রিপোজিটরিতে এখনো কোনো GitHub Release পাওয়া যায়নি (প্রথমে v1.0.1 ট্যাগ পুশ করুন বা প্রাইভেট হলে পাবলিক করুন)")
            )
          }
          if (!response.isSuccessful) {
            return@withContext kotlin.Result.failure(
              IllegalStateException("GitHub থেকে তথ্য আনা যায়নি (HTTP ${response.code})")
            )
          }
          val body = response.body?.string().orEmpty()
          if (body.isBlank()) {
            return@withContext kotlin.Result.failure(
              IllegalStateException("GitHub থেকে খালি উত্তর পাওয়া গেছে")
            )
          }

          val json = JSONObject(body)
          val tagName = json.optString("tag_name").trim()
          val releaseName = json.optString("name").ifBlank { tagName }
          val notes = json.optString("body").trim()
          val htmlUrl =
            json.optString("html_url").ifBlank { "https://github.com/$cleanSlug/releases" }

          var apkName: String? = null
          var apkUrl: String? = null
          val assets = json.optJSONArray("assets")
          if (assets != null) {
            for (i in 0 until assets.length()) {
              val asset = assets.optJSONObject(i) ?: continue
              val name = asset.optString("name")
              val dl = asset.optString("browser_download_url")
              if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                // Prefer release-signed APK if both exist
                if (apkName == null || name.contains("release", ignoreCase = true)) {
                  apkName = name
                  apkUrl = dl
                }
              }
            }
          }

          val isNewer = compareVersions(tagName, BuildConfig.VERSION_NAME) > 0
          kotlin.Result.success(
            GitHubReleaseInfo(
              tagName = tagName,
              releaseName = releaseName,
              notes = notes,
              htmlUrl = htmlUrl,
              apkAssetName = apkName,
              apkDownloadUrl = apkUrl,
              updateAvailable = isNewer,
            )
          )
        }
      } catch (e: Exception) {
        kotlin.Result.failure(
          IllegalStateException("ইন্টারনেট বা GitHub সংযোগে সমস্যা: ${e.localizedMessage ?: "পুনরায় চেষ্টা করুন"}")
        )
      }
    }

  internal fun compareVersions(remoteTag: String, currentVersion: String): Int {
    val remoteParts = parseNumericParts(remoteTag)
    val currentParts = parseNumericParts(currentVersion)
    val maxLen = maxOf(remoteParts.size, currentParts.size)
    for (i in 0 until maxLen) {
      val r = remoteParts.getOrElse(i) { 0 }
      val c = currentParts.getOrElse(i) { 0 }
      if (r != c) return r.compareTo(c)
    }
    return 0
  }

  private fun parseNumericParts(version: String): List<Int> =
    version
      .trim()
      .removePrefix("v")
      .removePrefix("V")
      .substringBefore("-")
      .split('.')
      .map { token -> token.filter { it.isDigit() }.toIntOrNull() ?: 0 }
}
