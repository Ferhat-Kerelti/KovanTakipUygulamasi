package com.ferhat.kovantakip.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ferhat.kovantakip.model.KullaniciEntity

@Dao
interface KullaniciDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun kaydet(kullanici: KullaniciEntity)

    @Query("SELECT * FROM kullanicilar WHERE user_id = :userId LIMIT 1")
    suspend fun idIleGetir(userId: String): KullaniciEntity?

    @Query("SELECT * FROM kullanicilar WHERE email = :email LIMIT 1")
    suspend fun emailIleGetir(email: String): KullaniciEntity?

    @Query("UPDATE kullanicilar SET son_senkronizasyon = :zaman WHERE user_id = :userId")
    suspend fun sonSenkronizasyonGuncelle(userId: String, zaman: Long)

    @Query("DELETE FROM kullanicilar WHERE user_id = :userId")
    suspend fun silById(userId: String)
}
