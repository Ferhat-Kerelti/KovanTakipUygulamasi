package com.ferhat.kovantakip.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "kovanlar",
    foreignKeys = [
        ForeignKey(
            entity = KullaniciEntity::class,
            parentColumns = ["user_id"],
            childColumns = ["user_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["user_id"])]
)
data class KovanEntity(
    @PrimaryKey
    @ColumnInfo(name = "kovan_id")
    val kovanId: String = UUID.randomUUID().toString(),

    @ColumnInfo(name = "user_id")
    val userId: String,

    @ColumnInfo(name = "kovan_no_adi")
    val kovanNoAdi: String,

    @ColumnInfo(name = "cerceve_sayisi")
    val cerceveSayisi: Int = 8,

    @ColumnInfo(name = "maks_cerceve")
    val maksCerceve: Int = 10,

    @ColumnInfo(name = "ana_ari_var_mi")
    val anaAriVarMi: Boolean = true,

    @ColumnInfo(name = "hastalik_var_mi")
    val hastalikVarMi: Boolean = false,

    @ColumnInfo(name = "son_ogul_tarihi")
    val sonOgulTarihi: Long? = null,

    @ColumnInfo(name = "son_bakim_tarihi")
    val sonBakimTarihi: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "senkronize_edildi_mi")
    val senkronizeEdildiMi: Boolean = false,

    @ColumnInfo(name = "sira_no")
    val siraNo: Int = 0
) {
    /**
     * Son bakımdan bu yana belirlenen gün sayısından (varsayılan 14 gün) fazla geçtiyse bakım gecikmiş sayılır.
     */
    fun bakimGeciktiMi(
        bakimAraligiGun: Int = 14,
        simdiMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val esikMillis = bakimAraligiGun.coerceAtLeast(1).toLong() * 24L * 60L * 60L * 1000L
        return (simdiMillis - sonBakimTarihi) > esikMillis
    }
}
