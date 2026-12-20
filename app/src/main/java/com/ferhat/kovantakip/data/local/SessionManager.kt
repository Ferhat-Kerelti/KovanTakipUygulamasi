package com.ferhat.kovantakip.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import java.security.MessageDigest

/**
 * Cihaz içi tek seferlik oturum, misafir modu ve kullanıcı arılık tercihleri yöneticisi.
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

    // Kullanıcı arılık ayarları (Profil ekranından yönetilir)
    var bakimAraligiGun: Int
        get() = prefs.getInt(KEY_BAKIM_ARALIGI_GUN, 14)
        set(value) = prefs.edit().putInt(KEY_BAKIM_ARALIGI_GUN, value.coerceIn(1, 90)).apply()

    var varsayilanMaksCerceve: Int
        get() {
            val raw = prefs.getInt(KEY_VARSAYILAN_MAKS_CERCEVE, 10)
            val rounded = ((raw.coerceAtLeast(10) + 5) / 10) * 10
            return rounded.coerceAtLeast(10)
        }
        set(value) {
            val step10 = ((value.coerceAtLeast(10) + 5) / 10) * 10
            prefs.edit().putInt(KEY_VARSAYILAN_MAKS_CERCEVE, step10).apply()
        }

    var otomatikYedeklemeAcik: Boolean
        get() = prefs.getBoolean(KEY_OTOMATIK_YEDEKLEME, true)
        set(value) = prefs.edit().putBoolean(KEY_OTOMATIK_YEDEKLEME, value).apply()

    var koyuTemaAcik: Boolean
        get() = prefs.getBoolean(KEY_KOYU_TEMA, false)
        set(value) = prefs.edit().putBoolean(KEY_KOYU_TEMA, value).apply()

    var havaDurumuOnerisiAcik: Boolean
        get() = prefs.getBoolean(KEY_HAVA_DURUMU_ONERISI, true)
        set(value) = prefs.edit().putBoolean(KEY_HAVA_DURUMU_ONERISI, value).apply()

    var seciliBolgeKodu: String
        get() = prefs.getString(KEY_SECILI_BOLGE, "AUTO") ?: "AUTO"
        set(value) = prefs.edit().putString(KEY_SECILI_BOLGE, value).apply()

    fun applySavedTheme() {
        val mode = if (koyuTemaAcik) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    fun getProfilePhotoPath(userId: String): String? =
        prefs.getString(PROFILE_PHOTO_PREFIX + userId, null)

    fun setProfilePhotoPath(userId: String, path: String?) {
        val editor = prefs.edit()
        if (path.isNullOrBlank()) {
            editor.remove(PROFILE_PHOTO_PREFIX + userId)
        } else {
            editor.putString(PROFILE_PHOTO_PREFIX + userId, path)
        }
        editor.apply()
    }

    fun getDisplayName(userId: String): String? =
        prefs.getString(DISPLAY_NAME_PREFIX + userId, null)

    fun setDisplayName(userId: String, name: String?) {
        val clean = name?.trim()
        val editor = prefs.edit()
        if (clean.isNullOrBlank()) {
            editor.remove(DISPLAY_NAME_PREFIX + userId)
        } else {
            editor.putString(DISPLAY_NAME_PREFIX + userId, clean)
        }
        editor.apply()
    }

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
        private const val KEY_BAKIM_ARALIGI_GUN = "pref_bakim_araligi_gun"
        private const val KEY_VARSAYILAN_MAKS_CERCEVE = "pref_varsayilan_maks_cerceve"
        private const val KEY_OTOMATIK_YEDEKLEME = "pref_otomatik_yedekleme"
        private const val KEY_KOYU_TEMA = "pref_koyu_tema"
        private const val KEY_HAVA_DURUMU_ONERISI = "pref_hava_durumu_onerisi"
        private const val KEY_SECILI_BOLGE = "pref_secili_bolge"
        private const val PROFILE_PHOTO_PREFIX = "profile_photo_"
        private const val DISPLAY_NAME_PREFIX = "display_name_"
        private const val CRED_PASS_PREFIX = "local_pass_"
        private const val CRED_UID_PREFIX = "local_uid_"
    }
}
