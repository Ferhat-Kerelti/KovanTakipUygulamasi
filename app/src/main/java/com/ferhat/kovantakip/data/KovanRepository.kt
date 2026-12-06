package com.ferhat.kovantakip.data

import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import com.ferhat.kovantakip.data.local.BakimKaydiDao
import com.ferhat.kovantakip.data.local.KovanDao
import com.ferhat.kovantakip.data.local.KullaniciDao
import com.ferhat.kovantakip.data.local.SessionManager
import com.ferhat.kovantakip.data.remote.CloudSyncService
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KullaniciEntity
import com.ferhat.kovantakip.model.KovanEntity
import java.io.File
import java.util.UUID

data class SyncResult(
    val success: Boolean,
    val pushedCount: Int = 0,
    val pulledCount: Int = 0,
    val message: String
)

/**
 * Repository Katmanı (Karar Merkezi):
 * Offline-first yaklaşımla tüm okuma ve yazma işlemlerini milisaniyeler içinde yerel Room
 * veritabanına işler; internet bağlantısı ve Firebase Auth oturumu varsa verileri otomatik
 * veya isteğe bağlı olarak Cloud Firestore'a yedekler.
 */
class KovanRepository(
    private val kullaniciDao: KullaniciDao,
    private val kovanDao: KovanDao,
    private val bakimKaydiDao: BakimKaydiDao,
    private val sessionManager: SessionManager,
    private val cloudSyncService: CloudSyncService
) {

    fun isLoggedIn(): Boolean = sessionManager.isLoggedIn
    fun isGuest(): Boolean = sessionManager.isGuest
    fun currentEmail(): String? = sessionManager.currentEmail
    fun isCloudConfigured(): Boolean = cloudSyncService.isConfigured
    fun isOnline(): Boolean = cloudSyncService.isNetworkAvailable

    fun activeUserId(): String =
        sessionManager.currentUserId ?: SessionManager.LOCAL_GUEST_ID

    suspend fun misafirOlarakDevamEt(): Result<KullaniciEntity> {
        val guestUser = KullaniciEntity(
            userId = SessionManager.LOCAL_GUEST_ID,
            email = null,
            olusturmaTarihi = System.currentTimeMillis()
        )
        val mevcut = kullaniciDao.idIleGetir(SessionManager.LOCAL_GUEST_ID)
        if (mevcut == null) {
            kullaniciDao.kaydet(guestUser)
        }
        sessionManager.saveGuestSession()
        return Result.success(mevcut ?: guestUser)
    }

    suspend fun kayitOl(email: String, password: String): Result<KullaniciEntity> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Geçerli bir e-posta adresi girin."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Şifre en az 6 karakter olmalıdır."))
        }

        // Firebase yapılandırılmışsa gerçek Firebase Auth üzerinden kayıt ol
        if (cloudSyncService.isConfigured) {
            val cloudResult = cloudSyncService.signUp(cleanEmail, password)
            return cloudResult.fold(
                onSuccess = { authUser ->
                    val kullanici = KullaniciEntity(
                        userId = authUser.uid,
                        email = authUser.email,
                        olusturmaTarihi = System.currentTimeMillis()
                    )
                    kullaniciDao.kaydet(kullanici)
                    sessionManager.saveLocalCredentials(authUser.email, password, authUser.uid)
                    sessionManager.saveUserSession(authUser.uid, authUser.email)
                    cloudSyncService.upsertUserProfile(authUser.uid, authUser.email, null)
                    Result.success(kullanici)
                },
                onFailure = { Result.failure(it) }
            )
        }

        // google-services.json henüz eklenmediyse çevrimdışı yerel hesap oluştur
        if (sessionManager.hasLocalAccount(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Bu e-posta ile kayıtlı bir hesap zaten var."))
        }

        val yeniUserId = UUID.randomUUID().toString()
        val kullanici = KullaniciEntity(
            userId = yeniUserId,
            email = cleanEmail,
            olusturmaTarihi = System.currentTimeMillis()
        )
        kullaniciDao.kaydet(kullanici)
        sessionManager.saveLocalCredentials(cleanEmail, password, yeniUserId)
        sessionManager.saveUserSession(yeniUserId, cleanEmail)
        return Result.success(kullanici)
    }

    suspend fun girisYap(email: String, password: String): Result<KullaniciEntity> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Geçerli bir e-posta adresi girin."))
        }
        if (password.isBlank()) {
            return Result.failure(IllegalArgumentException("Şifrenizi girin."))
        }

        // Firebase yapılandırılmış ve internet varsa Firebase Auth ile giriş yap + bulut verilerini çek
        if (cloudSyncService.isConfigured && cloudSyncService.isNetworkAvailable) {
            val cloudResult = cloudSyncService.signIn(cleanEmail, password)
            return cloudResult.fold(
                onSuccess = { authUser ->
                    val kullanici = kullaniciDao.idIleGetir(authUser.uid) ?: KullaniciEntity(
                        userId = authUser.uid,
                        email = authUser.email,
                        olusturmaTarihi = System.currentTimeMillis()
                    ).also { kullaniciDao.kaydet(it) }

                    sessionManager.saveLocalCredentials(authUser.email, password, authUser.uid)
                    sessionManager.saveUserSession(authUser.uid, authUser.email)

                    // Buluttaki mevcut kovan ve bakım kayıtlarını yerel veritabanına indir
                    pullFromCloudSilently(authUser.uid)
                    Result.success(kullanici)
                },
                onFailure = { Result.failure(it) }
            )
        }

        // Çevrimdışı ortamda veya google-services.json yokken cihazdaki önbellek kimliğiyle doğrula
        val verifiedUserId = sessionManager.verifyLocalCredentials(cleanEmail, password)
            ?: return Result.failure(
                IllegalArgumentException(
                    if (cloudSyncService.isConfigured && !cloudSyncService.isNetworkAvailable) {
                        "İnternet yok ve bu hesap cihazda önbelleğe alınmamış. İlk girişi internet varken yapın veya Misafir devam edin."
                    } else {
                        "E-posta veya şifre hatalı. Hesabınız yoksa önce Kayıt Ol butonuna basın."
                    }
                )
            )

        val kullanici = kullaniciDao.idIleGetir(verifiedUserId) ?: KullaniciEntity(
            userId = verifiedUserId,
            email = cleanEmail,
            olusturmaTarihi = System.currentTimeMillis()
        ).also { kullaniciDao.kaydet(it) }

        sessionManager.saveUserSession(verifiedUserId, cleanEmail)
        return Result.success(kullanici)
    }

    fun cikisYap() {
        cloudSyncService.signOut()
        sessionManager.logout()
    }

    suspend fun ensureActiveUserExists(): String {
        val uid = activeUserId()
        if (kullaniciDao.idIleGetir(uid) == null) {
            kullaniciDao.kaydet(
                KullaniciEntity(
                    userId = uid,
                    email = sessionManager.currentEmail,
                    olusturmaTarihi = System.currentTimeMillis()
                )
            )
        }
        return uid
    }

    fun kullaniciKovanlariniIzle(): LiveData<List<KovanEntity>> {
        return kovanDao.kullaniciKovanlariniIzle(activeUserId())
    }

    fun kovanIzle(kovanId: String): LiveData<KovanEntity?> {
        return kovanDao.kovanIzle(kovanId)
    }

    suspend fun kovanGetir(kovanId: String): KovanEntity? {
        return kovanDao.idIleGetir(kovanId)
    }

    suspend fun aktifKullaniciGetir(): KullaniciEntity? {
        return kullaniciDao.idIleGetir(activeUserId())
    }

    suspend fun sonrakiKovanNumarasiOnerisi(): String {
        val sayi = kovanDao.kovanSayisi(activeUserId())
        return "Kovan #${sayi + 1}"
    }

    fun bekleyenSenkronizasyonSayisiIzle(): LiveData<Int> {
        val uid = activeUserId()
        val kovanSayisi = kovanDao.senkronizeEdilmemisKovanSayisi(uid)
        val bakimSayisi = bakimKaydiDao.senkronizeEdilmemisBakimSayisi(uid)
        val toplam = MediatorLiveData<Int>()
        var sonKovan = 0
        var sonBakim = 0

        toplam.addSource(kovanSayisi) {
            sonKovan = it ?: 0
            toplam.value = sonKovan + sonBakim
        }
        toplam.addSource(bakimSayisi) {
            sonBakim = it ?: 0
            toplam.value = sonKovan + sonBakim
        }
        return toplam
    }

    suspend fun kovanOlustur(
        kovanNoAdi: String,
        cerceveSayisi: Int,
        maksCerceve: Int,
        anaAriVarMi: Boolean
    ): KovanEntity {
        val uid = ensureActiveUserExists()
        val kovan = KovanEntity(
            kovanId = UUID.randomUUID().toString(),
            userId = uid,
            kovanNoAdi = kovanNoAdi.trim(),
            cerceveSayisi = cerceveSayisi.coerceIn(0, maksCerceve),
            maksCerceve = maksCerceve.coerceAtLeast(1),
            anaAriVarMi = anaAriVarMi,
            hastalikVarMi = false,
            sonOgulTarihi = null,
            sonBakimTarihi = System.currentTimeMillis(),
            senkronizeEdildiMi = false
        )
        kovanDao.ekle(kovan)
        trySilentSyncIfPossible()
        return kovan
    }

    suspend fun kovanGuncelle(kovan: KovanEntity) {
        kovanDao.guncelle(kovan.copy(senkronizeEdildiMi = false))
        trySilentSyncIfPossible()
    }

    suspend fun kovanSil(kovan: KovanEntity) {
        val kayitlar = bakimKaydiDao.kovanBakimlariniGetir(kovan.kovanId)
        kayitlar.forEach { kayit ->
            kayit.sesliNotYolu?.let { yol ->
                val f = File(yol)
                if (f.exists()) f.delete()
            }
        }
        kovanDao.sil(kovan)

        if (!isGuest() && cloudSyncService.isConfigured && cloudSyncService.isNetworkAvailable) {
            cloudSyncService.deleteKovan(kovan.userId, kovan.kovanId)
        }
    }

    fun kovanBakimlariniIzle(kovanId: String): LiveData<List<BakimKaydiEntity>> {
        return bakimKaydiDao.kovanBakimlariniIzle(kovanId)
    }

    suspend fun bakimKaydiEkle(
        kovanId: String,
        cerceveSayisi: Int,
        anaAriDurumu: Boolean,
        hastalikDurumu: Boolean,
        ogulDurumu: Boolean,
        sesliNotYolu: String?
    ): BakimKaydiEntity {
        val uid = ensureActiveUserExists()
        val simdi = System.currentTimeMillis()
        val kayit = BakimKaydiEntity(
            kayitId = UUID.randomUUID().toString(),
            kovanId = kovanId,
            userId = uid,
            bakimTarihi = simdi,
            cerceveSayisi = cerceveSayisi,
            anaAriDurumu = anaAriDurumu,
            hastalikDurumu = hastalikDurumu,
            ogulDurumu = ogulDurumu,
            sesliNotYolu = sesliNotYolu,
            senkronizeEdildiMi = false
        )
        bakimKaydiDao.ekle(kayit)

        val mevcutKovan = kovanDao.idIleGetir(kovanId)
        if (mevcutKovan != null) {
            val guncelKovan = mevcutKovan.copy(
                cerceveSayisi = cerceveSayisi.coerceIn(0, maxOf(mevcutKovan.maksCerceve, cerceveSayisi)),
                maksCerceve = maxOf(mevcutKovan.maksCerceve, cerceveSayisi),
                anaAriVarMi = anaAriDurumu,
                hastalikVarMi = hastalikDurumu,
                sonOgulTarihi = if (ogulDurumu) simdi else mevcutKovan.sonOgulTarihi,
                sonBakimTarihi = simdi,
                senkronizeEdildiMi = false
            )
            kovanDao.guncelle(guncelKovan)
        }

        trySilentSyncIfPossible()
        return kayit
    }

    /**
     * Yerel Room veritabanındaki eşitlenmemiş (senkronize_edildi_mi = false) tüm kovan
     * ve bakım kayıtlarını Cloud Firestore'a yedekler ve buluttaki güncel verileri indirir.
     */
    suspend fun bulutaYedekle(): SyncResult {
        if (isGuest()) {
            return SyncResult(
                success = false,
                message = "Misafir modunda veriler buluta gönderilmez. Yedekleme için e-posta ile giriş yapın."
            )
        }
        if (!cloudSyncService.isConfigured) {
            return SyncResult(
                success = false,
                message = "Firebase bağlantısı için app/google-services.json dosyasını ekleyin."
            )
        }
        if (!cloudSyncService.isNetworkAvailable) {
            return SyncResult(
                success = false,
                message = "İnternet bağlantısı yok. Tüm kayıtlarınız cihazda güvende."
            )
        }

        val uid = activeUserId()
        val bekleyenKovanlar = kovanDao.senkronizeEdilmemisKovanlariGetir(uid)
        val bekleyenBakimlar = bakimKaydiDao.senkronizeEdilmemisBakimlariGetir(uid)

        var pushedTotal = 0

        if (bekleyenKovanlar.isNotEmpty()) {
            val kovanPush = cloudSyncService.pushKovanlar(uid, bekleyenKovanlar)
            if (kovanPush.isFailure) {
                return SyncResult(
                    success = false,
                    message = "Kovan yedekleme hatası: ${kovanPush.exceptionOrNull()?.localizedMessage ?: "Bilinmeyen hata"}"
                )
            }
            kovanDao.senkronizeIsaretle(bekleyenKovanlar.map { it.kovanId })
            pushedTotal += kovanPush.getOrDefault(0)
        }

        if (bekleyenBakimlar.isNotEmpty()) {
            val bakimPush = cloudSyncService.pushBakimKayitlari(uid, bekleyenBakimlar)
            if (bakimPush.isFailure) {
                return SyncResult(
                    success = false,
                    message = "Bakım yedekleme hatası: ${bakimPush.exceptionOrNull()?.localizedMessage ?: "Bilinmeyen hata"}"
                )
            }
            bakimKaydiDao.senkronizeIsaretle(bekleyenBakimlar.map { it.kayitId })
            pushedTotal += bakimPush.getOrDefault(0)
        }

        val simdi = System.currentTimeMillis()
        kullaniciDao.sonSenkronizasyonGuncelle(uid, simdi)
        cloudSyncService.upsertUserProfile(uid, sessionManager.currentEmail, simdi)

        val pulled = pullFromCloudSilently(uid)

        val msg = when {
            pushedTotal > 0 -> "$pushedTotal kayıt Firebase bulutuna yedeklendi."
            pulled > 0 -> "Buluttan $pulled kayıt cihazla eşitlendi."
            else -> "Tüm veriler Firebase ile güncel."
        }
        return SyncResult(success = true, pushedCount = pushedTotal, pulledCount = pulled, message = msg)
    }

    private suspend fun trySilentSyncIfPossible() {
        if (!isGuest() && cloudSyncService.isConfigured && cloudSyncService.isNetworkAvailable) {
            try {
                bulutaYedekle()
            } catch (_: Exception) {
                // Offline-first: bulut hatası yerel kaydı asla etkilemez
            }
        }
    }

    private suspend fun pullFromCloudSilently(userId: String): Int {
        val pull = cloudSyncService.pullAllUserData(userId)
        val data = pull.getOrNull() ?: return 0
        if (data.kovanlar.isNotEmpty()) {
            kovanDao.topluEkle(data.kovanlar)
        }
        if (data.bakimKayitlari.isNotEmpty()) {
            bakimKaydiDao.topluEkle(data.bakimKayitlari)
        }
        return data.kovanlar.size + data.bakimKayitlari.size
    }
}
