package com.ferhat.kovantakip.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KullaniciEntity
import com.ferhat.kovantakip.model.KovanEntity

@Database(
    entities = [
        KullaniciEntity::class,
        KovanEntity::class,
        BakimKaydiEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class KovanTakipDatabase : RoomDatabase() {

    abstract fun kullaniciDao(): KullaniciDao
    abstract fun kovanDao(): KovanDao
    abstract fun bakimKaydiDao(): BakimKaydiDao

    companion object {
        private const val DB_NAME = "kovan_takip.db"

        @Volatile
        private var INSTANCE: KovanTakipDatabase? = null

        fun getInstance(context: Context): KovanTakipDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KovanTakipDatabase::class.java,
                    DB_NAME
                ).build().also { INSTANCE = it }
            }
        }
    }
}
