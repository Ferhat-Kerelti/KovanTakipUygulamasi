package com.ferhat.kovantakip.data.local

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.appcompat.app.AppCompatDelegate
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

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

    // 1 = Standart, 4 = Hibrit Uydu, 3 = Arazi (GoogleMap.MAP_TYPE_*)
    var haritaTuru: Int
        get() = prefs.getInt(KEY_HARITA_TURU, 1)
        set(value) = prefs.edit().putInt(KEY_HARITA_TURU, value).apply()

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
            .putString(CRED_PASS_PREFIX + normalizedEmail, hashPasswordPbkdf2(password))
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

        val matched = if (storedHash.startsWith(PBKDF2_PREFIX)) {
            verifyPbkdf2(password, storedHash)
        } else {
            // Eski sürümlerde kaydedilmiş SHA-256 özetleri için geriye dönük uyumluluk
            val legacyOk = MessageDigest.isEqual(
                storedHash.toByteArray(Charsets.UTF_8),
                sha256Legacy(password).toByteArray(Charsets.UTF_8)
            )
            if (legacyOk) {
                // Başarılı girişte otomatik olarak PBKDF2 + Salt formatına yükselt
                prefs.edit()
                    .putString(CRED_PASS_PREFIX + normalizedEmail, hashPasswordPbkdf2(password))
                    .apply()
            }
            legacyOk
        }
        return if (matched) storedUid else null
    }

    fun clearUserData(userId: String, email: String?) {
        val editor = prefs.edit()
            .remove(PROFILE_PHOTO_PREFIX + userId)
            .remove(DISPLAY_NAME_PREFIX + userId)
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_ID)
            .remove(KEY_EMAIL)
            .putBoolean(KEY_IS_GUEST, false)
        if (!email.isNullOrBlank()) {
            val normalized = email.trim().lowercase()
            editor.remove(CRED_PASS_PREFIX + normalized)
            editor.remove(CRED_UID_PREFIX + normalized)
        }
        editor.apply()
    }

    fun logout() {
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_ID)
            .remove(KEY_EMAIL)
            .putBoolean(KEY_IS_GUEST, false)
            .apply()
    }

    private fun hashPasswordPbkdf2(password: String): String {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec)
            .encoded
        spec.clearPassword()
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(derived, Base64.NO_WRAP)
        return "$PBKDF2_PREFIX$saltB64$$hashB64"
    }

    private fun verifyPbkdf2(password: String, stored: String): Boolean {
        return runCatching {
            val parts = stored.removePrefix(PBKDF2_PREFIX).split("$")
            if (parts.size != 2) return false
            val salt = Base64.decode(parts[0], Base64.NO_WRAP)
            val expected = Base64.decode(parts[1], Base64.NO_WRAP)
            val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, expected.size * 8)
            val actual = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
            spec.clearPassword()
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)
    }

    private fun sha256Legacy(input: String): String {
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
        private const val KEY_HARITA_TURU = "pref_harita_turu"
        private const val PROFILE_PHOTO_PREFIX = "profile_photo_"
        private const val DISPLAY_NAME_PREFIX = "display_name_"
        private const val CRED_PASS_PREFIX = "local_pass_"
        private const val CRED_UID_PREFIX = "local_uid_"
        private const val PBKDF2_PREFIX = "pbkdf2$"
        private const val PBKDF2_ITERATIONS = 120_000
        private const val PBKDF2_KEY_BITS = 256
    }
}
