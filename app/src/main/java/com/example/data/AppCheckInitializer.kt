package com.example.data

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"

object AppCheckInitializer {
  @Volatile private var configured = false

  fun isFirebaseInitialized(context: Context): Boolean {
    val appCtx = context.applicationContext
    return try {
      if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
        true
      } else {
        FirebaseApp.initializeApp(appCtx) != null && FirebaseApp.getApps(appCtx).isNotEmpty()
      }
    } catch (_: Exception) {
      false
    }
  }

  fun configureAppCheck(context: Context, intent: Intent? = null) {
    val appCtx = context.applicationContext
    val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
    if (configured && debugToken.isNullOrEmpty()) return

    synchronized(this) {
      if (configured && debugToken.isNullOrEmpty()) return
      try {
        if (!isFirebaseInitialized(appCtx)) {
          Log.w(TAG, "FirebaseApp not initialized (missing google-services.json?). Skipping App Check.")
          return
        }

        if (BuildConfig.DEBUG) {
          if (!debugToken.isNullOrEmpty()) {
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            val prefs =
              appCtx.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE,
              )
            prefs.edit().putString(DEBUG_SECRET_KEY, debugToken).commit()
            Log.d(TAG, "App Check debug secret persisted synchronously.")
          }
          FirebaseAppCheck.getInstance()
            .installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
          Log.d(TAG, "DebugAppCheckProviderFactory installed for debug build.")
        } else {
          FirebaseAppCheck.getInstance()
            .installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
          Log.d(TAG, "PlayIntegrityAppCheckProviderFactory installed for release build.")
        }
        configured = true
      } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
      }
    }
  }
}
