package com.colornest.app.data.drive

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DriveAccountInfo(
    val email: String,
    val isPrimary: Boolean
)

class DriveAccountStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("drive_accounts", Context.MODE_PRIVATE)

    fun accounts(): List<DriveAccountInfo> {
        val emails = prefs.getStringSet(KEY_EMAILS, emptySet()).orEmpty().toList().sorted()
        val primary = prefs.getString(KEY_PRIMARY, null)
        return emails.map { DriveAccountInfo(it, it == primary) }
    }

    fun primaryEmail(): String? = prefs.getString(KEY_PRIMARY, null)

    fun add(email: String) {
        val updated = prefs.getStringSet(KEY_EMAILS, emptySet()).orEmpty().toMutableSet()
        updated.add(email)
        prefs.edit().putStringSet(KEY_EMAILS, updated).apply()
        if (primaryEmail().isNullOrBlank()) setPrimary(email)
    }

    fun setPrimary(email: String) {
        require(email in prefs.getStringSet(KEY_EMAILS, emptySet()).orEmpty()) {
            "That Google account is not connected."
        }
        prefs.edit().putString(KEY_PRIMARY, email).apply()
    }

    fun remove(email: String): String? {
        val updated = prefs.getStringSet(KEY_EMAILS, emptySet()).orEmpty().toMutableSet()
        updated.remove(email)
        val nextPrimary = if (primaryEmail() == email) updated.firstOrNull() else primaryEmail()
        prefs.edit().putStringSet(KEY_EMAILS, updated).putString(KEY_PRIMARY, nextPrimary).apply()
        return nextPrimary
    }

    suspend fun accessToken(email: String): String = withContext(Dispatchers.IO) {
        GoogleAuthUtil.getToken(
            appContext,
            Account(email, "com.google"),
            "oauth2:https://www.googleapis.com/auth/drive.readonly https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/userinfo.email"
        )
    }

    companion object {
        private const val KEY_EMAILS = "connected_emails"
        private const val KEY_PRIMARY = "primary_email"
    }
}
