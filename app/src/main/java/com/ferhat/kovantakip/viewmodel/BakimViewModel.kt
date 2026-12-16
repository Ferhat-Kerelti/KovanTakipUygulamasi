package com.ferhat.kovantakip.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.ferhat.kovantakip.KovanTakipApp
import com.ferhat.kovantakip.model.BakimKaydiEntity
import com.ferhat.kovantakip.model.KovanEntity
import kotlinx.coroutines.launch

class BakimViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as KovanTakipApp).repository

    private val _kovan = MutableLiveData<KovanEntity?>()
    val kovan: LiveData<KovanEntity?> = _kovan

    private val _kayitBasarili = MutableLiveData(false)
    val kayitBasarili: LiveData<Boolean> = _kayitBasarili

    fun kovanBilgisiniYukle(kovanId: String) {
        viewModelScope.launch {
            _kovan.value = repository.kovanGetir(kovanId)
        }
    }

    fun kovanBakimlariniIzle(kovanId: String): LiveData<List<BakimKaydiEntity>> {
        return repository.kovanBakimlariniIzle(kovanId)
    }

    fun bakimKaydet(
        kovanId: String,
        ogulDurumu: Boolean,
        beslemeYapildiMi: Boolean = false,
        ilaclamaYapildiMi: Boolean = false,
        katIslemiYapildiMi: Boolean = false,
        digerIslem: String? = null,
        bakimNotu: String? = null,
        sesliNotYolu: String?
    ) {
        viewModelScope.launch {
            repository.bakimKaydiEkle(
                kovanId = kovanId,
                ogulDurumu = ogulDurumu,
                beslemeYapildiMi = beslemeYapildiMi,
                ilaclamaYapildiMi = ilaclamaYapildiMi,
                katIslemiYapildiMi = katIslemiYapildiMi,
                digerIslem = digerIslem,
                bakimNotu = bakimNotu,
                sesliNotYolu = sesliNotYolu
            )
            _kayitBasarili.value = true
        }
    }

    fun bakimKaydiSil(kayit: BakimKaydiEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.bakimKaydiSil(kayit)
            onDone()
        }
    }

    fun bakimSesliNotSil(kayit: BakimKaydiEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.bakimSesliNotuSil(kayit)
            onDone()
        }
    }
}
