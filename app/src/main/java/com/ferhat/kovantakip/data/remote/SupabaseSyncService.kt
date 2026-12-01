package com.ferhat.kovantakip.data.remote

import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KovanEntity

/**
 * 4. hafta Supabase Auth + PostgreSQL bulut senkronizasyonu için soyut arayüz.
 * Şu an uygulama tamamen çevrimdışı (offline-first) çalışır; Supabase istemcisi
 * eklendiğinde yalnızca bu arayüzün gerçek implementasyonu bağlanacaktır.
 */
interface CloudSyncService {
    val isConfigured: Boolean
    suspend fun syncKovanlar(kovanlar: List<KovanEntity>): Result<Int>
    suspend fun syncBakimKayitlari(kayitlar: List<BakimKaydiEntity>): Result<Int>
}

class OfflineOnlyCloudSyncService : CloudSyncService {
    override val isConfigured: Boolean = false

    override suspend fun syncKovanlar(kovanlar: List<KovanEntity>): Result<Int> {
        return Result.success(0)
    }

    override suspend fun syncBakimKayitlari(kayitlar: List<BakimKaydiEntity>): Result<Int> {
        return Result.success(0)
    }
}
