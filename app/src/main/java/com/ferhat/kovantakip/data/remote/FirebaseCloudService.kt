package com.ferhat.kovantakip.data.remote

import android.content.Context
import com.ferhat.kovantakip.data.local.EncryptedCoord
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KovanEntity
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

/**
 * Firebase Auth + Cloud Firestore gerçek bulut servisi.
 *
 * Firestore veri hiyerarşisi:
 *  - /users/{userId}
 *  - /users/{userId}/kovanlar/{kovanId}
 *  - /users/{userId}/kovanlar/{kovanId}/bakim_kayitlari/{kayitId}
 */
class FirebaseCloudService(private val context: Context) : CloudSyncService {

    override val isConfigured: Boolean
        get() = try {
            FirebaseApp.getApps(context.applicationContext).isNotEmpty()
        } catch (_: Exception) {
            false
        }

    override val isNetworkAvailable: Boolean
        get() = NetworkHelper.isOnline(context)

    private fun auth(): FirebaseAuth = FirebaseAuth.getInstance()
    private fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance()

    override suspend fun signUp(
        email: String,
        password: String,
        displayName: String?
    ): Result<CloudAuthUser> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("Firebase yapılandırması (google-services.json) eksik."))
        }
        if (!isNetworkAvailable) {
            return Result.failure(IllegalStateException("Yeni hesap oluşturmak için internet bağlantısı gereklidir."))
        }
        return try {
            val result = auth().createUserWithEmailAndPassword(email, password).await()
            val user = result.user
                ?: return Result.failure(IllegalStateException("Firebase kullanıcı bilgisi alınamadı."))
            val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanName != null) {
                runCatching {
                    val profileReq = UserProfileChangeRequest.Builder()
                        .setDisplayName(cleanName)
                        .build()
                    user.updateProfile(profileReq).await()
                }
            }
            Result.success(
                CloudAuthUser(
                    uid = user.uid,
                    email = user.email ?: email,
                    displayName = cleanName ?: user.displayName
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(turkishAuthError(e)))
        }
    }

    override suspend fun signIn(email: String, password: String): Result<CloudAuthUser> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("Firebase yapılandırması (google-services.json) eksik."))
        }
        if (!isNetworkAvailable) {
            return Result.failure(IllegalStateException("İnternet bağlantısı yok. Daha önce giriş yaptıysanız oturumunuz cihazda saklı kalır."))
        }
        return try {
            val result = auth().signInWithEmailAndPassword(email, password).await()
            val user = result.user
                ?: return Result.failure(IllegalStateException("Firebase oturumu açılamadı."))
            Result.success(
                CloudAuthUser(
                    uid = user.uid,
                    email = user.email ?: email,
                    displayName = user.displayName
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(turkishAuthError(e)))
        }
    }

    override suspend fun updateDisplayName(displayName: String): Result<Unit> {
        if (!isConfigured || !isNetworkAvailable) return Result.success(Unit)
        val user = auth().currentUser ?: return Result.success(Unit)
        return try {
            val profileReq = UserProfileChangeRequest.Builder()
                .setDisplayName(displayName.trim())
                .build()
            user.updateProfile(profileReq).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        if (!isConfigured) {
            return Result.failure(IllegalStateException("Firebase yapılandırması (google-services.json) eksik."))
        }
        if (!isNetworkAvailable) {
            return Result.failure(IllegalStateException("Şifre sıfırlama bağlantısı göndermek için internet bağlantısı gereklidir."))
        }
        return try {
            auth().sendPasswordResetEmail(email).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(turkishAuthError(e)))
        }
    }

    override fun signOut() {
        if (isConfigured) {
            try {
                auth().signOut()
            } catch (_: Exception) {
            }
        }
    }

    override suspend fun upsertUserProfile(
        userId: String,
        email: String?,
        lastSyncMillis: Long?
    ): Result<Unit> {
        if (!isConfigured || !isNetworkAvailable) return Result.success(Unit)
        return try {
            val data = mutableMapOf<String, Any?>(
                "user_id" to userId,
                "email" to email,
                "olusturma_tarihi" to System.currentTimeMillis()
            )
            if (lastSyncMillis != null) {
                data["son_senkronizasyon"] = lastSyncMillis
            }
            firestore()
                .collection(COLLECTION_USERS)
                .document(userId)
                .set(data, SetOptions.merge())
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun pushKovanlar(userId: String, kovanlar: List<KovanEntity>): Result<Int> {
        if (kovanlar.isEmpty()) return Result.success(0)
        if (!isConfigured) {
            return Result.failure(IllegalStateException("Firebase bağlantısı için app/google-services.json dosyasını ekleyin."))
        }
        if (auth().currentUser?.uid != userId) {
            return Result.failure(IllegalStateException("Aktif Firebase oturumu bulunamadı. Lütfen çıkış yapıp Firebase hesabınızla tekrar giriş yapın."))
        }
        if (!isNetworkAvailable) {
            return Result.failure(IllegalStateException("İnternet bağlantısı yok. Kayıtlar cihazda güvende."))
        }

        return try {
            val db = firestore()
            val kovanlarCol = db.collection(COLLECTION_USERS)
                .document(userId)
                .collection(COLLECTION_KOVANLAR)

            val batch = db.batch()
            for (kovan in kovanlar) {
                val docRef = kovanlarCol.document(kovan.kovanId)
                val map = hashMapOf<String, Any?>(
                    "kovan_id" to kovan.kovanId,
                    "user_id" to userId,
                    "kovan_no_adi" to kovan.kovanNoAdi,
                    "cerceve_sayisi" to kovan.cerceveSayisi,
                    "maks_cerceve" to kovan.maksCerceve,
                    "ana_ari_var_mi" to kovan.anaAriVarMi,
                    "hastalik_var_mi" to kovan.hastalikVarMi,
                    "hastalik_turu" to kovan.hastalikTuru,
                    "koloni_gucu" to kovan.koloniGucu,
                    "bal_polen_durumu" to kovan.balPolenDurumu,
                    "son_ogul_tarihi" to kovan.sonOgulTarihi,
                    "son_bakim_tarihi" to kovan.sonBakimTarihi,
                    "son_bakim_notu" to kovan.sonBakimNotu,
                    "son_yapilan_islemler" to kovan.sonYapilanIslemler,
                    "enlem" to kovan.enlem,
                    "boylam" to kovan.boylam,
                    "hatirlatma_periyot_gun" to kovan.hatirlatmaPeriyotGun,
                    "sonraki_hatirlatma_tarihi" to kovan.sonrakiHatirlatmaTarihi,
                    "sira_no" to kovan.siraNo
                )
                batch.set(docRef, map, SetOptions.merge())
            }
            batch.commit().await()
            Result.success(kovanlar.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun pushBakimKayitlari(
        userId: String,
        kayitlar: List<BakimKaydiEntity>
    ): Result<Int> {
        if (kayitlar.isEmpty()) return Result.success(0)
        if (!isConfigured) {
            return Result.failure(IllegalStateException("Firebase bağlantısı için app/google-services.json dosyasını ekleyin."))
        }
        if (auth().currentUser?.uid != userId) {
            return Result.failure(IllegalStateException("Aktif Firebase oturumu bulunamadı. Lütfen çıkış yapıp Firebase hesabınızla tekrar giriş yapın."))
        }
        if (!isNetworkAvailable) {
            return Result.failure(IllegalStateException("İnternet bağlantısı yok. Kayıtlar cihazda güvende."))
        }

        return try {
            val db = firestore()
            val batch = db.batch()
            for (kayit in kayitlar) {
                val docRef = db.collection(COLLECTION_USERS)
                    .document(userId)
                    .collection(COLLECTION_KOVANLAR)
                    .document(kayit.kovanId)
                    .collection(COLLECTION_BAKIM_KAYITLARI)
                    .document(kayit.kayitId)

                val map = hashMapOf<String, Any?>(
                    "kayit_id" to kayit.kayitId,
                    "kovan_id" to kayit.kovanId,
                    "user_id" to userId,
                    "bakim_tarihi" to kayit.bakimTarihi,
                    "cerceve_sayisi" to kayit.cerceveSayisi,
                    "ana_ari_durumu" to kayit.anaAriDurumu,
                    "hastalik_durumu" to kayit.hastalikDurumu,
                    "hastalik_turu" to kayit.hastalikTuru,
                    "ogul_durumu" to kayit.ogulDurumu,
                    "koloni_gucu" to kayit.koloniGucu,
                    "bal_polen_durumu" to kayit.balPolenDurumu,
                    "besleme_yapildi_mi" to kayit.beslemeYapildiMi,
                    "ilaclama_yapildi_mi" to kayit.ilaclamaYapildiMi,
                    "kat_islemi_yapildi_mi" to kayit.katIslemiYapildiMi,
                    "diger_islem" to kayit.digerIslem,
                    "bakim_notu" to kayit.bakimNotu
                )
                batch.set(docRef, map, SetOptions.merge())
            }
            batch.commit().await()
            Result.success(kayitlar.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteKovan(userId: String, kovanId: String): Result<Unit> {
        if (!isConfigured || !isNetworkAvailable) return Result.success(Unit)
        return try {
            val kovanRef = firestore()
                .collection(COLLECTION_USERS)
                .document(userId)
                .collection(COLLECTION_KOVANLAR)
                .document(kovanId)

            val bakimDocs = kovanRef.collection(COLLECTION_BAKIM_KAYITLARI).get().await()
            val batch = firestore().batch()
            for (doc in bakimDocs.documents) {
                batch.delete(doc.reference)
            }
            batch.delete(kovanRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteAccountAndCloudData(
        userId: String,
        email: String?,
        passwordForReauth: String?
    ): Result<Unit> {
        if (!isConfigured) return Result.success(Unit)
        if (!isNetworkAvailable) {
            return Result.failure(
                IllegalStateException("Bulut hesabınızı kalıcı olarak silmek için internet bağlantısı gereklidir.")
            )
        }

        return try {
            var currentUser = auth().currentUser
            if ((currentUser == null || currentUser.uid != userId) &&
                !email.isNullOrBlank() &&
                !passwordForReauth.isNullOrBlank()
            ) {
                currentUser = auth().signInWithEmailAndPassword(email, passwordForReauth).await().user
            }
            if (currentUser == null || currentUser.uid != userId) {
                return Result.failure(
                    ReauthRequiredException("Güvenlik nedeniyle hesabınızı silmek için mevcut şifrenizi girmeniz gerekiyor.")
                )
            }

            val userEmail = currentUser.email ?: email
            if (!passwordForReauth.isNullOrBlank() && !userEmail.isNullOrBlank()) {
                val credential = EmailAuthProvider.getCredential(userEmail, passwordForReauth)
                currentUser.reauthenticate(credential).await()
            }

            // 1. Önce Firestore'daki tüm bakım kayıtları, kovanlar ve kullanıcı belgesini temizle
            val db = firestore()
            val userRef = db.collection(COLLECTION_USERS).document(userId)
            val refsToDelete = mutableListOf<DocumentReference>()
            val kovanSnap = userRef.collection(COLLECTION_KOVANLAR).get().await()
            for (kDoc in kovanSnap.documents) {
                val bakimSnap = kDoc.reference.collection(COLLECTION_BAKIM_KAYITLARI).get().await()
                for (bDoc in bakimSnap.documents) {
                    refsToDelete.add(bDoc.reference)
                }
                refsToDelete.add(kDoc.reference)
            }
            refsToDelete.add(userRef)

            for (chunk in refsToDelete.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }

            // 2. Firebase Authentication hesabını kalıcı olarak sil
            currentUser.delete().await()
            Result.success(Unit)
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            Result.failure(
                ReauthRequiredException("Güvenlik nedeniyle hesabınızı silmeden önce mevcut şifrenizi girmeniz gerekiyor.")
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(turkishAuthError(e)))
        }
    }

    override suspend fun pullAllUserData(userId: String): Result<CloudPullData> {
        if (!isConfigured || !isNetworkAvailable) {
            return Result.success(CloudPullData(emptyList(), emptyList()))
        }
        return try {
            val kovanlarCol = firestore()
                .collection(COLLECTION_USERS)
                .document(userId)
                .collection(COLLECTION_KOVANLAR)

            val kovanSnap = kovanlarCol.get().await()
            val kovanList = mutableListOf<KovanEntity>()
            val bakimList = mutableListOf<BakimKaydiEntity>()

            for (doc in kovanSnap.documents) {
                val kovanId = doc.getString("kovan_id") ?: doc.id
                val kovan = KovanEntity(
                    kovanId = kovanId,
                    userId = userId,
                    kovanNoAdi = doc.getString("kovan_no_adi") ?: "Kovan",
                    cerceveSayisi = (doc.getLong("cerceve_sayisi") ?: 8L).toInt(),
                    maksCerceve = (doc.getLong("maks_cerceve") ?: 10L).toInt(),
                    anaAriVarMi = doc.getBoolean("ana_ari_var_mi") ?: true,
                    hastalikVarMi = doc.getBoolean("hastalik_var_mi") ?: false,
                    hastalikTuru = doc.getString("hastalik_turu"),
                    koloniGucu = doc.getString("koloni_gucu") ?: "Orta",
                    balPolenDurumu = doc.getString("bal_polen_durumu") ?: "Normal",
                    sonOgulTarihi = doc.getLong("son_ogul_tarihi"),
                    sonBakimTarihi = doc.getLong("son_bakim_tarihi") ?: System.currentTimeMillis(),
                    sonBakimNotu = doc.getString("son_bakim_notu"),
                    sonYapilanIslemler = doc.getString("son_yapilan_islemler"),
                    enlemSifreli = EncryptedCoord.of(doc.getDouble("enlem")),
                    boylamSifreli = EncryptedCoord.of(doc.getDouble("boylam")),
                    hatirlatmaPeriyotGun = (doc.getLong("hatirlatma_periyot_gun") ?: 0L).toInt(),
                    sonrakiHatirlatmaTarihi = doc.getLong("sonraki_hatirlatma_tarihi"),
                    senkronizeEdildiMi = true,
                    siraNo = (doc.getLong("sira_no") ?: 0L).toInt()
                )
                kovanList.add(kovan)

                val bakimSnap = doc.reference.collection(COLLECTION_BAKIM_KAYITLARI).get().await()
                for (bDoc in bakimSnap.documents) {
                    val kayit = BakimKaydiEntity(
                        kayitId = bDoc.getString("kayit_id") ?: bDoc.id,
                        kovanId = kovanId,
                        userId = userId,
                        bakimTarihi = bDoc.getLong("bakim_tarihi") ?: System.currentTimeMillis(),
                        cerceveSayisi = (bDoc.getLong("cerceve_sayisi") ?: 8L).toInt(),
                        anaAriDurumu = bDoc.getBoolean("ana_ari_durumu") ?: true,
                        hastalikDurumu = bDoc.getBoolean("hastalik_durumu") ?: false,
                        hastalikTuru = bDoc.getString("hastalik_turu"),
                        ogulDurumu = bDoc.getBoolean("ogul_durumu") ?: false,
                        koloniGucu = bDoc.getString("koloni_gucu") ?: "Orta",
                        balPolenDurumu = bDoc.getString("bal_polen_durumu") ?: "Normal",
                        beslemeYapildiMi = bDoc.getBoolean("besleme_yapildi_mi") ?: false,
                        ilaclamaYapildiMi = bDoc.getBoolean("ilaclama_yapildi_mi") ?: false,
                        katIslemiYapildiMi = bDoc.getBoolean("kat_islemi_yapildi_mi") ?: false,
                        digerIslem = bDoc.getString("diger_islem"),
                        bakimNotu = bDoc.getString("bakim_notu"),
                        sesliNotYolu = bDoc.getString("sesli_not_yolu"),
                        senkronizeEdildiMi = true
                    )
                    bakimList.add(kayit)
                }
            }

            Result.success(CloudPullData(kovanList, bakimList))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun turkishAuthError(e: Exception): String {
        return when (e) {
            is FirebaseAuthWeakPasswordException -> "Şifre çok zayıf. En az 6 karakter girin."
            is FirebaseAuthUserCollisionException -> "Bu e-posta adresiyle zaten bir hesap kayıtlı."
            is FirebaseAuthInvalidUserException -> "Bu e-posta adresiyle kayıtlı kullanıcı bulunamadı."
            is FirebaseAuthInvalidCredentialsException -> "E-posta veya şifre hatalı."
            is FirebaseNetworkException -> "İnternet bağlantısı sağlanamadı. Çevrimdışı devam etmek için Misafir modunu kullanabilirsiniz."
            else -> e.localizedMessage ?: "Firebase kimlik doğrulama hatası."
        }
    }

    companion object {
        private const val COLLECTION_USERS = "users"
        private const val COLLECTION_KOVANLAR = "kovanlar"
        private const val COLLECTION_BAKIM_KAYITLARI = "bakim_kayitlari"
    }
}
