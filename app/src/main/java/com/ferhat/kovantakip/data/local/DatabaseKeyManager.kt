package com.ferhat.kovantakip.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Room / SQLCipher yerel veritabanı şifreleme anahtarı yöneticisi.
 *
 * - 256-bit rastgele veritabanı parolası (SecureRandom) üretir.
 * - Parolayı Android Keystore içinde saklanan donanım destekli AES-256-GCM ana anahtarı
 *   (`kovan_takip_db_master_key`) ile şifreleyerek özel SharedPreferences alanında tutar.
 * - Ham şifreleme anahtarı hiçbir zaman düz metin olarak diske yazılmaz.
 * - Eski sürümlerden (v1.5 ve öncesi) yükselten kullanıcıların mevcut şifresiz SQLite
 *   veritabanını veri kaybı olmadan otomatik olarak SQLCipher AES-256 formatına geçirir.
 */
object DatabaseKeyManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "kovan_takip_db_master_key"
    private const val PREFS_NAME = "kovan_takip_keystore_vault"
    private const val KEY_WRAPPED_DB_SECRET = "wrapped_db_passphrase_v1"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private val SQLITE_PLAINTEXT_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    @Synchronized
    fun getDatabasePassphrase(context: Context): ByteArray {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val wrapped = prefs.getString(KEY_WRAPPED_DB_SECRET, null)
        if (!wrapped.isNullOrBlank()) {
            val decrypted = runCatching { unwrapSecret(wrapped) }.getOrNull()
            if (decrypted != null && decrypted.isNotEmpty()) {
                return decrypted
            }
        }

        // 256-bit (32 bayt) rastgele entropi -> 64 karakter güvenli ASCII hex parola
        val randomBytes = ByteArray(32)
        SecureRandom().nextBytes(randomBytes)
        val hexPassphrase = randomBytes.joinToString("") { "%02x".format(it) }
        randomBytes.fill(0)

        val passphraseBytes = hexPassphrase.toByteArray(Charsets.UTF_8)
        val newWrapped = wrapSecret(passphraseBytes)
        prefs.edit().putString(KEY_WRAPPED_DB_SECRET, newWrapped).commit()
        return passphraseBytes
    }

    /**
     * Mevcut veritabanı dosyası şifresiz SQLite (v1.5 öncesi) ise SQLCipher'ın
     * `sqlcipher_export` mekanizmasıyla tüm tabloları, indeksleri ve `user_version`
     * bilgisini koruyarak şifreli SQLCipher veritabanına dönüştürür.
     */
    @Synchronized
    fun migratePlaintextDatabaseIfNeeded(
        context: Context,
        dbName: String,
        passphrase: ByteArray
    ) {
        val dbFile = context.applicationContext.getDatabasePath(dbName)
        if (!dbFile.exists() || dbFile.length() < SQLITE_PLAINTEXT_HEADER.size) return
        if (!isPlaintextSqlite(dbFile)) return

        val tempEncrypted = File(dbFile.parentFile, "$dbName.enc.tmp")
        if (tempEncrypted.exists()) {
            tempEncrypted.delete()
        }
        tempEncrypted.parentFile?.mkdirs()
        tempEncrypted.createNewFile()

        val keyHex = String(passphrase, Charsets.UTF_8)
        var plainDb: SQLiteDatabase? = null
        try {
            plainDb = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                ByteArray(0),
                null,
                SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY,
                null
            )

            // Mevcut Room şema sürümünü oku (sqlcipher_export user_version'ı kopyalamaz)
            val oldVersion = plainDb.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }

            // WAL modundaki bekleyen sayfaları ana dosyaya boşalt
            runCatching {
                plainDb.rawQuery("PRAGMA wal_checkpoint(FULL);", null).use { it.moveToFirst() }
            }

            // Parametreli ATTACH: parolanın hata loglarına yansımasını önler
            plainDb.execSQL(
                "ATTACH DATABASE ? AS encrypted KEY ?;",
                arrayOf<Any>(tempEncrypted.absolutePath, keyHex)
            )
            plainDb.rawQuery("SELECT sqlcipher_export('encrypted');", null).use { it.moveToFirst() }
            if (oldVersion > 0) {
                plainDb.rawExecSQL("PRAGMA encrypted.user_version = $oldVersion;")
            }
            plainDb.rawExecSQL("DETACH DATABASE encrypted;")
            plainDb.close()
            plainDb = null

            // Eski şifresiz dosyaları güvenli şekilde değiştir
            deleteSqliteSidecars(dbFile)
            if (dbFile.exists()) {
                dbFile.delete()
            }
            if (!tempEncrypted.renameTo(dbFile)) {
                tempEncrypted.copyTo(dbFile, overwrite = true)
                tempEncrypted.delete()
            }
        } catch (e: Exception) {
            runCatching { plainDb?.close() }
            runCatching { tempEncrypted.delete() }
            throw IllegalStateException("Yerel veritabanı şifreli sürüme aktarılamadı.", e)
        }
    }

    private fun isPlaintextSqlite(file: File): Boolean {
        return runCatching {
            val header = ByteArray(SQLITE_PLAINTEXT_HEADER.size)
            val read = FileInputStream(file).use { it.read(header) }
            read == SQLITE_PLAINTEXT_HEADER.size && header.contentEquals(SQLITE_PLAINTEXT_HEADER)
        }.getOrDefault(false)
    }

    private fun deleteSqliteSidecars(dbFile: File) {
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            runCatching { File(dbFile.absolutePath + suffix).delete() }
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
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

    private fun wrapSecret(plaintext: ByteArray): String {
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun unwrapSecret(wrapped: String): ByteArray {
        val parts = wrapped.split(":")
        require(parts.size == 2) { "Geçersiz anahtar zarfı." }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(encrypted)
    }
}
