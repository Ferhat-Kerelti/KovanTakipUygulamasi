package com.ferhat.kovantakip.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "kullanicilar")
data class KullaniciEntity(
    @PrimaryKey
    @ColumnInfo(name = "user_id")
    val userId: String,

    @ColumnInfo(name = "email")
    val email: String? = null,

    @ColumnInfo(name = "olusturma_tarihi")
    val olusturmaTarihi: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "son_senkronizasyon")
    val sonSenkronizasyon: Long? = null
)
