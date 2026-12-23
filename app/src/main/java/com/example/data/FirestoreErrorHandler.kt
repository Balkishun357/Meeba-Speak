package com.example.data

import android.util.Log
import com.example.diagnostics.DiagnosticSanitizer
import com.example.diagnostics.ErrorOriginContext
import com.example.diagnostics.MeebaErrorReporter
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
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Throwable) {
        null
    }

    val sanitizedPath = DiagnosticSanitizer.sanitize(path, maxLength = 120)
    val diagnostic = MeebaErrorReporter.report(
        throwable = rootError,
        origin = ErrorOriginContext(
            component = "FirestoreRepository",
            operation = operationType.value,
            sessionPhase = sanitizedPath
        )
    )

    val providerIds = currentUser?.providerData?.map { it.providerId } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("hasAuthSession", currentUser != null)
        put("emailVerified", currentUser?.isEmailVerified ?: false)
        put("providerIds", JSONArray(providerIds))
    }

    val firestoreCode = (rootError as? FirebaseFirestoreException)?.code?.name
    val errorInfoJson = JSONObject().apply {
        put("category", diagnostic.category.name)
        put("code", diagnostic.code)
        put("correlationId", diagnostic.correlationId)
        put("firestoreCode", firestoreCode)
        put("error", diagnostic.sanitizedSummary)
        put("operationType", operationType.value)
        put("path", sanitizedPath)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    runCatching { Log.e("FirestoreError", "Firestore Error: $jsonString") }
    return jsonString
}
