package com.ferhat.kovantakip.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityAuthBinding
import com.ferhat.kovantakip.viewmodel.AuthEvent
import com.ferhat.kovantakip.viewmodel.AuthViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAuthBinding
    private val viewModel: AuthViewModel by viewModels()
    private var isRegisterMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        if (savedInstanceState != null) {
            isRegisterMode = savedInstanceState.getBoolean(STATE_REGISTER_MODE, false)
        }

        renderCloudBadge()
        renderAuthMode()
        setupListeners()
        observeState()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_REGISTER_MODE, isRegisterMode)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        clearFocusOnOutsideTouch(ev)
        return super.dispatchTouchEvent(ev)
    }

    private fun renderCloudBadge() {
        if (viewModel.isFirebaseConfigured()) {
            binding.tvCloudBadge.text = "Firebase Auth & Firestore Aktif"
            binding.tvCloudBadge.setBackgroundResource(R.drawable.bg_badge_ok)
            binding.tvCloudBadge.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            binding.tvCloudBadge.text = "Çevrimdışı Yerel Mod • Firebase Yapılandırması Bekleniyor"
            binding.tvCloudBadge.setBackgroundResource(R.drawable.bg_pill_offline)
            binding.tvCloudBadge.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
        }
    }

    private fun renderAuthMode() {
        val amber = ContextCompat.getColor(this, R.color.amber_primary)
        val onAccent = ContextCompat.getColor(this, R.color.on_accent)
        val muted = ContextCompat.getColor(this, R.color.text_muted)

        binding.tvError.visibility = View.GONE

        if (isRegisterMode) {
            binding.btnTabRegister.backgroundTintList = ColorStateList.valueOf(amber)
            binding.btnTabRegister.setTextColor(onAccent)
            binding.btnTabLogin.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.btnTabLogin.setTextColor(muted)

            binding.tvAuthTitle.text = "HESAP OLUŞTUR"
            binding.tvAuthSubtitle.text = "Ücretsiz hesap açın; kovan kayıtlarınız güvenle buluta yedeklensin."
            binding.tilFullName.visibility = View.VISIBLE
            binding.tilPassword.hint = "Şifre (en az 6 karakter)"
            binding.etPassword.imeOptions = EditorInfo.IME_ACTION_NEXT
            binding.tilConfirmPassword.visibility = View.VISIBLE
            binding.btnForgotPassword.visibility = View.GONE
            binding.btnSubmit.text = "HESAP OLUŞTUR"
            binding.btnSwitchMode.text = "Zaten hesabınız var mı? Giriş Yap"
        } else {
            binding.btnTabLogin.backgroundTintList = ColorStateList.valueOf(amber)
            binding.btnTabLogin.setTextColor(onAccent)
            binding.btnTabRegister.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            binding.btnTabRegister.setTextColor(muted)

            binding.tvAuthTitle.text = "GİRİŞ YAP"
            binding.tvAuthSubtitle.text = "Şehirde bir kez giriş yapın, arazide tamamen internetsiz çalışın."
            binding.tilFullName.visibility = View.GONE
            binding.tilPassword.hint = "Şifre"
            binding.etPassword.imeOptions = EditorInfo.IME_ACTION_DONE
            binding.tilConfirmPassword.visibility = View.GONE
            binding.etConfirmPassword.setText("")
            binding.btnForgotPassword.visibility = View.VISIBLE
            binding.btnSubmit.text = "GİRİŞ YAP"
            binding.btnSwitchMode.text = "Hesabınız yok mu? Kayıt Ol"
        }
    }

    private fun setupListeners() {
        binding.btnTabLogin.setOnClickListener {
            if (isRegisterMode) {
                isRegisterMode = false
                renderAuthMode()
            }
        }

        binding.btnTabRegister.setOnClickListener {
            if (!isRegisterMode) {
                isRegisterMode = true
                renderAuthMode()
            }
        }

        binding.btnSwitchMode.setOnClickListener {
            isRegisterMode = !isRegisterMode
            renderAuthMode()
        }

        binding.btnSubmit.setOnClickListener {
            submitAuthForm()
        }

        binding.etConfirmPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitAuthForm()
                true
            } else {
                false
            }
        }

        binding.etPassword.setOnEditorActionListener { _, actionId, _ ->
            if (!isRegisterMode && actionId == EditorInfo.IME_ACTION_DONE) {
                submitAuthForm()
                true
            } else {
                false
            }
        }

        binding.btnForgotPassword.setOnClickListener {
            showForgotPasswordDialog()
        }

        binding.btnGuest.setOnClickListener {
            binding.tvError.visibility = View.GONE
            viewModel.misafirOlarakDevamEt()
        }
    }

    private fun submitAuthForm() {
        binding.tvError.visibility = View.GONE
        val email = binding.etEmail.text?.toString().orEmpty()
        val password = binding.etPassword.text?.toString().orEmpty()

        if (isRegisterMode) {
            val fullName = binding.etFullName.text?.toString().orEmpty()
            val confirmPassword = binding.etConfirmPassword.text?.toString().orEmpty()
            if (fullName.trim().length < 2) {
                binding.tvError.text = "Lütfen adınızı ve soyadınızı girin."
                binding.tvError.visibility = View.VISIBLE
                return
            }
            if (password != confirmPassword) {
                binding.tvError.text = "Girilen şifreler birbiriyle eşleşmiyor."
                binding.tvError.visibility = View.VISIBLE
                return
            }
            viewModel.kayitOl(fullName, email, password)
        } else {
            viewModel.girisYap(email, password)
        }
    }

    private fun showForgotPasswordDialog() {
        val input = EditText(this).apply {
            hint = "Kayıtlı e-posta adresiniz"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setText(binding.etEmail.text?.toString().orEmpty())
            setSelection(text.length)
        }
        val container = FrameLayout(this).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Şifre Sıfırlama")
            .setMessage("Kayıtlı e-posta adresinizi girin; yeni şifre belirlemeniz için sıfırlama bağlantısı gönderelim.")
            .setView(container)
            .setNegativeButton("İptal", null)
            .setPositiveButton("Bağlantı Gönder") { _, _ ->
                binding.tvError.visibility = View.GONE
                val email = input.text?.toString().orEmpty()
                viewModel.sifreSifirla(email)
            }
            .show()
    }

    private fun observeState() {
        viewModel.isLoading.observe(this) { loading ->
            binding.btnTabLogin.isEnabled = !loading
            binding.btnTabRegister.isEnabled = !loading
            binding.btnSubmit.isEnabled = !loading
            binding.btnSubmit.text = when {
                loading -> "İşleniyor..."
                isRegisterMode -> "HESAP OLUŞTUR"
                else -> "GİRİŞ YAP"
            }
            binding.btnSwitchMode.isEnabled = !loading
            binding.btnForgotPassword.isEnabled = !loading
            binding.btnGuest.isEnabled = !loading
        }

        viewModel.authEvent.observe(this) { event ->
            when (event) {
                is AuthEvent.Success -> {
                    viewModel.clearEvent()
                    val intent = Intent(this, HomeActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(intent)
                    finish()
                }

                is AuthEvent.PasswordResetSent -> {
                    Toast.makeText(this, event.message, Toast.LENGTH_LONG).show()
                    MaterialAlertDialogBuilder(this)
                        .setTitle("E-posta Gönderildi")
                        .setMessage(event.message)
                        .setPositiveButton("Tamam", null)
                        .show()
                    viewModel.clearEvent()
                }

                is AuthEvent.Error -> {
                    binding.tvError.text = event.message
                    binding.tvError.visibility = View.VISIBLE
                    viewModel.clearEvent()
                }

                null -> Unit
            }
        }
    }

    companion object {
        private const val STATE_REGISTER_MODE = "state_register_mode"
    }
}
