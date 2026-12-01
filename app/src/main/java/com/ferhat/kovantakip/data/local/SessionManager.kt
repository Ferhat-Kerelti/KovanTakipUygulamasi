package com.ferhat.kovantakip.data.local

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest

/**
 * Cihaz içi tek seferlik oturum ve misafir modu yöneticisi.
 * Arazide internet yokken tekrar giriş istemeden aktif user_id bilgisini korur.
 */
class SessionManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val isLoggedIn: Boolean
        get() = prefs.getBoolean(KEY_IS_LOGGED_IN, false) && !currentUserId.isNullOrBlank()

    val currentUserId: String?
        get() = prefs.getString(KEY_USER_ID, null)

    val currentEmail: String?
        get() = prefs.getString(KEY_EMAIL, null)

    val isGuest: Boolean
        get() = prefs.getBoolean(KEY_IS_GUEST, false)

    fun saveGuestSession() {
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putString(KEY_USER_ID, LOCAL_GUEST_ID)
            .putString(KEY_EMAIL, null)
            .putBoolean(KEY_IS_GUEST, true)
            .apply()
    }

    fun saveUserSession(userId: String, email: String) {
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putString(KEY_USER_ID, userId)
            .putString(KEY_EMAIL, email)
            .putBoolean(KEY_IS_GUEST, false)
            .apply()
    }

    fun saveLocalCredentials(email: String, password: String, userId: String) {
        val normalizedEmail = email.trim().lowercase()
        prefs.edit()
            .putString(CRED_PASS_PREFIX + normalizedEmail, sha256(password))
            .putString(CRED_UID_PREFIX + normalizedEmail, userId)
            .apply()
    }

    fun hasLocalAccount(email: String): Boolean {
        val normalizedEmail = email.trim().lowercase()
        return prefs.contains(CRED_UID_PREFIX + normalizedEmail)
    }

    fun verifyLocalCredentials(email: String, password: String): String? {
        val normalizedEmail = email.trim().lowercase()
        val storedHash = prefs.getString(CRED_PASS_PREFIX + normalizedEmail, null) ?: return null
        val storedUid = prefs.getString(CRED_UID_PREFIX + normalizedEmail, null) ?: return null
        return if (storedHash == sha256(password)) storedUid else null
    }

    fun logout() {
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_ID)
            .remove(KEY_EMAIL)
            .putBoolean(KEY_IS_GUEST, false)
            .apply()
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val LOCAL_GUEST_ID = "local_guest"
        private const val PREFS_NAME = "kovan_takip_session"
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EMAIL = "email"
        private const val KEY_IS_GUEST = "is_guest"
        private const val CRED_PASS_PREFIX = "local_pass_"
        private const val CRED_UID_PREFIX = "local_uid_"
    }
}
