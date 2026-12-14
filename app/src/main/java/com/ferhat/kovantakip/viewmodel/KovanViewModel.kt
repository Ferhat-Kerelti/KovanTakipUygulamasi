package com.ferhat.kovantakip.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.ferhat.kovantakip.KovanTakipApp
import com.ferhat.kovantakip.model.KovanEntity
import kotlinx.coroutines.launch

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

    fun isGuest(): Boolean = repository.isGuest()
    fun currentEmail(): String? = repository.currentEmail()
    fun isFirebaseConfigured(): Boolean = repository.isCloudConfigured()

    fun kovanIzle(kovanId: String): LiveData<KovanEntity?> = repository.kovanIzle(kovanId)

    fun kovanYukle(kovanId: String) {
        viewModelScope.launch {
            _seciliKovan.value = repository.kovanGetir(kovanId)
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
        anaAriVarMi: Boolean
    ) {
        viewModelScope.launch {
            if (repository.ayniAdlaKovanVarMi(kovanNoAdi)) {
                _hataMesaji.value = "Bu isimde bir kovan zaten var. Lütfen farklı bir kovan adı girin."
                return@launch
            }
            repository.kovanOlustur(kovanNoAdi, cerceveSayisi, maksCerceve, anaAriVarMi)
            _islemTamamlandi.value = true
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

    fun clearHataMesaji() {
        _hataMesaji.value = null
    }

    fun kovanSil(kovan: KovanEntity, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.kovanSil(kovan)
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
        }
    }

    fun clearSyncMessage() {
        _syncMessage.value = null
    }

    fun cikisYap() {
        repository.cikisYap()
    }
}
