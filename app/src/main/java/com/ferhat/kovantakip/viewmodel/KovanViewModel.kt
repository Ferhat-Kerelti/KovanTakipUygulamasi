package com.ferhat.kovantakip.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.ferhat.kovantakip.KovanTakipApp
import com.ferhat.kovantakip.data.local.CsvExportHelper
import com.ferhat.kovantakip.data.local.CsvExportResult
import com.ferhat.kovantakip.data.local.CsvLocationPrivacyMode
import com.ferhat.kovantakip.model.KovanEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class KovanViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as KovanTakipApp).repository

    val kovanlar: LiveData<List<KovanEntity>> = repository.kullaniciKovanlariniIzle()
    val bekleyenYedekSayisi: LiveData<Int> = repository.bekleyenSenkronizasyonSayisiIzle()

    private val _islemTamamlandi = MutableLiveData(false)
    val islemTamamlandi: LiveData<Boolean> = _islemTamamlandi

    private val _onerilenKovanAdi = MutableLiveData<String>()
    val onerilenKovanAdi: LiveData<String> = _onerilenKovanAdi

    private val _seciliKovan = MutableLiveData<KovanEntity?>()
    val seciliKovan: LiveData<KovanEntity?> = _seciliKovan

    private val _isSyncing = MutableLiveData(false)
    val isSyncing: LiveData<Boolean> = _isSyncing

    private val _syncMessage = MutableLiveData<String?>()
    val syncMessage: LiveData<String?> = _syncMessage

    private val _hataMesaji = MutableLiveData<String?>()
    val hataMesaji: LiveData<String?> = _hataMesaji

    private val _sonSenkronizasyon = MutableLiveData<Long?>()
    val sonSenkronizasyon: LiveData<Long?> = _sonSenkronizasyon

    fun isLoggedIn(): Boolean = repository.isLoggedIn()
    fun isGuest(): Boolean = repository.isGuest()
    fun currentEmail(): String? = repository.currentEmail()
    fun isFirebaseConfigured(): Boolean = repository.isCloudConfigured()
    fun verifyCurrentUserPassword(password: String): Boolean = repository.verifyCurrentUserPassword(password)

    var bakimAraligiGun: Int
        get() = repository.bakimAraligiGun
        set(value) { repository.bakimAraligiGun = value }

    var varsayilanMaksCerceve: Int
        get() = repository.varsayilanMaksCerceve
        set(value) { repository.varsayilanMaksCerceve = value }

    var otomatikYedeklemeAcik: Boolean
        get() = repository.otomatikYedeklemeAcik
        set(value) { repository.otomatikYedeklemeAcik = value }

    var koyuTemaAcik: Boolean
        get() = repository.koyuTemaAcik
        set(value) { repository.koyuTemaAcik = value }

    var havaDurumuOnerisiAcik: Boolean
        get() = repository.havaDurumuOnerisiAcik
        set(value) { repository.havaDurumuOnerisiAcik = value }

    var seciliBolgeKodu: String
        get() = repository.seciliBolgeKodu
        set(value) { repository.seciliBolgeKodu = value }

    var haritaTuru: Int
        get() = repository.haritaTuru
        set(value) { repository.haritaTuru = value }

    fun activeUserId(): String = repository.activeUserId()
    fun currentDisplayName(): String? = repository.currentDisplayName()
    fun getProfilePhotoPath(): String? = repository.getProfilePhotoPath()
    fun setProfilePhotoPath(path: String?) = repository.setProfilePhotoPath(path)

    fun adSoyadGuncelle(yeniAd: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val result = repository.adSoyadGuncelle(yeniAd)
            result.fold(
                onSuccess = {
                    _syncMessage.value = "Ad soyad güncellendi."
                    onSuccess()
                },
                onFailure = {
                    _syncMessage.value = it.message ?: "Ad soyad güncellenemedi."
                }
            )
        }
    }

    fun kovanIzle(kovanId: String): LiveData<KovanEntity?> = repository.kovanIzle(kovanId)

    fun kovanYukle(kovanId: String) {
        viewModelScope.launch {
            _seciliKovan.value = repository.kovanGetir(kovanId)
        }
    }

    fun profilBilgisiniYukle() {
        viewModelScope.launch {
            _sonSenkronizasyon.value = repository.aktifKullaniciGetir()?.sonSenkronizasyon
        }
    }

    fun yeniKovanAdiOner() {
        viewModelScope.launch {
            _onerilenKovanAdi.value = repository.sonrakiKovanNumarasiOnerisi()
        }
    }

    fun kovanOlustur(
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
    ) {
        viewModelScope.launch {
            if (repository.ayniAdlaKovanVarMi(kovanNoAdi)) {
                _hataMesaji.value = "Bu isimde bir kovan zaten var. Lütfen farklı bir kovan adı girin."
                return@launch
            }
            repository.kovanOlustur(
                kovanNoAdi = kovanNoAdi,
                cerceveSayisi = cerceveSayisi,
                maksCerceve = maksCerceve,
                anaAriVarMi = anaAriVarMi,
                hastalikVarMi = hastalikVarMi,
                hastalikTuru = hastalikTuru,
                koloniGucu = koloniGucu,
                balPolenDurumu = balPolenDurumu,
                enlem = enlem,
                boylam = boylam,
                hatirlatmaPeriyotGun = hatirlatmaPeriyotGun
            )
            _islemTamamlandi.value = true
        }
    }

    fun kovanHatirlatmaGuncelle(kovanId: String, periyotGun: Int, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.kovanHatirlatmaGuncelle(kovanId, periyotGun)
            onDone()
        }
    }

    fun kovanKonumGuncelle(kovanId: String, enlem: Double, boylam: Double, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.kovanKonumGuncelle(kovanId, enlem, boylam)
            onDone()
        }
    }

    fun kovanGuncelle(kovan: KovanEntity) {
        viewModelScope.launch {
            if (repository.ayniAdlaKovanVarMi(kovan.kovanNoAdi, kovan.kovanId)) {
                _hataMesaji.value = "Bu isimde başka bir kovan zaten var."
                return@launch
            }
            repository.kovanGuncelle(kovan)
            _islemTamamlandi.value = true
        }
    }

    fun kovanSiralamasiniKaydet(siraliKovanlar: List<KovanEntity>) {
        viewModelScope.launch {
            repository.kovanSiralamasiniKaydet(siraliKovanlar)
        }
    }

    fun kovanSil(kovan: KovanEntity, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.kovanSil(kovan)
            onDone()
        }
    }

    fun kovanSesliNotSil(kovanId: String, sesYolu: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.kovanSonSesliNotuSil(kovanId, sesYolu)
            onDone()
        }
    }

    fun kovanYaziliNotGuncelle(kovanId: String, yeniNot: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.kovanYaziliNotuGuncelle(kovanId, yeniNot)
            onDone()
        }
    }

    fun kovanYaziliNotSil(kovanId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.kovanYaziliNotuSil(kovanId)
            onDone()
        }
    }

    fun bulutaYedekle() {
        if (_isSyncing.value == true) return
        _isSyncing.value = true
        viewModelScope.launch {
            val result = repository.bulutaYedekle()
            _isSyncing.value = false
            _syncMessage.value = result.message
            _sonSenkronizasyon.value = repository.aktifKullaniciGetir()?.sonSenkronizasyon
        }
    }

    fun sifreSifirlamaGonder() {
        val email = currentEmail()
        if (email.isNullOrBlank()) {
            _syncMessage.value = "Misafir modunda şifre sıfırlama kullanılamaz."
            return
        }
        viewModelScope.launch {
            val result = repository.sifreSifirlamaGonder(email)
            result.fold(
                onSuccess = {
                    _syncMessage.value = "Şifre sıfırlama bağlantısı $email adresine gönderildi."
                },
                onFailure = {
                    _syncMessage.value = it.message ?: "Şifre sıfırlama gönderilemedi."
                }
            )
        }
    }

    fun clearSyncMessage() {
        _syncMessage.value = null
    }

    fun clearHataMesaji() {
        _hataMesaji.value = null
    }

    fun cikisYap() {
        repository.cikisYap()
    }

    fun hesabiVeTumVerileriSil(
        sifreOnayi: String? = null,
        onResult: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                repository.hesabiVeTumVerileriSil(sifreOnayi)
            }
            onResult(result)
        }
    }

    fun exportHivesCsv(
        locationPrivacyMode: CsvLocationPrivacyMode = CsvLocationPrivacyMode.HIDDEN,
        onResult: (Result<CsvExportResult>) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!repository.isLoggedIn() || repository.isGuest()) {
                        throw SecurityException(
                            "Güvenlik gereği CSV dışa aktarma yalnızca oturum açmış yetkili hesaplara açıktır."
                        )
                    }
                    val kovanlar = repository.tumKovanlariGetir()
                    if (kovanlar.isEmpty()) {
                        throw IllegalStateException("Dışa aktarılacak kovan bulunamadı.")
                    }
                    val bakimlar = repository.tumBakimlariGetir()
                    CsvExportHelper.exportHivesSummaryCsv(
                        context = getApplication(),
                        kovanlar = kovanlar,
                        bakimlar = bakimlar,
                        locationPrivacyMode = locationPrivacyMode
                    )
                }
            }
            onResult(result)
        }
    }

    fun exportHistoryCsv(onResult: (Result<CsvExportResult>) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!repository.isLoggedIn() || repository.isGuest()) {
                        throw SecurityException(
                            "Güvenlik gereği CSV dışa aktarma yalnızca oturum açmış yetkili hesaplara açıktır."
                        )
                    }
                    val kovanlar = repository.tumKovanlariGetir()
                    val bakimlar = repository.tumBakimlariGetir()
                    if (bakimlar.isEmpty()) {
                        throw IllegalStateException("Dışa aktarılacak bakım kaydı bulunamadı.")
                    }
                    CsvExportHelper.exportInspectionHistoryCsv(getApplication(), kovanlar, bakimlar)
                }
            }
            onResult(result)
        }
    }
}
