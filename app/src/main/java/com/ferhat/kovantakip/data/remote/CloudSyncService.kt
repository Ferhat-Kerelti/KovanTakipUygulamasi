package com.ferhat.kovantakip.data.remote

import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KovanEntity

data class CloudAuthUser(
    val uid: String,
    val email: String,
    val displayName: String? = null
)

data class CloudPullData(
    val kovanlar: List<KovanEntity>,
    val bakimKayitlari: List<BakimKaydiEntity>
)

class ReauthRequiredException(message: String) : Exception(message)

/**
 * Bulut servisleri (Firebase Auth + Cloud Firestore) için soyut arayüz.
 */
interface CloudSyncService {
    val isConfigured: Boolean
    val isNetworkAvailable: Boolean

    suspend fun signUp(email: String, password: String, displayName: String? = null): Result<CloudAuthUser>
    suspend fun signIn(email: String, password: String): Result<CloudAuthUser>
    suspend fun updateDisplayName(displayName: String): Result<Unit>
    suspend fun sendPasswordResetEmail(email: String): Result<Unit>
    fun signOut()

    suspend fun upsertUserProfile(userId: String, email: String?, lastSyncMillis: Long?): Result<Unit>
    suspend fun pushKovanlar(userId: String, kovanlar: List<KovanEntity>): Result<Int>
    suspend fun pushBakimKayitlari(userId: String, kayitlar: List<BakimKaydiEntity>): Result<Int>
    suspend fun deleteKovan(userId: String, kovanId: String): Result<Unit>
    suspend fun deleteAccountAndCloudData(
        userId: String,
        email: String? = null,
        passwordForReauth: String? = null
    ): Result<Unit>
    suspend fun pullAllUserData(userId: String): Result<CloudPullData>
}
