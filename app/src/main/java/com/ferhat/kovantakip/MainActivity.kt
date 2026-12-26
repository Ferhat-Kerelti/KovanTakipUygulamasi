package com.ferhat.kovantakip

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ferhat.kovantakip.databinding.ActivityMainBinding
import com.ferhat.kovantakip.ui.AuthActivity
import com.ferhat.kovantakip.ui.HomeActivity
import com.ferhat.kovantakip.viewmodel.AuthViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val versionName = runCatching {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.6" }
        binding.tvSplashVersion.text = "Şifreli Veritabanı Hazır • v$versionName"

        lifecycleScope.launch {
            delay(1600L)
            val hedef = if (authViewModel.isLoggedIn()) {
                HomeActivity::class.java
            } else {
                AuthActivity::class.java
            }
            startActivity(Intent(this@MainActivity, hedef))
            finish()
        }
    }
}
