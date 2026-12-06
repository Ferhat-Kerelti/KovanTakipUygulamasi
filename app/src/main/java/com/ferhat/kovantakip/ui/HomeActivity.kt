package com.ferhat.kovantakip.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.ferhat.kovantakip.R
import com.ferhat.kovantakip.databinding.ActivityHomeBinding
import com.ferhat.kovantakip.viewmodel.KovanViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private val viewModel: KovanViewModel by viewModels()
    private lateinit var adapter: KovanAdapter
    private var sonBekleyenSayi = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        setupRecyclerView()
        setupListeners()
        observeData()
    }

    private fun setupRecyclerView() {
        adapter = KovanAdapter { kovan ->
            val intent = Intent(this, HiveDetailActivity::class.java).apply {
                putExtra(HiveDetailActivity.EXTRA_KOVAN_ID, kovan.kovanId)
            }
            startActivity(intent)
        }
        binding.rvKovanlar.layoutManager = LinearLayoutManager(this)
        binding.rvKovanlar.adapter = adapter
    }

    private fun setupListeners() {
        binding.fabAddHive.setOnClickListener {
            startActivity(Intent(this, AddHiveActivity::class.java))
        }

        binding.btnAccount.setOnClickListener {
            showAccountDialog()
        }

        binding.btnSyncNow.setOnClickListener {
            viewModel.bulutaYedekle()
        }
    }

    private fun observeData() {
        viewModel.kovanlar.observe(this) { kovanList ->
            adapter.submitList(kovanList)
            val isEmpty = kovanList.isEmpty()
            binding.layoutEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
            binding.rvKovanlar.visibility = if (isEmpty) View.GONE else View.VISIBLE

            binding.tvTotalCount.text = kovanList.size.toString()
            val alertCount = kovanList.count {
                it.bakimGeciktiMi() || !it.anaAriVarMi || it.hastalikVarMi
            }
            binding.tvAlertCount.text = alertCount.toString()
        }

        viewModel.bekleyenYedekSayisi.observe(this) { pendingCount ->
            sonBekleyenSayi = pendingCount ?: 0
            updateSyncLabel()
        }

        viewModel.isSyncing.observe(this) { syncing ->
            binding.btnSyncNow.isEnabled = !syncing
            binding.btnSyncNow.text = if (syncing) "Eşitleniyor..." else "Yedekle"
        }

        viewModel.syncMessage.observe(this) { msg ->
            if (!msg.isNullOrBlank()) {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                viewModel.clearSyncMessage()
            }
        }
    }

    private fun updateSyncLabel() {
        val isGuest = viewModel.isGuest()
        val firebaseReady = viewModel.isFirebaseConfigured()

        binding.btnSyncNow.visibility = if (!isGuest) View.VISIBLE else View.GONE

        when {
            isGuest -> {
                binding.tvSyncStatus.text = "Offline • Misafir Modu (Yalnızca Cihazda)"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_pill_offline)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            }

            !firebaseReady -> {
                binding.tvSyncStatus.text = "Offline • Yedek Bekliyor ($sonBekleyenSayi kayıt)"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_pill_offline)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            }

            sonBekleyenSayi > 0 -> {
                binding.tvSyncStatus.text = "Offline • Yedek Bekliyor ($sonBekleyenSayi kayıt)"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_pill_offline)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.amber_primary_dark))
            }

            else -> {
                binding.tvSyncStatus.text = "Firebase • Bulutla Eşitlendi"
                binding.tvSyncStatus.setBackgroundResource(R.drawable.bg_badge_ok)
                binding.tvSyncStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
            }
        }
    }

    private fun showAccountDialog() {
        val firebaseDurum = if (viewModel.isFirebaseConfigured()) {
            "Aktif (Firebase Auth + Cloud Firestore)"
        } else {
            "Bekliyor (app/google-services.json eklenmedi)"
        }

        val mesaj = if (viewModel.isGuest()) {
            "Mod: Misafir / Offline Modu\nVeriler yalnızca bu cihazdaki yerel Room veritabanında saklanır; buluta gönderilmez."
        } else {
            "Hesap: ${viewModel.currentEmail() ?: "Kayıtlı Arıcı"}\nBulut Durumu: $firebaseDurum\nYedek bekleyen kayıt: $sonBekleyenSayi"
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle("Oturum ve Yedekleme")
            .setMessage(mesaj)
            .setPositiveButton("Kapat", null)
            .setNegativeButton("Çıkış Yap") { _, _ ->
                viewModel.cikisYap()
                val intent = Intent(this, AuthActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
                finish()
            }

        if (!viewModel.isGuest()) {
            builder.setNeutralButton("Buluta Yedekle") { _, _ ->
                viewModel.bulutaYedekle()
            }
        }

        builder.show()
    }
}
