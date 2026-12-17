package com.ferhat.kovantakip.data.local

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ferhat.kovantakip.model.KovanEntity

@Dao
interface KovanDao {

    @Query("SELECT * FROM kovanlar WHERE user_id = :userId ORDER BY sira_no ASC, son_bakim_tarihi DESC")
    fun kullaniciKovanlariniIzle(userId: String): LiveData<List<KovanEntity>>

    @Query("SELECT * FROM kovanlar WHERE user_id = :userId ORDER BY sira_no ASC, son_bakim_tarihi DESC")
    suspend fun kullaniciKovanlariniGetir(userId: String): List<KovanEntity>

    @Query("SELECT * FROM kovanlar WHERE kovan_id = :kovanId LIMIT 1")
    fun kovanIzle(kovanId: String): LiveData<KovanEntity?>

    @Query("SELECT * FROM kovanlar WHERE kovan_id = :kovanId LIMIT 1")
    suspend fun idIleGetir(kovanId: String): KovanEntity?

    @Query("SELECT COUNT(*) FROM kovanlar WHERE user_id = :userId")
    suspend fun kovanSayisi(userId: String): Int

    @Query("SELECT COALESCE(MAX(sira_no), -1) FROM kovanlar WHERE user_id = :userId")
    suspend fun enYuksekSiraNo(userId: String): Int

    @Query("SELECT kovan_no_adi FROM kovanlar WHERE user_id = :userId")
    suspend fun kovanAdlariniGetir(userId: String): List<String>

    @Query(
        "SELECT COUNT(*) FROM kovanlar " +
            "WHERE user_id = :userId " +
            "AND LOWER(TRIM(kovan_no_adi)) = LOWER(TRIM(:kovanAdi)) " +
            "AND kovan_id != :haricKovanId"
    )
    suspend fun ayniAdlaKovanVarMi(
        userId: String,
        kovanAdi: String,
        haricKovanId: String = ""
    ): Int

    @Query("SELECT COUNT(*) FROM kovanlar WHERE user_id = :userId AND senkronize_edildi_mi = 0")
    fun senkronizeEdilmemisKovanSayisi(userId: String): LiveData<Int>

    @Query("SELECT * FROM kovanlar WHERE user_id = :userId AND senkronize_edildi_mi = 0")
    suspend fun senkronizeEdilmemisKovanlariGetir(userId: String): List<KovanEntity>

    @Query("UPDATE kovanlar SET senkronize_edildi_mi = 1 WHERE kovan_id IN (:kovanIds)")
    suspend fun senkronizeIsaretle(kovanIds: List<String>)

    @Query("SELECT * FROM kovanlar WHERE hatirlatma_periyot_gun > 0")
    suspend fun hatirlatmaliKovanlariGetir(): List<KovanEntity>

    @Query("UPDATE kovanlar SET sonraki_hatirlatma_tarihi = :sonrakiTarih WHERE kovan_id = :kovanId")
    suspend fun sonrakiHatirlatmaGuncelle(kovanId: String, sonrakiTarih: Long?)

    @Query("UPDATE kovanlar SET sira_no = :siraNo WHERE kovan_id = :kovanId")
    suspend fun siraGuncelle(kovanId: String, siraNo: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun ekle(kovan: KovanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun topluEkle(kovanlar: List<KovanEntity>)

    @Update
    suspend fun guncelle(kovan: KovanEntity)

    @Delete
    suspend fun sil(kovan: KovanEntity)
}
