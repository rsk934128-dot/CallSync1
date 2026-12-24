package com.example.ui.security

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

/**
 * Coordinates in-app lock state, native Android BiometricPrompt authentication (API 28+), and
 * safe suppression of background lock during intentional system intent pickers.
 */
object AppLockController {
  @Volatile private var skipNextBackgroundLockUntilMs: Long = 0L

  fun suppressNextBackgroundLock(durationMs: Long = 30_000L) {
    skipNextBackgroundLockUntilMs = System.currentTimeMillis() + durationMs
  }

  fun consumeShouldLockOnBackground(): Boolean {
    val now = System.currentTimeMillis()
    val suppressed = now <= skipNextBackgroundLockUntilMs
    skipNextBackgroundLockUntilMs = 0L
    return !suppressed
  }

  fun canUseBiometricOrDeviceCredential(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bm = context.getSystemService(BiometricManager::class.java) ?: return false
      val res =
        bm.canAuthenticate(
          BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
      return res == BiometricManager.BIOMETRIC_SUCCESS
    }
    return keyguard?.isDeviceSecure == true
  }

  fun launchBiometricPrompt(
    context: Context,
    title: String = "CallSync আনলক করুন",
    subtitle: String = "ভল্ট ও কল রেকর্ডিং খুলতে ফিঙ্গারপ্রিন্ট বা স্ক্রিন লক ব্যবহার করুন",
    onSuccess: () -> Unit,
    onFailureOrFallback: (String?) -> Unit,
  ) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
      onFailureOrFallback("এই ডিভাইসে বায়োমেট্রিক প্রম্পট সমর্থিত নয় — PIN দিন")
      return
    }

    try {
      val builder =
        BiometricPrompt.Builder(context)
          .setTitle(title)
          .setSubtitle(subtitle)

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        builder.setAllowedAuthenticators(
          BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        @Suppress("DEPRECATION")
        builder.setDeviceCredentialAllowed(true)
      } else {
        builder.setNegativeButton("PIN ব্যবহার করুন", context.mainExecutor) { _, _ ->
          onFailureOrFallback(null)
        }
      }

      val prompt = builder.build()
      val cancellationSignal = CancellationSignal()
      suppressNextBackgroundLock(20_000L)
      prompt.authenticate(
        cancellationSignal,
        context.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
            super.onAuthenticationSucceeded(result)
            onSuccess()
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
            super.onAuthenticationError(errorCode, errString)
            val canceled =
              errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
            onFailureOrFallback(if (canceled) null else errString?.toString())
          }

          override fun onAuthenticationFailed() {
            super.onAuthenticationFailed()
          }
        },
      )
    } catch (_: Exception) {
      onFailureOrFallback("বায়োমেট্রিক চালু করা যায়নি — PIN ব্যবহার করুন")
    }
  }
}
