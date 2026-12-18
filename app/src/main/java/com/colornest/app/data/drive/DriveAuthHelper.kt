package com.colornest.app.data.drive

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope

object DriveAuthHelper {
    private const val TAG = "DriveAuthHelper"
    private val DRIVE_SCOPES = listOf(
        Scope("https://www.googleapis.com/auth/drive.readonly"),
        Scope("https://www.googleapis.com/auth/drive.file"),
        Scope("https://www.googleapis.com/auth/userinfo.email")
    )

    fun authorizeDriveAccess(
        context: Context,
        launcher: ManagedActivityResultLauncher<IntentSenderRequest, ActivityResult>,
        onTokenReady: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(DRIVE_SCOPES)
            .build()

        val client = if (context is Activity) {
            Identity.getAuthorizationClient(context)
        } else {
            Identity.getAuthorizationClient(context.applicationContext)
        }

        client.authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent != null) {
                        launcher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                    } else {
                        onError("Unable to launch Google Drive consent prompt.")
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onTokenReady(token)
                    } else {
                        onError("Google Drive authorization returned an empty token.")
                    }
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Google Drive authorization failed", e)
                onError(e.localizedMessage ?: "Google Drive sign-in failed. Ensure a Google account is signed in on this device.")
            }
    }

    fun handleAuthorizationResult(
        context: Context,
        result: ActivityResult,
        onTokenReady: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (result.resultCode != Activity.RESULT_OK) {
            onError("Google Drive authorization was canceled.")
            return
        }
        try {
            val client = if (context is Activity) {
                Identity.getAuthorizationClient(context)
            } else {
                Identity.getAuthorizationClient(context.applicationContext)
            }
            val authResult = client.getAuthorizationResultFromIntent(result.data)
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                onTokenReady(token)
            } else {
                onError("No Google Drive access token received.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed extracting Google Drive token", e)
            onError(e.localizedMessage ?: "Failed to complete Google Drive authorization.")
        }
    }
}
