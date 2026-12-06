package com.ferhat.kovantakip.data.remote

import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KovanEntity

data class CloudAuthUser(
    val uid: String,
    val email: String
)

data class CloudPullData(
    val kovanlar: List<KovanEntity>,
    val bakimKayitlari: List<BakimKaydiEntity>
)

/**
 * Bulut servisleri (Firebase Auth + Cloud Firestore) için soyut arayüz.
 * Repository katmanı bulut bağlantısını bu sözleşme üzerinden yönetir.
 */
interface CloudSyncService {
    val isConfigured: Boolean
    val isNetworkAvailable: Boolean

    suspend fun signUp(email: String, password: String): Result<CloudAuthUser>
    suspend fun signIn(email: String, password: String): Result<CloudAuthUser>
    fun signOut()

    suspend fun upsertUserProfile(userId: String, email: String?, lastSyncMillis: Long?): Result<Unit>
    suspend fun pushKovanlar(userId: String, kovanlar: List<KovanEntity>): Result<Int>
    suspend fun pushBakimKayitlari(userId: String, kayitlar: List<BakimKaydiEntity>): Result<Int>
    suspend fun deleteKovan(userId: String, kovanId: String): Result<Unit>
    suspend fun pullAllUserData(userId: String): Result<CloudPullData>
}
