package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.diagnostics.AppCheckStatusHolder
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
import com.example.diagnostics.TypedAppCheckException
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

fun configureAppCheck(context: Context, intent: Intent?) {
    val origin = ErrorOriginContext(
        component = "AppCheckInit",
        operation = "configureAppCheck",
        sessionPhase = if (BuildConfig.DEBUG) "DEBUG" else "RELEASE"
    )
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures the debug secret is persisted before provider init.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            AppCheckStatusHolder.markSuccess("Debug App Check provider active")
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    AppCheckStatusHolder.markSuccess("reCAPTCHA App Check provider active")
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                    val diag = MeebaErrorReporter.report(
                        TypedAppCheckException(
                            errorCode = "RECAPTCHA_SITE_KEY_BLANK",
                            message = "recaptcha_site_key resource string is blank."
                        ),
                        origin
                    )
                    AppCheckStatusHolder.markFailure(diag)
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                val diag = MeebaErrorReporter.report(
                    TypedAppCheckException(
                        errorCode = "RECAPTCHA_SITE_KEY_MISSING",
                        message = "recaptcha_site_key string resource not found in package."
                    ),
                    origin
                )
                AppCheckStatusHolder.markFailure(diag)
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
        val diag = MeebaErrorReporter.report(
            TypedAppCheckException(
                errorCode = "APP_CHECK_INIT_FAILED",
                message = e.message ?: "App Check initialization failed",
                cause = e
            ),
            origin
        )
        AppCheckStatusHolder.markFailure(diag)
    }
}
