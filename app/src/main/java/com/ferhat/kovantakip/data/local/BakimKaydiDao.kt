package com.ferhat.kovantakip.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ferhat.kovantakip.model.BakimKaydiEntity

@Dao
interface BakimKaydiDao {

    @Query("SELECT * FROM bakim_kayitlari WHERE kovan_id = :kovanId ORDER BY bakim_tarihi DESC")
    fun kovanBakimlariniIzle(kovanId: String): LiveData<List<BakimKaydiEntity>>

    @Query("SELECT * FROM bakim_kayitlari WHERE kovan_id = :kovanId ORDER BY bakim_tarihi DESC")
    suspend fun kovanBakimlariniGetir(kovanId: String): List<BakimKaydiEntity>

    @Query("SELECT * FROM bakim_kayitlari WHERE user_id = :userId")
    suspend fun kullaniciBakimlariniGetir(userId: String): List<BakimKaydiEntity>

    @Query("SELECT COUNT(*) FROM bakim_kayitlari WHERE user_id = :userId AND senkronize_edildi_mi = 0")
    fun senkronizeEdilmemisBakimSayisi(userId: String): LiveData<Int>

    @Query("SELECT * FROM bakim_kayitlari WHERE user_id = :userId AND senkronize_edildi_mi = 0")
    suspend fun senkronizeEdilmemisBakimlariGetir(userId: String): List<BakimKaydiEntity>

    @Query("UPDATE bakim_kayitlari SET senkronize_edildi_mi = 1 WHERE kayit_id IN (:kayitIds)")
    suspend fun senkronizeIsaretle(kayitIds: List<String>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun ekle(kayit: BakimKaydiEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun topluEkle(kayitlar: List<BakimKaydiEntity>)

    @Query("UPDATE bakim_kayitlari SET sesli_not_yolu = NULL, senkronize_edildi_mi = 0 WHERE kayit_id = :kayitId")
    suspend fun sesliNotuTemizleById(kayitId: String)

    @Query("UPDATE bakim_kayitlari SET sesli_not_yolu = NULL, senkronize_edildi_mi = 0 WHERE sesli_not_yolu = :sesYolu")
    suspend fun sesliNotuTemizleByYol(sesYolu: String)

    @Delete
    suspend fun sil(kayit: BakimKaydiEntity)
}
