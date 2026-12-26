package com.ferhat.kovantakip.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.TypeConverter
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Şifreli GPS koordinat değeri sarmalayıcısı.
 * Room, yerleşik Double tipi yerine bu özel tipi kullandığı için okuma/yazma sırasında
 * [GeoCryptoConverters] üzerinden alan bazlı AES-256-GCM şifreleme her zaman zorunlu çalışır.
 */
data class EncryptedCoord(val value: Double) {
    companion object {
        fun of(value: Double?): EncryptedCoord? = value?.let { EncryptedCoord(it) }
    }
}

/**
 * Kovan GPS koordinatları için Android Keystore destekli alan bazlı AES-256-GCM şifreleme.
 *
 * Çift katmanlı savunma (Defense-in-Depth):
 * 1. Tüm SQLite veritabanı dosyası SQLCipher AES-256 ile şifrelidir.
 * 2. Kovan enlem ve boylam alanları ayrıca Android Keystore'da tutulan ayrı bir AES-256-GCM
 *    anahtarıyla (`kovan_takip_geo_key`) her kayıt için benzersiz 12-bayt IV kullanılarak
 *    `enc:v1:<iv_hex>:<ciphertext_tag_hex>` formatında şifrelenir.
 */
object CoordinateCrypto {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val GEO_KEY_ALIAS = "kovan_takip_geo_key"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    const val PREFIX_V1 = "enc:v1:"

    /** Yalnızca yerel JVM birim testleri için test anahtarı enjeksiyonu; Android çalışmasında null'dır. */
    @Volatile
    internal var testKeyOverride: SecretKey? = null

    fun encrypt(coordinate: Double): String {
        val plaintext = String.format(Locale.US, "%.7f", coordinate).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        val overrideKey = testKeyOverride
        val iv: ByteArray
        if (overrideKey != null) {
            iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
            cipher.init(Cipher.ENCRYPT_MODE, overrideKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateGeoKey())
            iv = cipher.iv
        }
        val ciphertext = cipher.doFinal(plaintext)
        return "$PREFIX_V1${toHex(iv)}:${toHex(ciphertext)}"
    }

    fun decrypt(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        if (!raw.startsWith(PREFIX_V1)) {
            return raw.toDoubleOrNull()
        }
        return runCatching {
            val payload = raw.removePrefix(PREFIX_V1)
            val parts = payload.split(":")
            if (parts.size != 2) return null
            val iv = fromHex(parts[0])
            val ciphertext = fromHex(parts[1])
            val key = testKeyOverride ?: getOrCreateGeoKey()
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plaintext = String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            plaintext.toDoubleOrNull()
        }.getOrNull()
    }

    private fun getOrCreateGeoKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(GEO_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            GEO_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun toHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = digits[v ushr 4]
            chars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(chars)
    }

    private fun fromHex(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Geçersiz hex uzunluğu" }
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "Geçersiz hex karakteri" }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}

class GeoCryptoConverters {

    @TypeConverter
    fun fromEncryptedCoord(coord: EncryptedCoord?): String? {
        return coord?.let { CoordinateCrypto.encrypt(it.value) }
    }

    @TypeConverter
    fun toEncryptedCoord(raw: String?): EncryptedCoord? {
        return CoordinateCrypto.decrypt(raw)?.let { EncryptedCoord(it) }
    }
}
