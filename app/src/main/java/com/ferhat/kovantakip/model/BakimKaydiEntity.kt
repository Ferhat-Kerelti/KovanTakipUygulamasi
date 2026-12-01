package com.ferhat.kovantakip.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "bakim_kayitlari",
    foreignKeys = [
        ForeignKey(
            entity = KovanEntity::class,
            parentColumns = ["kovan_id"],
            childColumns = ["kovan_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = KullaniciEntity::class,
            parentColumns = ["user_id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["kovan_id"]),
        Index(value = ["user_id"])
    ]
)
data class BakimKaydiEntity(
    @PrimaryKey
    @ColumnInfo(name = "kayit_id")
    val kayitId: String = UUID.randomUUID().toString(),

    @ColumnInfo(name = "kovan_id")
    val kovanId: String,

    @ColumnInfo(name = "user_id")
    val userId: String,

    @ColumnInfo(name = "bakim_tarihi")
    val bakimTarihi: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "cerceve_sayisi")
    val cerceveSayisi: Int,

    @ColumnInfo(name = "ana_ari_durumu")
    val anaAriDurumu: Boolean,

    @ColumnInfo(name = "hastalik_durumu")
    val hastalikDurumu: Boolean,

    @ColumnInfo(name = "ogul_durumu")
    val ogulDurumu: Boolean,

    @ColumnInfo(name = "sesli_not_yolu")
    val sesliNotYolu: String? = null,

    @ColumnInfo(name = "senkronize_edildi_mi")
    val senkronizeEdildiMi: Boolean = false
)
