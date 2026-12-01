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
