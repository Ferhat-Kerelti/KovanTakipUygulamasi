package com.ferhat.kovantakip.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KullaniciEntity
import com.ferhat.kovantakip.model.KovanEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [
        KullaniciEntity::class,
        KovanEntity::class,
        BakimKaydiEntity::class
    ],
    version = 7,
    exportSchema = false
)
@TypeConverters(GeoCryptoConverters::class)
abstract class KovanTakipDatabase : RoomDatabase() {

    abstract fun kullaniciDao(): KullaniciDao
    abstract fun kovanDao(): KovanDao
    abstract fun bakimKaydiDao(): BakimKaydiDao

    companion object {
        private const val DB_NAME = "kovan_takip.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN sira_no INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN hastalik_turu TEXT")
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN son_sesli_not_yolu TEXT")

                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN hastalik_turu TEXT")
                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN koloni_gucu TEXT NOT NULL DEFAULT 'Orta'")
                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN bal_polen_durumu TEXT NOT NULL DEFAULT 'Normal'")
                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN besleme_yapildi_mi INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN ilaclama_yapildi_mi INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN kat_islemi_yapildi_mi INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN bakim_notu TEXT")

                // Mevcut sesli notlar varsa ilgili kovanın son sesli not alanına aktar
                db.execSQL(
                    """
                    UPDATE kovanlar
                    SET son_sesli_not_yolu = (
                        SELECT b.sesli_not_yolu
                        FROM bakim_kayitlari b
                        WHERE b.kovan_id = kovanlar.kovan_id
                          AND b.sesli_not_yolu IS NOT NULL
                          AND b.sesli_not_yolu != ''
                        ORDER BY b.bakim_tarihi DESC
                        LIMIT 1
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN koloni_gucu TEXT NOT NULL DEFAULT 'Orta'")
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN bal_polen_durumu TEXT NOT NULL DEFAULT 'Normal'")
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN son_bakim_notu TEXT")
                db.execSQL("ALTER TABLE bakim_kayitlari ADD COLUMN diger_islem TEXT")

                // Mevcut son yazılı bakım notunu kovan kartına aktar
                db.execSQL(
                    """
                    UPDATE kovanlar
                    SET son_bakim_notu = (
                        SELECT b.bakim_notu
                        FROM bakim_kayitlari b
                        WHERE b.kovan_id = kovanlar.kovan_id
                          AND b.bakim_notu IS NOT NULL
                          AND b.bakim_notu != ''
                        ORDER BY b.bakim_tarihi DESC
                        LIMIT 1
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN son_yapilan_islemler TEXT")
                db.execSQL(
                    """
                    UPDATE kovanlar
                    SET son_yapilan_islemler = (
                        SELECT TRIM(
                            CASE WHEN b.besleme_yapildi_mi = 1 THEN 'Besleme, ' ELSE '' END ||
                            CASE WHEN b.ilaclama_yapildi_mi = 1 THEN 'İlaçlama, ' ELSE '' END ||
                            CASE WHEN b.kat_islemi_yapildi_mi = 1 THEN 'Kat İşlemi, ' ELSE '' END ||
                            COALESCE(b.diger_islem, ''),
                            ', '
                        )
                        FROM bakim_kayitlari b
                        WHERE b.kovan_id = kovanlar.kovan_id
                          AND (
                              b.besleme_yapildi_mi = 1
                              OR b.ilaclama_yapildi_mi = 1
                              OR b.kat_islemi_yapildi_mi = 1
                              OR (b.diger_islem IS NOT NULL AND b.diger_islem != '')
                          )
                        ORDER BY b.bakim_tarihi DESC
                        LIMIT 1
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN enlem REAL")
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN boylam REAL")
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN hatirlatma_periyot_gun INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN sonraki_hatirlatma_tarihi INTEGER")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Android Keystore AES-256-GCM şifreli koordinat sütunlarını ekle
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN enlem_sifreli TEXT")
                db.execSQL("ALTER TABLE kovanlar ADD COLUMN boylam_sifreli TEXT")

                // 2. Mevcut düz metin GPS koordinatlarını veri kaybı olmadan şifrele
                val rows = mutableListOf<Triple<String, Double?, Double?>>()
                db.query(
                    "SELECT kovan_id, enlem, boylam FROM kovanlar WHERE enlem IS NOT NULL OR boylam IS NOT NULL"
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0)
                        val lat = if (!cursor.isNull(1)) cursor.getDouble(1) else null
                        val lng = if (!cursor.isNull(2)) cursor.getDouble(2) else null
                        rows.add(Triple(id, lat, lng))
                    }
                }
                for ((id, lat, lng) in rows) {
                    val encLat = lat?.let { CoordinateCrypto.encrypt(it) }
                    val encLng = lng?.let { CoordinateCrypto.encrypt(it) }
                    db.execSQL(
                        "UPDATE kovanlar SET enlem_sifreli = ?, boylam_sifreli = ? WHERE kovan_id = ?",
                        arrayOf<Any?>(encLat, encLng, id)
                    )
                }

                // 3. Düz metin koordinat sütunlarını sıfırla ve şemadan kaldır (SQLCipher 4.6 = SQLite 3.46+)
                db.execSQL("UPDATE kovanlar SET enlem = NULL, boylam = NULL")
                db.execSQL("ALTER TABLE kovanlar DROP COLUMN enlem")
                db.execSQL("ALTER TABLE kovanlar DROP COLUMN boylam")
            }
        }

        @Volatile
        private var INSTANCE: KovanTakipDatabase? = null

        fun getInstance(context: Context): KovanTakipDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val appContext = context.applicationContext
                    System.loadLibrary("sqlcipher")

                    val passphrase = DatabaseKeyManager.getDatabasePassphrase(appContext)
                    val migrationPassphrase = passphrase.copyOf()
                    try {
                        DatabaseKeyManager.migratePlaintextDatabaseIfNeeded(
                            appContext,
                            DB_NAME,
                            migrationPassphrase
                        )
                    } finally {
                        migrationPassphrase.fill(0)
                    }

                    val factory = SupportOpenHelperFactory(passphrase)
                    Room.databaseBuilder(
                        appContext,
                        KovanTakipDatabase::class.java,
                        DB_NAME
                    )
                        .openHelperFactory(factory)
                        .addMigrations(
                            MIGRATION_1_2,
                            MIGRATION_2_3,
                            MIGRATION_3_4,
                            MIGRATION_4_5,
                            MIGRATION_5_6,
                            MIGRATION_6_7
                        )
                        .build()
                        .also { INSTANCE = it }
                }
            }
        }
    }
}
