package com.ferhat.kovantakip.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.ferhat.kovantakip.KovanTakipApp
import kotlinx.coroutines.launch

sealed class AuthEvent {
    data object Success : AuthEvent()
    data class PasswordResetSent(val message: String) : AuthEvent()
    data class Error(val message: String) : AuthEvent()
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as KovanTakipApp).repository

    private val _authEvent = MutableLiveData<AuthEvent?>()
    val authEvent: LiveData<AuthEvent?> = _authEvent

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    fun isLoggedIn(): Boolean = repository.isLoggedIn()
    fun isFirebaseConfigured(): Boolean = repository.isCloudConfigured()

    fun girisYap(email: String, password: String) {
        _isLoading.value = true
        viewModelScope.launch {
            val result = repository.girisYap(email, password)
            _isLoading.value = false
            result.fold(
                onSuccess = { _authEvent.value = AuthEvent.Success },
                onFailure = { _authEvent.value = AuthEvent.Error(it.message ?: "Giriş başarısız.") }
            )
        }
    }

    fun kayitOl(adSoyad: String, email: String, password: String) {
        _isLoading.value = true
        viewModelScope.launch {
            val result = repository.kayitOl(adSoyad, email, password)
            _isLoading.value = false
            result.fold(
                onSuccess = { _authEvent.value = AuthEvent.Success },
                onFailure = { _authEvent.value = AuthEvent.Error(it.message ?: "Kayıt başarısız.") }
            )
        }
    }

    fun sifreSifirla(email: String) {
        _isLoading.value = true
        viewModelScope.launch {
            val result = repository.sifreSifirlamaGonder(email)
            _isLoading.value = false
            result.fold(
                onSuccess = {
                    _authEvent.value = AuthEvent.PasswordResetSent(
                        "Şifre sıfırlama bağlantısı ${email.trim()} adresine gönderildi. Gelen kutunuzu (ve spam klasörünü) kontrol edin."
                    )
                },
                onFailure = {
                    _authEvent.value = AuthEvent.Error(it.message ?: "Şifre sıfırlama bağlantısı gönderilemedi.")
                }
            )
        }
    }

    fun misafirOlarakDevamEt() {
        _isLoading.value = true
        viewModelScope.launch {
            repository.misafirOlarakDevamEt()
            _isLoading.value = false
            _authEvent.value = AuthEvent.Success
        }
    }

    fun clearEvent() {
        _authEvent.value = null
    }
}
