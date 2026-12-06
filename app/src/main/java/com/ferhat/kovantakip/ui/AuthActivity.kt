package com.ferhat.kovantakip.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityAuthBinding
import com.ferhat.kovantakip.viewmodel.AuthEvent
import com.ferhat.kovantakip.viewmodel.AuthViewModel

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

        binding.btnGuest.setOnClickListener {
            binding.tvError.visibility = View.GONE
            viewModel.misafirOlarakDevamEt()
        }
    }

    private fun observeState() {
        viewModel.isLoading.observe(this) { loading ->
            binding.btnLogin.isEnabled = !loading
            binding.btnRegister.isEnabled = !loading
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
