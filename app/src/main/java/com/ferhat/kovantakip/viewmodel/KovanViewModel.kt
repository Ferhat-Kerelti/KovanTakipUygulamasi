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

    fun isGuest(): Boolean = repository.isGuest()
    fun currentEmail(): String? = repository.currentEmail()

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
            repository.kovanOlustur(kovanNoAdi, cerceveSayisi, maksCerceve, anaAriVarMi)
            _islemTamamlandi.value = true
        }
    }

    fun kovanGuncelle(kovan: KovanEntity) {
        viewModelScope.launch {
            repository.kovanGuncelle(kovan)
            _islemTamamlandi.value = true
        }
    }

    fun kovanSil(kovan: KovanEntity, onDone: () -> Unit) {
        viewModelScope.launch {
            repository.kovanSil(kovan)
            onDone()
        }
    }

    fun cikisYap() {
        repository.cikisYap()
    }
}
