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
    version = 2,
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

        @Volatile
        private var INSTANCE: KovanTakipDatabase? = null

        fun getInstance(context: Context): KovanTakipDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KovanTakipDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
