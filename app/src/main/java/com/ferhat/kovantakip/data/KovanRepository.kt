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

/**
 * Repository Katmanı (Karar Merkezi):
 * Offline-first yaklaşımla tüm okuma ve yazma işlemlerini doğrudan yerel Room
 * veritabanına işler; bulut senkronizasyonu hazır olduğunda CloudSyncService üzerinden eşitler.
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

        val verifiedUserId = sessionManager.verifyLocalCredentials(cleanEmail, password)
            ?: return Result.failure(
                IllegalArgumentException("E-posta veya şifre hatalı. Hesabınız yoksa önce Kayıt Ol butonuna basın.")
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
        return kovan
    }

    suspend fun kovanGuncelle(kovan: KovanEntity) {
        kovanDao.guncelle(kovan.copy(senkronizeEdildiMi = false))
    }

    suspend fun kovanSil(kovan: KovanEntity) {
        // Kovan silinmeden önce ilişkili sesli not dosyalarını dahili depolamadan temizle
        val kayitlar = bakimKaydiDao.kovanBakimlariniGetir(kovan.kovanId)
        kayitlar.forEach { kayit ->
            kayit.sesliNotYolu?.let { yol ->
                val f = File(yol)
                if (f.exists()) f.delete()
            }
        }
        kovanDao.sil(kovan)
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

        // Kovanın özet durumunu son bakıma göre güncelle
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
        return kayit
    }
}
