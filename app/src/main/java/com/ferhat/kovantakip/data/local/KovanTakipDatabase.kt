package com.ferhat.kovantakip.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KullaniciEntity
import com.ferhat.kovantakip.model.KovanEntity

@Database(
    entities = [
        KullaniciEntity::class,
        KovanEntity::class,
        BakimKaydiEntity::class
    ],
    version = 6,
    exportSchema = false
)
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

        @Volatile
        private var INSTANCE: KovanTakipDatabase? = null

        fun getInstance(context: Context): KovanTakipDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KovanTakipDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
