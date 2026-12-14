package com.ferhat.kovantakip.ui

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        renderCloudBadge()
        setupListeners()
        observeState()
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

    private fun setupListeners() {
        binding.btnLogin.setOnClickListener {
            binding.tvError.visibility = View.GONE
            val email = binding.etEmail.text?.toString().orEmpty()
            val password = binding.etPassword.text?.toString().orEmpty()
            viewModel.girisYap(email, password)
        }

        binding.btnRegister.setOnClickListener {
            binding.tvError.visibility = View.GONE
            val email = binding.etEmail.text?.toString().orEmpty()
            val password = binding.etPassword.text?.toString().orEmpty()
            viewModel.kayitOl(email, password)
        }

        binding.btnForgotPassword.setOnClickListener {
            showForgotPasswordDialog()
        }

        binding.btnGuest.setOnClickListener {
            binding.tvError.visibility = View.GONE
            viewModel.misafirOlarakDevamEt()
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
            binding.btnLogin.isEnabled = !loading
            binding.btnRegister.isEnabled = !loading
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
}
