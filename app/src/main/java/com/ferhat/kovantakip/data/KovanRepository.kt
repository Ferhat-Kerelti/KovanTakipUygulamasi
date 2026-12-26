package com.ferhat.kovantakip.data

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import com.ferhat.kovantakip.data.local.BakimKaydiDao
import com.ferhat.kovantakip.data.local.EncryptedCoord
import com.ferhat.kovantakip.data.local.KovanDao
import com.ferhat.kovantakip.data.local.KullaniciDao
import com.ferhat.kovantakip.data.local.SessionManager
import com.ferhat.kovantakip.data.remote.CloudSyncService
import com.ferhat.kovantakip.data.sync.SyncScheduler
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KullaniciEntity
import com.ferhat.kovantakip.model.KovanEntity
import com.ferhat.kovantakip.notification.BakimHatirlatmaScheduler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
 * veritabanına işler; internet geldiği anda (NetworkSyncMonitor + WorkManager) Mutex kilidi
 * altında eşitlenmemiş kayıtları yalnızca 1 kez Cloud Firestore'a yedekler (çift kayıt yasak).
 */
class KovanRepository(
    private val appContext: Context,
    private val kullaniciDao: KullaniciDao,
    private val kovanDao: KovanDao,
    private val bakimKaydiDao: BakimKaydiDao,
    private val sessionManager: SessionManager,
    private val cloudSyncService: CloudSyncService,
    private val syncScheduler: SyncScheduler
) {

    private val syncMutex = Mutex()

    fun isLoggedIn(): Boolean = sessionManager.isLoggedIn
    fun isGuest(): Boolean = sessionManager.isGuest
    fun currentEmail(): String? = sessionManager.currentEmail
    fun isCloudConfigured(): Boolean = cloudSyncService.isConfigured
    fun isOnline(): Boolean = cloudSyncService.isNetworkAvailable

    /**
     * Hassas işlemler (ör. yetkili CSV dışa aktarma) öncesinde cihazda PBKDF2 ile saklanan
     * kullanıcı parolasını tamamen çevrimdışı olarak doğrular.
     */
    fun verifyCurrentUserPassword(password: String): Boolean {
        val email = sessionManager.currentEmail ?: return false
        if (sessionManager.isGuest || password.isBlank()) return false
        val verifiedUid = sessionManager.verifyLocalCredentials(email, password)
        return verifiedUid != null && verifiedUid == sessionManager.currentUserId
    }

    var bakimAraligiGun: Int
        get() = sessionManager.bakimAraligiGun
        set(value) { sessionManager.bakimAraligiGun = value }

    var varsayilanMaksCerceve: Int
        get() = sessionManager.varsayilanMaksCerceve
        set(value) { sessionManager.varsayilanMaksCerceve = value }

    var otomatikYedeklemeAcik: Boolean
        get() = sessionManager.otomatikYedeklemeAcik
        set(value) { sessionManager.otomatikYedeklemeAcik = value }

    var koyuTemaAcik: Boolean
        get() = sessionManager.koyuTemaAcik
        set(value) {
            sessionManager.koyuTemaAcik = value
            sessionManager.applySavedTheme()
        }

    var havaDurumuOnerisiAcik: Boolean
        get() = sessionManager.havaDurumuOnerisiAcik
        set(value) { sessionManager.havaDurumuOnerisiAcik = value }

    var seciliBolgeKodu: String
        get() = sessionManager.seciliBolgeKodu
        set(value) { sessionManager.seciliBolgeKodu = value }

    var haritaTuru: Int
        get() = sessionManager.haritaTuru
        set(value) { sessionManager.haritaTuru = value }

    fun getProfilePhotoPath(): String? =
        sessionManager.getProfilePhotoPath(activeUserId())

    fun setProfilePhotoPath(path: String?) {
        sessionManager.setProfilePhotoPath(activeUserId(), path)
    }

    fun currentDisplayName(): String? =
        sessionManager.getDisplayName(activeUserId())

    suspend fun adSoyadGuncelle(yeniAd: String): Result<Unit> {
        val clean = yeniAd.trim()
        if (clean.length < 2) {
            return Result.failure(IllegalArgumentException("Lütfen en az 2 karakterlik bir isim girin."))
        }
        sessionManager.setDisplayName(activeUserId(), clean)
        if (!isGuest() && cloudSyncService.isConfigured && cloudSyncService.isNetworkAvailable) {
            cloudSyncService.updateDisplayName(clean)
        }
        return Result.success(Unit)
    }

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

    suspend fun kayitOl(adSoyad: String, email: String, password: String): Result<KullaniciEntity> {
        val cleanName = adSoyad.trim()
        val cleanEmail = email.trim().lowercase()
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Lütfen adınızı ve soyadınızı girin."))
        }
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Geçerli bir e-posta adresi girin."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Şifre en az 6 karakter olmalıdır."))
        }

        if (cloudSyncService.isConfigured) {
            val cloudResult = cloudSyncService.signUp(cleanEmail, password, cleanName)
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
                    sessionManager.setDisplayName(authUser.uid, authUser.displayName ?: cleanName)
                    cloudSyncService.upsertUserProfile(authUser.uid, authUser.email, null)
                    Result.success(kullanici)
                },
                onFailure = { Result.failure(it) }
            )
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
        sessionManager.setDisplayName(yeniUserId, cleanName)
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
                    if (!authUser.displayName.isNullOrBlank()) {
                        sessionManager.setDisplayName(authUser.uid, authUser.displayName)
                    }

                    pullFromCloudSilently(authUser.uid)
                    Result.success(kullanici)
                },
                onFailure = { Result.failure(it) }
            )
        }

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

    suspend fun sifreSifirlamaGonder(email: String): Result<Unit> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
            return Result.failure(IllegalArgumentException("Geçerli bir e-posta adresi girin."))
        }
        return cloudSyncService.sendPasswordResetEmail(cleanEmail)
    }

    fun cikisYap() {
        cloudSyncService.signOut()
        sessionManager.logout()
    }

    /**
     * Google Play Hesap Silme Politikası ve KVKK gereği kullanıcının hesabını,
     * tüm bulut (Firebase Auth + Firestore) kayıtlarını, yerel Room veritabanını,
     * sesli notlarını, profil fotoğrafını ve yerel hatırlatma alarmlarını kalıcı olarak siler.
     */
    suspend fun hesabiVeTumVerileriSil(sifreOnayi: String? = null): Result<Unit> {
        val uid = activeUserId()
        val email = currentEmail()
        val guestMode = isGuest()

        // 1. Bulut hesabıysa önce Firebase Firestore belgelerini ve Auth hesabını sil
        if (!guestMode && cloudSyncService.isConfigured) {
            val cloudResult = cloudSyncService.deleteAccountAndCloudData(
                userId = uid,
                email = email,
                passwordForReauth = sifreOnayi
            )
            if (cloudResult.isFailure) {
                return cloudResult
            }
        }

        // 2. Tüm kovan alarmlarını iptal et
        val kovanlar = kovanDao.kullaniciKovanlariniGetir(uid)
        kovanlar.forEach { kovan ->
            BakimHatirlatmaScheduler.iptalEt(appContext, kovan.kovanId)
        }

        // 3. Kullanıcıya ait tüm yerel sesli notları sil
        val bakimlar = bakimKaydiDao.kullaniciBakimlariniGetir(uid)
        bakimlar.forEach { kayit ->
            kayit.sesliNotYolu?.let { yol ->
                runCatching { File(yol).delete() }
            }
        }
        kovanlar.forEach { kovan ->
            kovan.sonSesliNotYolu?.let { yol ->
                runCatching { File(yol).delete() }
            }
        }

        // 4. Yerel profil fotoğrafı ve geçici CSV dışa aktarımlarını temizle
        sessionManager.getProfilePhotoPath(uid)?.let { photoPath ->
            runCatching { File(photoPath).delete() }
        }
        runCatching {
            File(appContext.cacheDir, "exports").deleteRecursively()
        }

        // 5. Room'dan kullanıcıyı sil (ForeignKey.CASCADE tüm kovanları ve bakım kayıtlarını da siler)
        kullaniciDao.silById(uid)

        // 6. Oturum ve yerel tercih kimlik bilgilerini temizle
        cloudSyncService.signOut()
        sessionManager.clearUserData(uid, email)
        return Result.success(Unit)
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
        val mevcutAdlar = kovanDao.kovanAdlariniGetir(activeUserId())
        val mevcutAdlarLower = mevcutAdlar.map { it.trim().lowercase() }.toSet()
        val numaraRegex = Regex("#(\\d+)")
        val enYuksekNo = mevcutAdlar
            .mapNotNull { ad -> numaraRegex.find(ad)?.groupValues?.get(1)?.toIntOrNull() }
            .maxOrNull() ?: mevcutAdlar.size

        var adayNo = maxOf(enYuksekNo, mevcutAdlar.size) + 1
        while ("kovan #$adayNo" in mevcutAdlarLower) {
            adayNo++
        }
        return "Kovan #$adayNo"
    }

    suspend fun ayniAdlaKovanVarMi(kovanAdi: String, haricKovanId: String = ""): Boolean {
        return kovanDao.ayniAdlaKovanVarMi(activeUserId(), kovanAdi, haricKovanId) > 0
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
        anaAriVarMi: Boolean,
        hastalikVarMi: Boolean = false,
        hastalikTuru: String? = null,
        koloniGucu: String = "Orta",
        balPolenDurumu: String = "Normal",
        enlem: Double? = null,
        boylam: Double? = null,
        hatirlatmaPeriyotGun: Int = 0
    ): KovanEntity {
        val uid = ensureActiveUserExists()
        val simdi = System.currentTimeMillis()
        val yeniSira = kovanDao.enYuksekSiraNo(uid) + 1
        val temizHastalikTuru = if (hastalikVarMi) hastalikTuru?.trim()?.takeIf { it.isNotEmpty() } else null
        val temizPeriyot = hatirlatmaPeriyotGun.coerceAtLeast(0)
        val sonrakiHatirlatma = if (temizPeriyot > 0) {
            BakimHatirlatmaScheduler.sonrakiZamaniHesapla(temizPeriyot, simdi)
        } else {
            null
        }
        val kovan = KovanEntity(
            kovanId = UUID.randomUUID().toString(),
            userId = uid,
            kovanNoAdi = kovanNoAdi.trim(),
            cerceveSayisi = cerceveSayisi.coerceIn(0, maksCerceve),
            maksCerceve = maksCerceve.coerceAtLeast(10),
            anaAriVarMi = anaAriVarMi,
            hastalikVarMi = hastalikVarMi,
            hastalikTuru = temizHastalikTuru,
            koloniGucu = koloniGucu,
            balPolenDurumu = balPolenDurumu,
            sonOgulTarihi = null,
            sonBakimTarihi = simdi,
            senkronizeEdildiMi = false,
            siraNo = yeniSira,
            enlemSifreli = EncryptedCoord.of(enlem),
            boylamSifreli = EncryptedCoord.of(boylam),
            hatirlatmaPeriyotGun = temizPeriyot,
            sonrakiHatirlatmaTarihi = sonrakiHatirlatma
        )
        kovanDao.ekle(kovan)
        if (temizPeriyot > 0) {
            BakimHatirlatmaScheduler.planla(appContext, kovan)
        }
        triggerAutoSyncOrSchedule()
        return kovan
    }

    suspend fun kovanGuncelle(kovan: KovanEntity) {
        val temizPeriyot = kovan.hatirlatmaPeriyotGun.coerceAtLeast(0)
        val mevcut = kovanDao.idIleGetir(kovan.kovanId)
        val sonrakiHatirlatma = when {
            temizPeriyot <= 0 -> null
            mevcut != null && mevcut.hatirlatmaPeriyotGun == temizPeriyot &&
                kovan.sonrakiHatirlatmaTarihi != null &&
                kovan.sonrakiHatirlatmaTarihi > System.currentTimeMillis() -> kovan.sonrakiHatirlatmaTarihi
            else -> BakimHatirlatmaScheduler.sonrakiZamaniHesapla(temizPeriyot)
        }
        val guncel = kovan.copy(
            hatirlatmaPeriyotGun = temizPeriyot,
            sonrakiHatirlatmaTarihi = sonrakiHatirlatma,
            senkronizeEdildiMi = false
        )
        kovanDao.guncelle(guncel)
        if (temizPeriyot > 0) {
            BakimHatirlatmaScheduler.planla(appContext, guncel)
        } else {
            BakimHatirlatmaScheduler.iptalEt(appContext, guncel.kovanId)
        }
        triggerAutoSyncOrSchedule()
    }

    suspend fun kovanHatirlatmaGuncelle(kovanId: String, periyotGun: Int) {
        val mevcut = kovanDao.idIleGetir(kovanId) ?: return
        val temizPeriyot = periyotGun.coerceAtLeast(0)
        val sonrakiTarih = if (temizPeriyot > 0) {
            BakimHatirlatmaScheduler.sonrakiZamaniHesapla(temizPeriyot)
        } else {
            null
        }
        val guncel = mevcut.copy(
            hatirlatmaPeriyotGun = temizPeriyot,
            sonrakiHatirlatmaTarihi = sonrakiTarih,
            senkronizeEdildiMi = false
        )
        kovanDao.guncelle(guncel)
        if (temizPeriyot > 0) {
            BakimHatirlatmaScheduler.planla(appContext, guncel)
        } else {
            BakimHatirlatmaScheduler.iptalEt(appContext, guncel.kovanId)
        }
        triggerAutoSyncOrSchedule()
    }

    suspend fun kovanKonumGuncelle(kovanId: String, enlem: Double, boylam: Double) {
        val mevcut = kovanDao.idIleGetir(kovanId) ?: return
        val guncel = mevcut.copy(
            enlemSifreli = EncryptedCoord.of(enlem),
            boylamSifreli = EncryptedCoord.of(boylam),
            senkronizeEdildiMi = false
        )
        kovanDao.guncelle(guncel)
        triggerAutoSyncOrSchedule()
    }

    suspend fun tumKovanlariGetir(): List<KovanEntity> {
        return kovanDao.kullaniciKovanlariniGetir(activeUserId())
    }

    suspend fun tumBakimlariGetir(): List<BakimKaydiEntity> {
        return bakimKaydiDao.kullaniciBakimlariniGetir(activeUserId())
    }

    suspend fun kovanSiralamasiniKaydet(siraliKovanlar: List<KovanEntity>) {
        siraliKovanlar.forEachIndexed { index, kovan ->
            if (kovan.siraNo != index) {
                kovanDao.siraGuncelle(kovan.kovanId, index)
            }
        }
    }

    suspend fun kovanSil(kovan: KovanEntity) {
        val kayitlar = bakimKaydiDao.kovanBakimlariniGetir(kovan.kovanId)
        kayitlar.forEach { kayit ->
            kayit.sesliNotYolu?.let { yol ->
                val f = File(yol)
                if (f.exists()) f.delete()
            }
        }
        BakimHatirlatmaScheduler.iptalEt(appContext, kovan.kovanId)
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
        ogulDurumu: Boolean,
        beslemeYapildiMi: Boolean = false,
        ilaclamaYapildiMi: Boolean = false,
        katIslemiYapildiMi: Boolean = false,
        digerIslem: String? = null,
        bakimNotu: String? = null,
        sesliNotYolu: String?
    ): BakimKaydiEntity {
        val uid = ensureActiveUserExists()
        val simdi = System.currentTimeMillis()
        val mevcutKovan = kovanDao.idIleGetir(kovanId)
        val temizDigerIslem = digerIslem?.trim()?.takeIf { it.isNotEmpty() }
        val temizNot = bakimNotu?.trim()?.takeIf { it.isNotEmpty() }

        val kayit = BakimKaydiEntity(
            kayitId = UUID.randomUUID().toString(),
            kovanId = kovanId,
            userId = uid,
            bakimTarihi = simdi,
            cerceveSayisi = mevcutKovan?.cerceveSayisi ?: 8,
            anaAriDurumu = mevcutKovan?.anaAriVarMi ?: true,
            hastalikDurumu = mevcutKovan?.hastalikVarMi ?: false,
            hastalikTuru = mevcutKovan?.hastalikTuru,
            ogulDurumu = ogulDurumu,
            koloniGucu = mevcutKovan?.koloniGucu ?: "Orta",
            balPolenDurumu = mevcutKovan?.balPolenDurumu ?: "Normal",
            beslemeYapildiMi = beslemeYapildiMi,
            ilaclamaYapildiMi = ilaclamaYapildiMi,
            katIslemiYapildiMi = katIslemiYapildiMi,
            digerIslem = temizDigerIslem,
            bakimNotu = temizNot,
            sesliNotYolu = sesliNotYolu,
            senkronizeEdildiMi = false
        )
        bakimKaydiDao.ekle(kayit)

        if (mevcutKovan != null) {
            val islemListesi = mutableListOf<String>()
            if (beslemeYapildiMi) islemListesi.add("Besleme")
            if (ilaclamaYapildiMi) islemListesi.add("İlaçlama")
            if (katIslemiYapildiMi) islemListesi.add("Kat İşlemi")
            if (temizDigerIslem != null) islemListesi.add(temizDigerIslem)
            val islemlerMetni = islemListesi.joinToString(", ").takeIf { it.isNotEmpty() }

            val yeniHatirlatma = if (mevcutKovan.hatirlatmaPeriyotGun > 0) {
                BakimHatirlatmaScheduler.sonrakiZamaniHesapla(mevcutKovan.hatirlatmaPeriyotGun, simdi)
            } else {
                null
            }

            val guncelKovan = mevcutKovan.copy(
                sonOgulTarihi = if (ogulDurumu) simdi else null,
                sonBakimTarihi = simdi,
                sonSesliNotYolu = sesliNotYolu ?: mevcutKovan.sonSesliNotYolu,
                sonBakimNotu = temizNot ?: mevcutKovan.sonBakimNotu,
                sonYapilanIslemler = islemlerMetni ?: mevcutKovan.sonYapilanIslemler,
                sonrakiHatirlatmaTarihi = yeniHatirlatma,
                senkronizeEdildiMi = false
            )
            kovanDao.guncelle(guncelKovan)
            if (guncelKovan.hatirlatmaPeriyotGun > 0) {
                BakimHatirlatmaScheduler.planla(appContext, guncelKovan)
            }
        }

        triggerAutoSyncOrSchedule()
        return kayit
    }

    suspend fun kovanYaziliNotuGuncelle(kovanId: String, yeniNot: String) {
        val mevcutKovan = kovanDao.idIleGetir(kovanId) ?: return
        val temiz = yeniNot.trim().takeIf { it.isNotEmpty() }
        kovanDao.guncelle(mevcutKovan.copy(sonBakimNotu = temiz, senkronizeEdildiMi = false))
        triggerAutoSyncOrSchedule()
    }

    suspend fun kovanYaziliNotuSil(kovanId: String) {
        val mevcutKovan = kovanDao.idIleGetir(kovanId) ?: return
        kovanDao.guncelle(mevcutKovan.copy(sonBakimNotu = null, senkronizeEdildiMi = false))
        triggerAutoSyncOrSchedule()
    }

    suspend fun bakimKaydiSil(kayit: BakimKaydiEntity) {
        kayit.sesliNotYolu?.let { yol ->
            val f = File(yol)
            if (f.exists()) f.delete()
        }
        bakimKaydiDao.sil(kayit)
        yenileKovanSonSesliNot(kayit.kovanId)
    }

    suspend fun kovanSonSesliNotuSil(kovanId: String, sesYolu: String) {
        val file = File(sesYolu)
        if (file.exists()) file.delete()
        bakimKaydiDao.sesliNotuTemizleByYol(sesYolu)
        yenileKovanSonSesliNot(kovanId)
        triggerAutoSyncOrSchedule()
    }

    suspend fun bakimSesliNotuSil(kayit: BakimKaydiEntity) {
        val yol = kayit.sesliNotYolu ?: return
        val file = File(yol)
        if (file.exists()) file.delete()
        bakimKaydiDao.sesliNotuTemizleById(kayit.kayitId)
        yenileKovanSonSesliNot(kayit.kovanId)
        triggerAutoSyncOrSchedule()
    }

    private suspend fun yenileKovanSonSesliNot(kovanId: String) {
        val mevcutKovan = kovanDao.idIleGetir(kovanId) ?: return
        val kalanKayitlar = bakimKaydiDao.kovanBakimlariniGetir(kovanId)
        val sonrakiSes = kalanKayitlar.firstOrNull {
            !it.sesliNotYolu.isNullOrBlank() && File(it.sesliNotYolu).exists()
        }?.sesliNotYolu
        if (mevcutKovan.sonSesliNotYolu != sonrakiSes) {
            kovanDao.guncelle(mevcutKovan.copy(sonSesliNotYolu = sonrakiSes))
        }
    }

    /**
     * Mutex kilidi altında yalnızca senkronize_edildi_mi = false olan kayıtları okur,
     * UUID kimlikleriyle (idempotent) Cloud Firestore'a yazar ve hemen senkronize_edildi_mi = true
     * olarak işaretler. Aynı kayıt kesinlikle iki kez senkronlanmaz.
     */
    suspend fun bulutaYedekle(): SyncResult = syncMutex.withLock {
        if (!isLoggedIn() || isGuest()) {
            return@withLock SyncResult(
                success = false,
                message = "Misafir modunda veriler buluta gönderilmez. Yedekleme için e-posta ile giriş yapın."
            )
        }
        if (!cloudSyncService.isConfigured) {
            return@withLock SyncResult(
                success = false,
                message = "Firebase bağlantısı için app/google-services.json dosyasını ekleyin."
            )
        }
        if (!cloudSyncService.isNetworkAvailable) {
            if (otomatikYedeklemeAcik) {
                syncScheduler.scheduleWhenOnline()
            }
            return@withLock SyncResult(
                success = false,
                message = "İnternet bağlantısı yok. Kayıtlar cihazda güvende, internet gelince otomatik yedeklenecek."
            )
        }

        val uid = activeUserId()
        val bekleyenKovanlar = kovanDao.senkronizeEdilmemisKovanlariGetir(uid)
        val bekleyenBakimlar = bakimKaydiDao.senkronizeEdilmemisBakimlariGetir(uid)

        var pushedTotal = 0

        if (bekleyenKovanlar.isNotEmpty()) {
            val kovanPush = cloudSyncService.pushKovanlar(uid, bekleyenKovanlar)
            if (kovanPush.isFailure) {
                return@withLock SyncResult(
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
                return@withLock SyncResult(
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

        val pulledNewOrChanged = pullFromCloudSilently(uid)

        val msg = when {
            pushedTotal > 0 && pulledNewOrChanged > 0 ->
                "$pushedTotal kayıt yedeklendi, buluttan $pulledNewOrChanged yeni kayıt indirildi."
            pushedTotal > 0 ->
                "$pushedTotal kayıt Firebase bulutuna yedeklendi."
            pulledNewOrChanged > 0 ->
                "Buluttan $pulledNewOrChanged yeni kayıt cihazla eşitlendi."
            else ->
                "Tüm veriler Firebase ile güncel."
        }
        SyncResult(success = true, pushedCount = pushedTotal, pulledCount = pulledNewOrChanged, message = msg)
    }

    private suspend fun triggerAutoSyncOrSchedule() {
        if (!otomatikYedeklemeAcik || isGuest() || !isLoggedIn() || !cloudSyncService.isConfigured) return

        if (cloudSyncService.isNetworkAvailable) {
            val result = try {
                bulutaYedekle()
            } catch (_: Exception) {
                SyncResult(false, message = "Ağ hatası")
            }
            if (!result.success) {
                syncScheduler.scheduleWhenOnline()
            }
        } else {
            syncScheduler.scheduleWhenOnline()
        }
    }

    /**
     * Buluttan yalnızca cihazda eksik veya değişmiş kayıtları ekler ve gerçek değişen sayısını döner.
     * Böylece her "Yedekle" basımında mevcut kayıtlar tekrar "eşitlendi" diye sayılmaz.
     */
    private suspend fun pullFromCloudSilently(userId: String): Int {
        val pull = cloudSyncService.pullAllUserData(userId)
        val data = pull.getOrNull() ?: return 0

        val mevcutKovanMap = kovanDao.kullaniciKovanlariniGetir(userId).associateBy { it.kovanId }
        val mevcutBakimMap = bakimKaydiDao.kullaniciBakimlariniGetir(userId).associateBy { it.kayitId }

        val localUnsyncedKovanIds = mevcutKovanMap.values
            .filter { !it.senkronizeEdildiMi }.map { it.kovanId }.toSet()
        val localUnsyncedBakimIds = mevcutBakimMap.values
            .filter { !it.senkronizeEdildiMi }.map { it.kayitId }.toSet()

        val eklenecekKovanlar = data.kovanlar
            .filterNot { it.kovanId in localUnsyncedKovanIds }
            .map { bulutKovan ->
                // Yereldeki özel sıralamayı ve yerel cihaz sesli not yolunu koru
                val yerel = mevcutKovanMap[bulutKovan.kovanId]
                val korunanSira = if (yerel != null && bulutKovan.siraNo == 0 && yerel.siraNo != 0) {
                    yerel.siraNo
                } else {
                    bulutKovan.siraNo
                }
                val korunanSes = yerel?.sonSesliNotYolu?.takeIf { File(it).exists() }
                bulutKovan.copy(siraNo = korunanSira, sonSesliNotYolu = korunanSes)
            }
            .filter { bulutKovan ->
                val yerel = mevcutKovanMap[bulutKovan.kovanId]
                yerel == null || yerel != bulutKovan
            }

        val eklenecekBakimlar = data.bakimKayitlari
            .filterNot { it.kayitId in localUnsyncedBakimIds }
            .filter { bulutBakim ->
                val yerel = mevcutBakimMap[bulutBakim.kayitId]
                yerel == null || yerel != bulutBakim
            }

        if (eklenecekKovanlar.isNotEmpty()) {
            kovanDao.topluEkle(eklenecekKovanlar)
            eklenecekKovanlar.forEach { kovan ->
                if (kovan.hatirlatmaPeriyotGun > 0) {
                    BakimHatirlatmaScheduler.planla(appContext, kovan)
                }
            }
        }
        if (eklenecekBakimlar.isNotEmpty()) {
            bakimKaydiDao.topluEkle(eklenecekBakimlar)
        }
        return eklenecekKovanlar.size + eklenecekBakimlar.size
    }
}
